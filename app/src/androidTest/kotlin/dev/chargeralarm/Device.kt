package dev.chargeralarm

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import dev.chargeralarm.ui.MainActivity
import org.junit.Assert.assertTrue

/** Mengendalikan emulator seperti yang dilakukan pengguna: mencabut charger, mengunci, membuka kunci. */
object Device {
    init {
        // Uji ini memasang dan mengetik PIN, yang bisa mengunci HP asli.
        check(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish") { "Hanya boleh dijalankan di emulator" }
    }

    private const val PIN = "1234"
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context: Context = instrumentation.targetContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes().decodeToString() }

    fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    // Baterai

    fun plug() { shell("dumpsys battery set ac 1") }
    fun unplug() { shell("dumpsys battery unplug") }
    fun level(percent: Int) { shell("dumpsys battery set level $percent") }

    // Kunci layar

    fun setPin() { shell("locksettings set-pin $PIN") }
    fun disableLock() { shell("locksettings set-disabled true") }

    fun sleep() {
        shell("input keyevent KEYCODE_SLEEP")
        eventually("layar mati") { !power.isInteractive }
    }

    /** Mematikan layar dan memastikan kunci sudah aktif. */
    fun lock() {
        sleep()
        eventually("kunci layar aktif") { keyguard.isKeyguardLocked }
    }

    fun wake() {
        shell("input keyevent KEYCODE_WAKEUP")
        eventually("layar menyala") { power.isInteractive }
    }

    /** Mencoba lagi jika layar PIN belum siap, karena sistem mengabaikan masukan selama animasi layar. */
    fun unlock() {
        wake()
        repeat(4) {
            shell("wm dismiss-keyguard")
            if (keyguard.isKeyguardLocked) shell("input swipe 500 1500 500 300") // Android 8 menolak perintah di atas.
            SystemClock.sleep(700)
            if (keyguard.isKeyguardLocked) typePin()
            if (isUnlockedWithin(1_500)) return
        }
        throw AssertionError("Kunci layar tidak bisa dibuka")
    }

    fun enterPin() {
        typePin()
        eventually("kunci layar terbuka") { !keyguard.isKeyguardLocked }
    }

    private fun typePin() {
        shell("input text $PIN")
        shell("input keyevent KEYCODE_ENTER")
    }

    private fun isUnlockedWithin(timeoutMs: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (keyguard.isKeyguardLocked) {
            if (SystemClock.elapsedRealtime() > end) return false
            SystemClock.sleep(25)
        }
        return true
    }

    /** Letak sebuah teks di layar mana pun, termasuk panel milik sistem. `null` jika tidak tampil. */
    fun find(text: String): Rect? {
        val automation = instrumentation.uiAutomation
        val info = automation.serviceInfo
        if (info.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS == 0) {
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = info
        }
        return automation.windows
            .flatMap { it.root?.findAccessibilityNodeInfosByText(text).orEmpty() }
            .firstOrNull { it.isVisibleToUser }
            ?.let { node -> Rect().also(node::getBoundsInScreen) }
    }

    fun reset() {
        unlock() // Sebelum PIN dihapus, karena layar alarm bisa sedang menutupi layar kunci.
        shell("locksettings clear --old $PIN")
        shell("locksettings set-disabled false")
        GuardService.stop(context)
        eventually("service berhenti") { !GuardService.isRunning }
        shell("dumpsys battery reset")
        GuardPrefs(context).apply {
            state = GuardState.OFF
            keepGuardingWhenFull = true
            remindWhenFull = false
            stopWhileLocked = false
        }
    }

    // Suara

    fun alarmPlaybacks(): Int =
        audio.activePlaybackConfigurations.count { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    fun isRinging() = alarmPlaybacks() > 0

    var alarmVolume: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        set(value) = audio.setStreamVolume(AudioManager.STREAM_ALARM, value, 0)

    val maxAlarmVolume: Int get() = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)

    /** Menjalankan [block] saat Jangan Ganggu "hanya prioritas" membisukan alarm. Hanya untuk Android 9 ke atas. */
    fun withAlarmsMuted(block: () -> Unit) {
        val notifications = context.getSystemService(NotificationManager::class.java)
        shell("cmd notification allow_dnd ${context.packageName}")
        val original = notifications.notificationPolicy
        try {
            notifications.notificationPolicy = NotificationManager.Policy(0, 0, 0)
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            eventually("alarm dibisukan") { audio.isStreamMute(AudioManager.STREAM_ALARM) }
            block()
        } finally {
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            notifications.notificationPolicy = original
            shell("cmd notification disallow_dnd ${context.packageName}")
        }
    }

    // App

    fun openApp(intent: Intent = Intent(context, MainActivity::class.java)): Activity =
        instrumentation.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    // Menunggu

    fun eventually(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean): Long {
        val start = SystemClock.elapsedRealtime()
        while (!condition()) {
            assertTrue("Tidak terjadi dalam $timeoutMs ms: $what", SystemClock.elapsedRealtime() - start < timeoutMs)
            SystemClock.sleep(25)
        }
        return SystemClock.elapsedRealtime() - start
    }

    /** Memastikan kondisi terus terpenuhi selama [durationMs]. */
    fun always(what: String, durationMs: Long, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + durationMs
        while (SystemClock.elapsedRealtime() < end) {
            assertTrue("Tidak bertahan selama $durationMs ms: $what", condition())
            SystemClock.sleep(50)
        }
    }
}
