package dev.chargeralarm.alarm

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.PowerManager
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chargeralarm.Device
import dev.chargeralarm.Device.always
import dev.chargeralarm.Device.eventually
import dev.chargeralarm.Views
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmActivityTest {
    private val prefs = GuardPrefs(Device.context)
    private lateinit var main: Activity

    @Before
    fun setUp() {
        Device.reset()
        Device.level(50)
        Device.plug()
        main = Device.openApp()
        GuardService.start(Device.context)
        eventually("menjaga") { prefs.state == GuardState.GUARDING }
    }

    @After
    fun tearDown() {
        Device.reset()
        main.finish()
    }

    private fun ringWhileLocked() {
        Device.setPin()
        Device.lock()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
    }

    private fun alarmScreen(): AlarmActivity {
        eventually("layar alarm tampil", timeoutMs = 8_000) { Views.resumed<AlarmActivity>() != null }
        return Views.resumed<AlarmActivity>()!!
    }

    @Test
    fun appearsOverLockScreenWhenAlarmStarts() {
        ringWhileLocked()
        val screen = alarmScreen()
        assertTrue(Device.context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        assertTrue(Views.shows(screen, "Charger dicabut"))
        assertTrue(Views.shows(screen, "Buka kunci untuk menghentikan"))
        assertTrue(Views.shows(screen, "Buka kunci"))
    }

    @Test
    fun volumeKeysAreConsumed() {
        ringWhileLocked()
        val screen = alarmScreen()
        for (key in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)) {
            Device.onMain { assertTrue(screen.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))) }
        }
    }

    @Test
    fun finishesWhenUnlocked() {
        ringWhileLocked()
        val screen = alarmScreen()
        Device.unlock()
        eventually("alarm berhenti") { !Device.isRinging() }
        eventually("layar alarm tertutup") { screen.isFinishing || screen.isDestroyed }
    }

    @Test
    fun unlockButtonLeadsToPinEntry() {
        ringWhileLocked()
        val screen = alarmScreen()
        eventually("layar alarm siap disentuh") { screen.hasWindowFocus() }
        Thread.sleep(1_000) // Animasi layar menyala. Permintaan membuka kunci sebelum itu diabaikan sistem.
        Views.click(screen, "Buka kunci")
        Thread.sleep(1_500) // Animasi layar PIN.
        Device.enterPin()
        eventually("alarm berhenti") { !Device.isRinging() && prefs.state == GuardState.OFF }
    }

    @Test
    fun stopsWithoutUnlockIfAllowed() {
        prefs.stopWhileLocked = true
        ringWhileLocked()
        val screen = alarmScreen()
        assertFalse(Views.shows(screen, "Buka kunci untuk menghentikan"))
        Views.click(screen, "Hentikan alarm")
        eventually("alarm berhenti") { !Device.isRinging() }
        assertTrue(Device.context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
    }

    @Test
    fun notShownWhenLockIsNotActive() {
        Device.disableLock()
        Device.sleep()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        val power = Device.context.getSystemService(PowerManager::class.java)
        always("layar tetap mati", 2_000) { !power.isInteractive && Views.resumed<AlarmActivity>() == null }
    }

    @Test
    fun offersStopButtonWhenLockIsNotActive() {
        Device.disableLock()
        Device.sleep()
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        Device.wake()
        val screen = Device.openApp(Intent(Device.context, AlarmActivity::class.java))
        Views.click(screen, "Hentikan alarm")
        eventually("alarm berhenti") { !Device.isRinging() }
        eventually("layar alarm tertutup") { screen.isFinishing || screen.isDestroyed }
    }
}
