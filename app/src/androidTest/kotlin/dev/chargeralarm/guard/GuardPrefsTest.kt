package dev.chargeralarm.guard

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chargeralarm.Device
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuardPrefsTest {
    @Before
    @After
    fun clear() {
        Device.context.getSharedPreferences("guard", 0).edit().clear().commit()
    }

    private fun prefs() = GuardPrefs(Device.context)

    @Test
    fun defaults() {
        assertEquals(GuardState.OFF, prefs().state)
        assertTrue(prefs().keepGuardingWhenFull)
        assertFalse(prefs().remindWhenFull)
        assertFalse(prefs().stopWhileLocked)
        assertNull(prefs().soundName)
        assertNull(prefs().savedAlarmVolume)
    }

    @Test
    fun valuesAreReadBackByNewInstance() {
        prefs().apply {
            state = GuardState.ALARMING
            keepGuardingWhenFull = false
            remindWhenFull = true
            stopWhileLocked = true
            soundName = "sirene.mp3"
            savedAlarmVolume = 0
        }
        assertEquals(GuardState.ALARMING, prefs().state)
        assertEquals(false, prefs().keepGuardingWhenFull)
        assertTrue(prefs().remindWhenFull)
        assertTrue(prefs().stopWhileLocked)
        assertEquals("sirene.mp3", prefs().soundName)
        assertEquals(0, prefs().savedAlarmVolume)
    }

    @Test
    fun nullClearsValue() {
        prefs().apply { savedAlarmVolume = 3; soundName = "a" }
        prefs().apply { savedAlarmVolume = null; soundName = null }
        assertNull(prefs().savedAlarmVolume)
        assertNull(prefs().soundName)
    }

    @Test
    fun observerIsCalledUntilClosed() {
        var calls = 0
        val prefs = prefs()
        val subscription = prefs.observe { calls++ }
        Runtime.getRuntime().gc()
        Device.onMain { prefs.state = GuardState.GUARDING }
        Device.eventually("observer terpanggil") { calls == 1 }
        subscription.close()
        Device.onMain { prefs.state = GuardState.OFF }
        Device.onMain { }
        assertEquals(1, calls)
    }
}
