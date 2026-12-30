package dev.chargeralarm.tile

import android.app.Activity
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chargeralarm.Device
import dev.chargeralarm.Device.always
import dev.chargeralarm.Device.eventually
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Menekan tombol Quick Settings yang sebenarnya di layar kunci, lalu memasukkan PIN. */
@RunWith(AndroidJUnit4::class)
class TileOnLockScreenTest {
    private val prefs = GuardPrefs(Device.context)
    private val tile = "${Device.context.packageName}/.tile.GuardTileService"
    private lateinit var screen: Activity

    @Before
    fun setUp() {
        Device.reset()
        Device.level(50)
        Device.plug()
        Device.setPin()
        Device.shell("cmd statusbar add-tile $tile")
        screen = Device.openApp()
        GuardService.start(Device.context)
        eventually("menjaga") { GuardService.isRunning && prefs.state == GuardState.GUARDING }
        Device.lock()
    }

    @After
    fun tearDown() {
        Device.shell("cmd statusbar remove-tile $tile")
        Device.reset()
        screen.finish()
    }

    /** Tombol diketuk di layar, karena `cmd statusbar click-tile` tidak berfungsi selama HP terkunci. */
    private fun tapTileAndEnterPin() {
        Device.wake()
        SystemClock.sleep(1_000) // Sistem mengabaikan masukan selama animasi layar menyala.
        Device.shell("cmd statusbar expand-settings")
        SystemClock.sleep(1_000)
        Device.tap("Jaga charger")
        SystemClock.sleep(1_500)
        Device.enterPin()
    }

    @Test
    fun stopsGuardAfterPin() {
        tapTileAndEnterPin()
        eventually("penjagaan berhenti") { prefs.state == GuardState.OFF && !GuardService.isRunning }
    }

    @Test
    fun stoppingAlarmDoesNotStartGuardAgain() {
        Device.unplug()
        eventually("alarm berbunyi") { Device.isRinging() }
        Device.plug()
        tapTileAndEnterPin()
        eventually("alarm berhenti") { !Device.isRinging() }
        always("tidak menjaga lagi", 2_500) { prefs.state == GuardState.OFF }
    }
}
