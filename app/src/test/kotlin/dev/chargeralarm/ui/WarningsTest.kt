package dev.chargeralarm.ui

import dev.chargeralarm.guard.GuardState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningsTest {
    private val ideal = PhoneStatus(
        guardInterrupted = false,
        hasScreenLock = true,
        alarmsMuted = false,
        notificationsAllowed = true,
        batteryUnrestricted = true,
    )

    @Test
    fun idealPhoneHasNoWarnings() = assertEquals(emptyList<Warning>(), warningsFor(ideal))

    @Test
    fun eachProblemHasItsOwnWarning() {
        assertEquals(listOf(Warning.NO_SCREEN_LOCK), warningsFor(ideal.copy(hasScreenLock = false)))
        assertEquals(listOf(Warning.ALARMS_MUTED), warningsFor(ideal.copy(alarmsMuted = true)))
        assertEquals(listOf(Warning.NOTIFICATIONS_OFF), warningsFor(ideal.copy(notificationsAllowed = false)))
        assertEquals(listOf(Warning.BATTERY_RESTRICTED), warningsFor(ideal.copy(batteryUnrestricted = false)))
    }

    @Test
    fun interruptedGuardIsReported() =
        assertEquals(listOf(Warning.GUARD_WAS_STOPPED), warningsFor(ideal.copy(guardInterrupted = true)))

    @Test
    fun guardIsInterruptedOnlyIfServiceIsGone() {
        assertTrue(isInterrupted(GuardState.GUARDING, serviceRunning = false))
        assertTrue(isInterrupted(GuardState.ALARMING, serviceRunning = false))
        assertFalse(isInterrupted(GuardState.GUARDING, serviceRunning = true))
        assertFalse(isInterrupted(GuardState.OFF, serviceRunning = false))
    }

    @Test
    fun allProblemsAreListedInOrder() =
        assertEquals(
            Warning.entries.toList(),
            warningsFor(
                PhoneStatus(
                    guardInterrupted = true,
                    hasScreenLock = false,
                    alarmsMuted = true,
                    notificationsAllowed = false,
                    batteryUnrestricted = false,
                ),
            ),
        )
}
