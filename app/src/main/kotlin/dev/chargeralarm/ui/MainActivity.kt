package dev.chargeralarm.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import dev.chargeralarm.R
import dev.chargeralarm.alarm.restoreAlarmVolume
import dev.chargeralarm.guard.BatteryReading
import dev.chargeralarm.guard.Conditions
import dev.chargeralarm.guard.GuardEffect
import dev.chargeralarm.guard.GuardEvent
import dev.chargeralarm.guard.GuardLogic
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import dev.chargeralarm.sound.ImportResult
import dev.chargeralarm.sound.SoundPreview
import dev.chargeralarm.sound.SoundStore
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var prefs: GuardPrefs
    private lateinit var keyguard: KeyguardManager
    private lateinit var power: PowerManager
    private lateinit var sounds: SoundStore
    private lateinit var preview: SoundPreview
    private lateinit var battery: BatteryReading
    private var prefsObserver: AutoCloseable? = null

    /** Alasan "JAGA" ditolak, ditampilkan sampai kondisinya berubah. */
    private var refusal = GuardEffect.NONE

    internal var soundDialog: AlertDialog? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = GuardPrefs(this)
        keyguard = getSystemService(KeyguardManager::class.java)
        power = getSystemService(PowerManager::class.java)
        sounds = SoundStore.create(this)
        preview = SoundPreview(this, sounds)
        battery = BatteryReading.current(this)

        findViewById<Button>(R.id.main_button).setOnClickListener { onMainButton() }
        findViewById<View>(R.id.sound_row).setOnClickListener { showSoundDialog() }
        for ((id, setting) in toggles) {
            findViewById<Switch>(id).setOnCheckedChangeListener { _, checked ->
                if (checked != setting.get(prefs)) setting.set(prefs, checked)
            }
        }
        if (savedInstanceState == null) handleStartCommand(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStartCommand(intent)
    }

    override fun onStart() {
        super.onStart()
        prefsObserver = prefs.observe(::render)
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onResume() {
        super.onResume()
        if (isPhoneOpen()) clearInterruptedGuard()
        render()
    }

    /** Saat kunci dibuka, onResume bisa terpanggil sebelum kunci dianggap terbuka. Fokus datang setelahnya. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (isPhoneOpen()) clearInterruptedGuard()
            render()
        }
    }

    override fun onStop() {
        soundDialog?.dismiss()
        unregisterReceiver(batteryReceiver)
        prefsObserver?.close()
        super.onStop()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val previous = battery
            battery = BatteryReading.from(intent)
            if (battery.plugged != previous.plugged || battery.full != previous.full) refusal = GuardEffect.NONE
            render()
        }
    }

    // Penjagaan

    private fun isPhoneOpen() = power.isInteractive && !keyguard.isKeyguardLocked

    /**
     * Membersihkan sisa penjagaan yang dimatikan sistem, dan mencatatnya supaya pengguna diberi tahu.
     *
     * Selama HP terkunci, jangan dipanggil tanpa permintaan pengguna. Sistem bisa menghidupkan layar ini lebih dulu
     * daripada [GuardService], dan membersihkannya saat itu akan membatalkan penjagaan yang hendak dilanjutkan.
     */
    private fun clearInterruptedGuard() {
        if (isInterrupted(prefs.state, GuardService.isRunning)) {
            prefs.guardInterrupted = true
            prefs.state = GuardState.OFF
        }
        // Volume tersisa hanya jika app mati saat alarm berbunyi.
        if (prefs.state == GuardState.OFF) restoreAlarmVolume(this, prefs)
    }

    private fun onMainButton() {
        if (prefs.state != GuardState.OFF) {
            GuardService.stop(this)
        } else if (needsNotificationPermission()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        } else {
            startGuard()
        }
    }

    /** Penjagaan tetap dimulai walau izinnya ditolak, karena alarm tidak bergantung pada notifikasi. */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQUEST_NOTIFICATIONS) startGuard()
    }

    private fun needsNotificationPermission() =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    private fun startGuard() {
        battery = BatteryReading.current(this)
        val conditions = Conditions(battery.plugged, battery.full, prefs.keepGuardingWhenFull)
        val decision = GuardLogic.decide(GuardState.OFF, GuardEvent.START_PRESSED, conditions)
        if (decision.state == GuardState.GUARDING) {
            refusal = GuardEffect.NONE
            prefs.guardInterrupted = false
            GuardService.start(this)
        } else {
            refusal = decision.effect
        }
        render()
    }

    /** Dikirim tombol Quick Settings. Hanya diproses sekali, bukan setiap kali layar dibuat ulang. */
    private fun handleStartCommand(intent: Intent) {
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (intent.action != ACTION_START_GUARD || fromHistory) return
        intent.action = Intent.ACTION_MAIN
        // Perintah ini bisa datang sesaat sebelum kunci dinyatakan terbuka, jadi kuncinya tidak diperiksa.
        clearInterruptedGuard()
        if (prefs.state == GuardState.OFF) onMainButton()
    }

    // Suara

    private fun showSoundDialog() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.sound)
            .setItems(arrayOf(getString(R.string.pick_file), getString(R.string.use_siren))) { _, which ->
                if (which == 0) pickSound() else useSiren()
            }
            .setNeutralButton(R.string.try_sound, null)
            .setNegativeButton(R.string.close, null)
            .setOnDismissListener {
                preview.stop()
                soundDialog = null
            }
            .show()
        soundDialog = dialog
        // Dipasang setelah tampil, supaya menekan "Coba suara" tidak menutup pilihannya.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
            setOnClickListener {
                setText(R.string.stop_sound)
                preview.toggle { setText(R.string.try_sound) }
            }
        }
    }

    private fun pickSound() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_SOUND)
        } catch (e: ActivityNotFoundException) {
            showToast(R.string.sound_read_failed)
        }
    }

    private fun useSiren() {
        sounds.useSiren()
        prefs.soundName = null
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode == REQUEST_SOUND && resultCode == RESULT_OK && uri != null) importSound(uri)
    }

    private fun importSound(uri: Uri) {
        importer.execute {
            val result = sounds.import { contentResolver.openInputStream(uri) }
            val name = if (result == ImportResult.OK) displayName(uri) else null
            runOnUiThread {
                when (result) {
                    ImportResult.OK -> prefs.soundName = name ?: getString(R.string.own_sound)
                    ImportResult.TOO_LARGE -> showToast(R.string.sound_too_large)
                    ImportResult.NOT_PLAYABLE -> showToast(R.string.sound_not_playable)
                    ImportResult.READ_FAILED -> showToast(R.string.sound_read_failed)
                }
            }
        }
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (e: RuntimeException) {
        null // Nama hanya untuk ditampilkan, jadi penyedia file yang bermasalah tidak menggagalkan impor.
    }

    private fun showToast(text: Int) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()

    // Tampilan

    private fun render() {
        findViewById<TextView>(R.id.percent).text = getString(R.string.percent, battery.percent)
        findViewById<TextView>(R.id.battery_status).setText(
            when {
                !battery.plugged -> R.string.battery_unplugged
                battery.full -> R.string.battery_full
                battery.charging -> R.string.battery_charging
                else -> R.string.battery_not_charging
            },
        )
        renderMainButton()
        renderMessage()
        findViewById<TextView>(R.id.sound_name).text = prefs.soundName ?: getString(R.string.siren)
        for ((id, setting) in toggles) findViewById<Switch>(id).isChecked = setting.get(prefs)
        renderWarnings()
    }

    private fun renderMainButton() {
        val (text, background, foreground) = when (prefs.state) {
            GuardState.OFF -> Triple(R.string.guard, R.color.accent, R.color.on_accent)
            GuardState.GUARDING -> Triple(R.string.stop_guard, R.color.neutral, R.color.text)
            GuardState.ALARMING -> Triple(R.string.stop_alarm_main, R.color.danger, R.color.on_danger)
        }
        findViewById<Button>(R.id.main_button).apply {
            setText(text)
            setTextColor(getColor(foreground))
            backgroundTintList = ColorStateList.valueOf(getColor(background))
        }
    }

    private fun renderMessage() {
        val text = when (refusal) {
            GuardEffect.ASK_PLUG_IN -> R.string.plug_in_first
            GuardEffect.SAY_ALREADY_FULL -> R.string.already_full
            else -> null
        }
        findViewById<TextView>(R.id.message).apply {
            visibility = if (text == null) View.GONE else View.VISIBLE
            if (text != null) setText(text)
        }
    }

    private fun renderWarnings() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        val warnings = warningsFor(
            PhoneStatus(
                guardInterrupted = prefs.guardInterrupted,
                hasScreenLock = keyguard.isDeviceSecure,
                alarmsMuted = isAlarmMuted(notificationManager),
                notificationsAllowed = notificationManager.areNotificationsEnabled(),
                batteryUnrestricted = power.isIgnoringBatteryOptimizations(packageName),
            ),
        )
        val container = findViewById<ViewGroup>(R.id.warnings)
        if (container.tag == warnings) return
        container.tag = warnings
        container.removeAllViews()
        for (warning in warnings) {
            val row = layoutInflater.inflate(R.layout.warning, container, false) as TextView
            row.setText(textOf(warning))
            row.setOnClickListener { fix(warning) }
            container.addView(row)
        }
    }

    /** Mode "hanya prioritas" juga membisukan alarm jika pengguna mematikan pengecualian untuk alarm. */
    private fun isAlarmMuted(notificationManager: NotificationManager) =
        when (notificationManager.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_NONE -> true
            NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
                getSystemService(AudioManager::class.java).isStreamMute(AudioManager.STREAM_ALARM)
            else -> false
        }

    private fun textOf(warning: Warning) = when (warning) {
        Warning.GUARD_WAS_STOPPED -> R.string.warning_interrupted
        Warning.NO_SCREEN_LOCK -> R.string.warning_no_lock
        Warning.ALARMS_MUTED -> R.string.warning_alarms_muted
        Warning.NOTIFICATIONS_OFF -> R.string.warning_notifications
        Warning.BATTERY_RESTRICTED -> R.string.warning_battery
    }

    /** Membuka halaman pengaturan yang bisa menyelesaikan masalahnya. */
    @SuppressLint("BatteryLife") // Aturan Play Store, sedangkan app ini hanya dipasang sendiri.
    private fun fix(warning: Warning) {
        val intent = when (warning) {
            Warning.GUARD_WAS_STOPPED -> return VendorSettings.open(this)
            Warning.NO_SCREEN_LOCK -> Intent(Settings.ACTION_SECURITY_SETTINGS)
            Warning.ALARMS_MUTED -> Intent(Settings.ACTION_SOUND_SETTINGS)
            Warning.NOTIFICATIONS_OFF -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            Warning.BATTERY_RESTRICTED -> Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", packageName, null),
            )
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            VendorSettings.open(this)
        } catch (e: SecurityException) { // Sebagian merek melarang app lain membuka halamannya.
            VendorSettings.open(this)
        }
    }

    companion object {
        const val ACTION_START_GUARD = "dev.chargeralarm.START_GUARD"
        private const val REQUEST_NOTIFICATIONS = 1
        private const val REQUEST_SOUND = 2

        private val toggles = listOf(
            R.id.remind_when_full to GuardPrefs::remindWhenFull,
            R.id.keep_guarding to GuardPrefs::keepGuardingWhenFull,
            R.id.stop_while_locked to GuardPrefs::stopWhileLocked,
        )

        /** Satu thread, supaya dua impor tidak menulis ke file sementara yang sama. */
        private val importer = Executors.newSingleThreadExecutor()
    }
}
