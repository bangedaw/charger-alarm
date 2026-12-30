package dev.chargeralarm.ui

import android.app.AlertDialog
import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.chargeralarm.Device
import dev.chargeralarm.Device.always
import dev.chargeralarm.Device.eventually
import dev.chargeralarm.Views
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import dev.chargeralarm.sound.SoundStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    private val prefs = GuardPrefs(Device.context)
    private var screen: MainActivity? = null

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= 33) {
            Device.shell("pm grant ${Device.context.packageName} android.permission.POST_NOTIFICATIONS")
        }
        Device.reset()
        prefs.guardInterrupted = false
        prefs.savedAlarmVolume = null
        Device.level(64)
        Device.plug()
    }

    @After
    fun tearDown() {
        Device.reset()
        screen?.finish()
        prefs.soundName = null
        SoundStore.create(Device.context).useSiren()
    }

    private fun open(): MainActivity = (Device.openApp() as MainActivity).also { screen = it }

    private fun MainActivity.eventuallyShows(text: String) =
        eventually("tampil \"$text\", padahal ${Views.textsIn(this)}") { Views.shows(this, text) }

    @Test
    fun buttonFollowsState() {
        val screen = open()
        Views.click(screen, "JAGA")
        screen.eventuallyShows("BERHENTI")
        assertEquals(GuardState.GUARDING, prefs.state)
        Views.click(screen, "BERHENTI")
        screen.eventuallyShows("JAGA")
        eventually("service berhenti") { !GuardService.isRunning }
    }

    @Test
    fun alarmCanBeStoppedFromAppWithoutScreenLock() {
        Device.disableLock()
        val screen = open()
        Views.click(screen, "JAGA")
        eventually("menjaga") { prefs.state == GuardState.GUARDING }
        Device.sleep()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        Device.wake()
        screen.eventuallyShows("HENTIKAN ALARM")
        Views.click(screen, "HENTIKAN ALARM")
        eventually("alarm berhenti") { !Device.isRinging() }
        screen.eventuallyShows("JAGA")
    }

    @Test
    fun guardWithoutChargerShowsMessage() {
        Device.unplug()
        val screen = open()
        Views.click(screen, "JAGA")
        screen.eventuallyShows("Colokkan charger dulu")
        always("tidak menjaga", 500) { prefs.state == GuardState.OFF && !GuardService.isRunning }
        Device.plug()
        eventually("pesan hilang") { !Views.shows(screen, "Colokkan charger dulu") }
    }

    @Test
    fun guardWhenFullAndToggleOffShowsMessage() {
        Device.level(100)
        prefs.keepGuardingWhenFull = false
        val screen = open()
        Views.click(screen, "JAGA")
        screen.eventuallyShows("Baterai sudah penuh. Nyalakan \"Tetap jaga setelah penuh\" untuk tetap menjaga.")
        assertEquals(GuardState.OFF, prefs.state)
    }

    @Test
    fun batteryLabels() {
        val screen = open()
        Device.shell("dumpsys battery set status 2")
        screen.eventuallyShows("64%")
        screen.eventuallyShows("Sedang mengisi")
        Device.shell("dumpsys battery set status 4")
        screen.eventuallyShows("Charger terpasang, tidak mengisi")
        Device.level(100)
        screen.eventuallyShows("Baterai penuh")
        Device.unplug()
        screen.eventuallyShows("Charger tidak terpasang")
    }

    @Test
    fun toggleIsSaved() {
        val screen = open()
        Views.click(screen, "Tetap jaga setelah penuh")
        eventually("tersimpan") { !prefs.keepGuardingWhenFull }
        Views.click(screen, "Tetap jaga setelah penuh")
        eventually("tersimpan") { prefs.keepGuardingWhenFull }
    }

    @Test
    fun previewStopsWhenLeavingScreen() {
        val screen = open()
        Views.click(screen, "Suara alarm")
        Device.onMain { screen.soundDialog!!.getButton(AlertDialog.BUTTON_NEUTRAL).performClick() }
        eventually("contoh berbunyi") { Device.isRinging() }
        Device.shell("input keyevent KEYCODE_HOME")
        eventually("contoh berhenti", timeoutMs = 3_000) { !Device.isRinging() }
    }

    @Test
    fun showsChosenSoundName() {
        prefs.soundName = "maling.mp3"
        open().eventuallyShows("maling.mp3")
    }

    @Test
    fun interruptedGuardIsReportedUntilGuardingAgain() {
        prefs.state = GuardState.ALARMING // status tersimpan, tetapi service tidak berjalan
        prefs.savedAlarmVolume = 2
        Device.alarmVolume = Device.maxAlarmVolume
        val warning = "Penjagaan sempat terhenti. Izinkan app berjalan di background."
        val first = open()
        first.eventuallyShows(warning)
        assertEquals(GuardState.OFF, prefs.state)
        eventually("volume semula") { Device.alarmVolume == 2 }
        assertNull(prefs.savedAlarmVolume)
        first.finish()

        val second = open()
        second.eventuallyShows(warning)
        Views.click(second, "JAGA")
        second.eventuallyShows("BERHENTI")
        assertFalse(Views.shows(second, warning))
    }

    /**
     * Setelah app dimatikan sistem, layar ini bisa hidup lagi lebih dulu daripada service.
     * Selama HP terkunci, status harus dibiarkan supaya service bisa melanjutkan penjagaan.
     */
    @Test
    fun interruptedGuardIsLeftForServiceWhileLocked() {
        Device.setPin()
        val screen = open()
        Device.lock()
        Device.onMain {
            prefs.state = GuardState.GUARDING
            InstrumentationRegistry.getInstrumentation().callActivityOnResume(screen)
        }
        assertEquals(GuardState.GUARDING, prefs.state)
        assertFalse(prefs.guardInterrupted)
        Device.unlock()
        screen.eventuallyShows("Penjagaan sempat terhenti. Izinkan app berjalan di background.")
        assertEquals(GuardState.OFF, prefs.state)
    }

    /** Sejak Android 9, mode Jangan Ganggu "hanya prioritas" bisa diatur supaya ikut membisukan alarm. */
    @Test
    fun doNotDisturbThatMutesAlarmsIsReported() {
        assumeTrue(Build.VERSION.SDK_INT >= 28)
        val notifications = Device.context.getSystemService(NotificationManager::class.java)
        Device.shell("cmd notification allow_dnd ${Device.context.packageName}")
        val original = notifications.notificationPolicy
        try {
            notifications.notificationPolicy = NotificationManager.Policy(0, 0, 0)
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            eventually("Jangan Ganggu aktif") {
                notifications.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY
            }
            open().eventuallyShows("Mode Jangan Ganggu membisukan alarm.")
        } finally {
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            notifications.notificationPolicy = original
            Device.shell("cmd notification disallow_dnd ${Device.context.packageName}")
        }
    }

    @Test
    fun missingScreenLockIsReported() {
        val warning = "Kunci layar belum aktif. Siapa pun bisa menghentikan alarm."
        open().eventuallyShows(warning)
        screen!!.finish()
        Device.setPin()
        val screen = open()
        screen.eventuallyShows("JAGA")
        assertFalse(Views.shows(screen, warning))
    }
}
