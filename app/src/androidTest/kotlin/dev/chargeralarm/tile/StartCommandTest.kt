package dev.chargeralarm.tile

import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.chargeralarm.Device
import dev.chargeralarm.Device.always
import dev.chargeralarm.Device.eventually
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import dev.chargeralarm.ui.MainActivity
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Perintah mulai yang dikirim tombol Quick Settings ke layar utama. */
@RunWith(AndroidJUnit4::class)
class StartCommandTest {
    private val prefs = GuardPrefs(Device.context)
    private var screen: Activity? = null

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= 33) {
            Device.shell("pm grant ${Device.context.packageName} android.permission.POST_NOTIFICATIONS")
        }
        Device.reset()
        Device.level(50)
        Device.plug()
    }

    @After
    fun tearDown() {
        Device.reset()
        screen?.finish()
    }

    private fun command() = Intent(Device.context, MainActivity::class.java).setAction(MainActivity.ACTION_START_GUARD)

    private fun eventuallyGuarding() = eventually("menjaga") { prefs.state == GuardState.GUARDING }

    private fun stopGuard() {
        GuardService.stop(Device.context)
        eventually("berhenti") { prefs.state == GuardState.OFF && !GuardService.isRunning }
    }

    @Test
    fun startCommandStartsGuard() {
        screen = Device.openApp(command())
        eventuallyGuarding()
    }

    @Test
    fun startCommandWorksWhenAppIsAlreadyOpen() {
        val open = Device.openApp()
        screen = open
        Device.onMain { open.startActivity(command()) }
        eventuallyGuarding()
    }

    @Test
    fun startCommandWhileGuardingDoesNothing() {
        val open = Device.openApp(command())
        screen = open
        eventuallyGuarding()
        Device.onMain { open.startActivity(command()) }
        always("tetap menjaga", 1_000) { prefs.state == GuardState.GUARDING }
    }

    @Test
    fun startCommandWorksAfterGuardWasKilled() {
        prefs.state = GuardState.ALARMING // status tersimpan, tetapi service tidak berjalan
        screen = Device.openApp(command())
        eventually("menjaga lagi") { prefs.state == GuardState.GUARDING && GuardService.isRunning }
    }

    /** Perintah bisa sampai sebelum sistem menyatakan kunci terbuka. */
    @Test
    fun startCommandWorksAfterGuardWasKilledEvenIfStillLocked() {
        Device.setPin()
        val open = Device.openApp()
        screen = open
        Device.lock()
        Device.onMain {
            prefs.state = GuardState.GUARDING // status tersimpan, tetapi service tidak berjalan
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(open, command())
        }
        eventually("menjaga lagi") { prefs.state == GuardState.GUARDING && GuardService.isRunning }
    }

    @Test
    fun rotationDoesNotRestartGuard() {
        val open = Device.openApp(command())
        screen = open
        eventuallyGuarding()
        stopGuard()
        Device.onMain { open.recreate() }
        always("tetap mati", 1_500) { prefs.state == GuardState.OFF }
    }

    @Test
    fun reopeningFromRecentsDoesNotRestartGuard() {
        screen = Device.openApp(command().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        always("tetap mati", 1_500) { prefs.state == GuardState.OFF }
    }
}
