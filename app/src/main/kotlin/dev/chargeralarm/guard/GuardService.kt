package dev.chargeralarm.guard

import android.app.KeyguardManager
import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import dev.chargeralarm.R
import dev.chargeralarm.alarm.AlarmPlayer
import dev.chargeralarm.alarm.restoreAlarmVolume
import dev.chargeralarm.sound.SoundStore

/**
 * Hidup hanya selama Menjaga dan Berbunyi. Menerjemahkan kejadian sistem menjadi [GuardEvent],
 * menanyakan keputusannya ke [GuardLogic], lalu menjalankan efeknya.
 *
 * Semua kejadian diterima di main thread, jadi tidak ada penguncian antar thread.
 */
class GuardService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val window = UnplugWindow()
    private val windowEnd = Runnable { finishUnplugWindow() }
    private lateinit var prefs: GuardPrefs
    private lateinit var notifications: GuardNotifications
    private lateinit var alarm: AlarmPlayer
    private lateinit var keyguard: KeyguardManager
    private lateinit var power: PowerManager
    private lateinit var presence: OwnerPresence
    private lateinit var battery: BatteryReading
    private lateinit var unplugLock: PowerManager.WakeLock
    private lateinit var alarmLock: PowerManager.WakeLock
    private lateinit var prefsObserver: AutoCloseable

    /** Baterai sudah pernah penuh pada penjagaan ini, supaya naik turun 99-100% tidak mengingatkan berulang kali. */
    private var fullSeen = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        prefs = GuardPrefs(this)
        notifications = GuardNotifications(this).apply { createChannels() }
        alarm = AlarmPlayer(this, SoundStore.create(this), prefs)
        keyguard = getSystemService(KeyguardManager::class.java)
        power = getSystemService(PowerManager::class.java)
        presence = OwnerPresence(screenOn = power.isInteractive, keyguardLocked = keyguard.isKeyguardLocked)
        battery = BatteryReading.current(this)
        fullSeen = battery.full
        unplugLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargerAlarm:unplug")
            .apply { setReferenceCounted(false) }
        alarmLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargerAlarm:alarm")
            .apply { setReferenceCounted(false) }

        // Semuanya broadcast yang hanya bisa dikirim sistem, jadi tidak perlu penanda exported.
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        var keepGuarding = prefs.keepGuardingWhenFull
        prefsObserver = prefs.observe {
            if (keepGuarding != prefs.keepGuardingWhenFull) {
                keepGuarding = prefs.keepGuardingWhenFull
                dispatch(GuardEvent.STATUS_CHANGED)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (enterForeground()) dispatch(GuardEvent.START_PRESSED)
            ACTION_STOP -> stopOnceUnlocked(deadlineMs = now() + STOP_WAIT_MS)
            else -> restore()
        }
        if (prefs.state == GuardState.OFF) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(receiver)
        prefsObserver.close()
        alarm.stop()
        unplugLock.release()
        alarmLock.release()
        isRunning = false
        super.onDestroy()
    }

    /**
     * Perintah dari tombol Quick Settings bisa datang sesaat sebelum sistem menyatakan kunci terbuka.
     * Karena itu perintahnya ditunggu sebentar, dan tetap tidak berlaku selama HP terkunci. Pengecualiannya
     * hanya alarm yang sedang berbunyi, jika pengguna mengizinkannya dihentikan tanpa membuka kunci.
     */
    private fun stopOnceUnlocked(deadlineMs: Long) {
        val allowedWhileLocked = prefs.stopWhileLocked && prefs.state == GuardState.ALARMING
        if (allowedWhileLocked || !keyguard.isKeyguardLocked) dispatch(GuardEvent.STOP_PRESSED)
        else if (now() < deadlineMs) handler.postDelayed({ stopOnceUnlocked(deadlineMs) }, STOP_CHECK_MS)
    }

    /** Sistem menghidupkan ulang service. Status terakhir dilanjutkan, bukan dimulai dari awal. */
    private fun restore() {
        if (prefs.state == GuardState.OFF) return
        if (!enterForeground()) {
            // Status sengaja tidak diubah, supaya app bisa memberi tahu bahwa penjagaan sempat terhenti.
            stopSelf()
            return
        }
        val alarmEnded = prefs.state == GuardState.ALARMING && isPhoneOpen()
        dispatch(if (alarmEnded) GuardEvent.UNLOCKED else GuardEvent.RESTORED)
        if (prefs.state == GuardState.GUARDING && !battery.plugged) startUnplugWindow()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> onBattery(battery.copy(plugged = true))
                Intent.ACTION_POWER_DISCONNECTED -> onBattery(battery.copy(plugged = false))
                Intent.ACTION_BATTERY_CHANGED -> onBattery(BatteryReading.from(intent))
                Intent.ACTION_SCREEN_ON -> presence.onScreenOn(keyguard.isKeyguardLocked, now())
                Intent.ACTION_SCREEN_OFF -> presence.onScreenOff()
                Intent.ACTION_USER_PRESENT -> if (presence.onUserPresent(keyguard.isDeviceSecure)) {
                    window.onOwnerSeen()
                    notifications.cancelReminder()
                    dispatch(GuardEvent.UNLOCKED)
                }
            }
        }
    }

    private fun onBattery(reading: BatteryReading) {
        val percentChanged = reading.percent != battery.percent
        battery = reading
        if (reading.plugged) cancelUnplugWindow() else startUnplugWindow()
        if (!reading.plugged) notifications.cancelReminder()
        remindOnceFull()
        dispatch(GuardEvent.STATUS_CHANGED)
        if (percentChanged && prefs.state == GuardState.GUARDING) notifications.updateGuarding(reading.percent)
    }

    private fun remindOnceFull() {
        if (!battery.full || fullSeen) return
        fullSeen = true
        if (prefs.remindWhenFull && prefs.state == GuardState.GUARDING) notifications.remindFull()
    }

    private fun startUnplugWindow() {
        if (prefs.state != GuardState.GUARDING || window.isRunning) return
        unplugLock.acquire(UNPLUG_LOCK_TIMEOUT_MS)
        window.start(ownerPresent = isPhoneOpen())
        handler.postDelayed(windowEnd, UnplugWindow.DELAY_MS)
    }

    private fun cancelUnplugWindow() {
        if (!window.isRunning) return
        handler.removeCallbacks(windowEnd)
        window.cancel()
        unplugLock.release()
    }

    private fun finishUnplugWindow() {
        if (isPhoneOpen()) window.onOwnerSeen()
        val ownerPresent = window.finish() ?: return
        dispatch(if (ownerPresent) GuardEvent.UNPLUGGED_OWNER_PRESENT else GuardEvent.UNPLUGGED_OWNER_ABSENT)
        unplugLock.release()
    }

    private fun dispatch(event: GuardEvent) {
        val conditions = Conditions(battery.plugged, battery.full, prefs.keepGuardingWhenFull)
        val decision = GuardLogic.decide(prefs.state, event, conditions)
        if (decision.state != prefs.state) prefs.state = decision.state
        when (decision.effect) {
            GuardEffect.NONE -> Unit
            GuardEffect.BEGIN_GUARDING -> notifications.cancelFull()
            GuardEffect.START_ALARM -> startAlarm()
            GuardEffect.STOP_ALARM, GuardEffect.END_GUARDING -> shutDown()
            GuardEffect.SAY_STOPPED -> {
                Toast.makeText(this, R.string.guard_stopped, Toast.LENGTH_SHORT).show()
                shutDown()
            }
            GuardEffect.NOTIFY_FULL -> {
                notifications.showFull()
                shutDown()
            }
            // Pesannya ditampilkan oleh MainActivity sebelum service dimulai.
            GuardEffect.ASK_PLUG_IN, GuardEffect.SAY_ALREADY_FULL -> shutDown()
        }
    }

    /** Bunyi selalu didahulukan. Notifikasi dan layar alarm boleh gagal tanpa menggagalkan alarm. */
    private fun startAlarm() {
        alarmLock.acquire()
        alarm.start()
        enterForeground()
    }

    private fun shutDown() {
        cancelUnplugWindow()
        alarm.stop()
        // Volume juga bisa tersisa dari alarm yang terputus karena app dimatikan sistem.
        restoreAlarmVolume(this, prefs)
        alarmLock.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun enterForeground(): Boolean {
        val ringing = prefs.state == GuardState.ALARMING
        val id = if (ringing) GuardNotifications.ID_ALARM else GuardNotifications.ID_GUARD
        // Kalau kunci belum aktif, layar tidak dinyalakan supaya HP sempat terkunci sendiri.
        val notification = if (ringing) {
            notifications.alarm(fullScreen = keyguard.isKeyguardLocked, stoppable = prefs.stopWhileLocked)
        } else {
            notifications.guarding(battery.percent)
        }
        return try {
            startForegroundCompat(id, notification)
            true
        } catch (e: IllegalStateException) { // termasuk ForegroundServiceStartNotAllowedException
            false
        } catch (e: SecurityException) {
            false
        }
    }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(id, notification)
        }
    }

    private fun isPhoneOpen(): Boolean {
        presence.sync(power.isInteractive, keyguard.isKeyguardLocked, now())
        return presence.isOpen(now())
    }

    private fun now() = SystemClock.elapsedRealtime()

    companion object {
        private const val ACTION_START = "dev.chargeralarm.action.START"
        private const val ACTION_STOP = "dev.chargeralarm.action.STOP"
        private const val UNPLUG_LOCK_TIMEOUT_MS = 5_000L
        private const val STOP_WAIT_MS = 3_000L
        private const val STOP_CHECK_MS = 100L

        @Volatile
        var isRunning = false
            private set

        /** Harus dipanggil saat app sedang tampil, karena Android melarang memulainya dari background. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, GuardService::class.java).setAction(ACTION_START))
        }

        /** Menghentikan penjagaan atau alarm. Selama HP terkunci, hanya berlaku sesuai [stopOnceUnlocked]. */
        fun stop(context: Context) {
            if (isRunning) context.startService(stopIntent(context))
        }

        fun stopIntent(context: Context): Intent = Intent(context, GuardService::class.java).setAction(ACTION_STOP)
    }
}
