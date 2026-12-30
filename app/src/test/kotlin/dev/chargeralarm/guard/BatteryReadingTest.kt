package dev.chargeralarm.guard

import android.os.BatteryManager.BATTERY_STATUS_CHARGING
import android.os.BatteryManager.BATTERY_STATUS_DISCHARGING
import android.os.BatteryManager.BATTERY_STATUS_FULL
import android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING
import android.os.BatteryManager.BATTERY_STATUS_UNKNOWN
import dev.chargeralarm.guard.BatteryReading.Companion.of
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReadingTest {
    private val ac = 1
    private val usb = 2
    private val wireless = 4
    private val none = 0

    @Test
    fun levelIsScaledToPercent() = assertEquals(64, of(128, 200, ac, BATTERY_STATUS_CHARGING).percent)

    @Test
    fun fullByLevel() = assertTrue(of(100, 100, ac, BATTERY_STATUS_CHARGING).full)

    @Test
    fun fullByStatus() = assertTrue(of(99, 100, ac, BATTERY_STATUS_FULL).full)

    @Test
    fun almostFullIsNotFull() = assertFalse(of(199, 200, ac, BATTERY_STATUS_CHARGING).full)

    @Test
    fun wirelessCountsAsPlugged() = assertTrue(of(50, 100, wireless, BATTERY_STATUS_CHARGING).plugged)

    @Test
    fun chargeLimiterIsStillPlugged() {
        val reading = of(80, 100, ac, BATTERY_STATUS_NOT_CHARGING)
        assertTrue(reading.plugged)
        assertFalse(reading.charging)
    }

    @Test
    fun weakChargerIsStillPlugged() {
        val reading = of(50, 100, usb, BATTERY_STATUS_DISCHARGING)
        assertTrue(reading.plugged)
        assertFalse(reading.charging)
    }

    @Test
    fun chargingIsReported() = assertTrue(of(50, 100, usb, BATTERY_STATUS_CHARGING).charging)

    @Test
    fun unplugged() = assertFalse(of(50, 100, none, BATTERY_STATUS_DISCHARGING).plugged)

    @Test
    fun invalidScaleDoesNotCrash() {
        val reading = of(-1, 0, none, BATTERY_STATUS_UNKNOWN)
        assertEquals(0, reading.percent)
        assertFalse(reading.full)
    }
}
