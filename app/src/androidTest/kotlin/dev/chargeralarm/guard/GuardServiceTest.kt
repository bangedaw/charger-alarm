package dev.chargeralarm.guard

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chargeralarm.Device
import dev.chargeralarm.Device.always
import dev.chargeralarm.Device.eventually
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuardServiceTest {
    private val prefs = GuardPrefs(Device.context)
    private lateinit var activity: Activity

    @Before
    fun setUp() {
        Device.reset()
        Device.level(50)
        Device.plug()
        Device.alarmVolume = 2
        activity = Device.openApp()
    }

    @After
    fun tearDown() {
        Device.reset()
        activity.finish()
    }

    private fun guard() {
        GuardService.start(Device.context)
        eventually("menjaga") { GuardService.isRunning && prefs.state == GuardState.GUARDING }
    }

    private fun ring() {
        guard()
        Device.lock()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
    }

    @Test
    fun ringsWithinTwoSecondsWhenUnpluggedWhileLocked() {
        Device.setPin()
        guard()
        Device.lock()
        val start = SystemClock.elapsedRealtime()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        val elapsed = SystemClock.elapsedRealtime() - start
        assertTrue("berbunyi setelah $elapsed ms", elapsed <= 2_000)
        assertEquals(GuardState.ALARMING, prefs.state)
    }

    @Test
    fun realUnlockStopsAlarmAndRestoresVolume() {
        Device.setPin()
        ring()
        Device.unlock()
        eventually("alarm berhenti") { !Device.isRinging() && prefs.state == GuardState.OFF }
        eventually("volume semula") { Device.alarmVolume == 2 }
        eventually("service berhenti") { !GuardService.isRunning }
    }

    @Test
    fun keepsRingingWhenPluggedBack() {
        Device.setPin()
        ring()
        Device.plug()
        always("alarm terus berbunyi", 2_000) { Device.isRinging() }
    }

    @Test
    fun unplugWhileOpenEndsSilently() {
        guard()
        Device.unplug()
        eventually("service berhenti") { !GuardService.isRunning }
        assertEquals(GuardState.OFF, prefs.state)
        assertFalse(Device.isRinging())
    }

    @Test
    fun shortDisconnectDoesNotRing() {
        Device.setPin()
        guard()
        Device.lock()
        Device.unplug()
        SystemClock.sleep(300)
        Device.plug()
        always("tetap menjaga tanpa bunyi", 2_000) { prefs.state == GuardState.GUARDING && !Device.isRinging() }
    }

    @Test
    fun wakingScreenWithoutLockDoesNotStopAlarm() {
        Device.disableLock()
        guard()
        Device.sleep()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        Device.wake()
        always("alarm terus berbunyi", 3_000) { Device.isRinging() }
        GuardService.stop(Device.context)
        eventually("alarm berhenti") { !Device.isRinging() }
    }

    @Test
    fun screenWokenDuringUnplugStillRings() {
        Device.disableLock()
        guard()
        Device.sleep()
        Device.unplug()
        Device.wake()
        eventually("alarm berbunyi", timeoutMs = 2_500) { Device.isRinging() }
    }

    @Test
    fun stopIsIgnoredWhileLocked() {
        Device.setPin()
        ring()
        GuardService.stop(Device.context)
        always("alarm terus berbunyi", 1_500) { Device.isRinging() }
    }

    @Test
    fun alarmStopsWhileLockedIfAllowed() {
        prefs.stopWhileLocked = true
        Device.setPin()
        ring()
        GuardService.stop(Device.context)
        eventually("alarm berhenti") { !Device.isRinging() && prefs.state == GuardState.OFF }
    }

    /** Izin itu hanya untuk alarm. Kalau penjagaan juga bisa dihentikan, HP bisa diambil tanpa bunyi. */
    @Test
    fun guardStillNeedsUnlockToStop() {
        prefs.stopWhileLocked = true
        Device.setPin()
        guard()
        Device.lock()
        GuardService.stop(Device.context)
        always("tetap menjaga", 4_000) { prefs.state == GuardState.GUARDING }
    }

    private fun reminderShown() = Device.context.getSystemService(NotificationManager::class.java)
        .activeNotifications.any { it.notification.channelId == "reminder" }

    @Test
    fun remindsOnceWhenFull() {
        prefs.remindWhenFull = true
        guard()
        Device.level(100)
        eventually("pengingat muncul") { reminderShown() }
        Device.context.getSystemService(NotificationManager::class.java).cancelAll()
        Device.level(99)
        Device.level(100)
        always("tidak mengingatkan lagi", 1_500) { !reminderShown() }
        assertEquals(GuardState.GUARDING, prefs.state)
    }

    @Test
    fun remindsEvenIfGuardEndsWhenFull() {
        prefs.remindWhenFull = true
        prefs.keepGuardingWhenFull = false
        guard()
        Device.level(100)
        eventually("penjagaan selesai") { !GuardService.isRunning }
        assertTrue(reminderShown())
        Device.context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    /** Tombol Quick Settings mengirim perintah ini begitu PIN benar, sesaat sebelum kunci dinyatakan terbuka. */
    @Test
    fun stopSentJustBeforeUnlockIsKept() {
        guard()
        Device.lock()
        Device.wake()
        GuardService.stop(Device.context)
        Device.unlock()
        eventually("service berhenti") { !GuardService.isRunning && prefs.state == GuardState.OFF }
    }

    @Test
    fun stopSentLongBeforeUnlockIsForgotten() {
        Device.setPin()
        guard()
        Device.lock()
        GuardService.stop(Device.context)
        SystemClock.sleep(4_000)
        Device.unlock()
        always("tetap menjaga", 1_500) { prefs.state == GuardState.GUARDING }
    }

    /** App mati saat alarm berbunyi, lalu pemilik membuka kunci sebelum sistem menghidupkan app lagi. */
    @Test
    fun volumeIsRestoredWhenUnlockedBeforeRestart() {
        Device.alarmVolume = Device.maxAlarmVolume
        prefs.savedAlarmVolume = 2
        prefs.state = GuardState.ALARMING
        Device.context.startService(Intent(Device.context, GuardService::class.java))
        eventually("alarm selesai") { prefs.state == GuardState.OFF && !GuardService.isRunning }
        assertEquals(2, Device.alarmVolume)
    }

    @Test
    fun stopEndsGuard() {
        guard()
        GuardService.stop(Device.context)
        eventually("service berhenti") { !GuardService.isRunning && prefs.state == GuardState.OFF }
    }

    @Test
    fun fullEndsGuardWhenKeepGuardingIsOff() {
        prefs.keepGuardingWhenFull = false
        guard()
        Device.level(100)
        eventually("penjagaan selesai") { !GuardService.isRunning && prefs.state == GuardState.OFF }
        assertFalse(Device.isRinging())
    }

    @Test
    fun fullKeepsGuardingWhenKeepGuardingIsOn() {
        guard()
        Device.level(100)
        always("tetap menjaga", 1_500) { prefs.state == GuardState.GUARDING }
    }

    @Test
    fun turningKeepGuardingOffWhileFullEndsGuard() {
        guard()
        Device.level(100)
        always("tetap menjaga", 500) { prefs.state == GuardState.GUARDING }
        Device.onMain { prefs.keepGuardingWhenFull = false }
        eventually("penjagaan selesai") { !GuardService.isRunning && prefs.state == GuardState.OFF }
    }

    @Test
    fun holdsNoWakeLockWhileGuarding() {
        Device.setPin()
        guard()
        Device.lock()
        assertEquals(emptyList<String>(), heldWakeLocks())
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        eventually("wakelock alarm dipegang") { heldWakeLocks().any { "ChargerAlarm:alarm" in it } }
    }

    /** Hanya bagian wakelock yang sedang aktif. `dumpsys power` juga memuat riwayat yang sudah dilepas. */
    private fun heldWakeLocks(): List<String> = Device.shell("dumpsys power").lines()
        .dropWhile { !it.startsWith("Wake Locks:") }
        .takeWhile { it.isNotBlank() }
        .filter { "ChargerAlarm:" in it }

    @Test
    fun ringsWhenNotificationsAreBlocked() {
        Device.shell("appops set ${Device.context.packageName} POST_NOTIFICATION ignore")
        try {
            Device.setPin()
            ring()
        } finally {
            Device.shell("appops set ${Device.context.packageName} POST_NOTIFICATION allow")
        }
    }
}
