package dev.chargeralarm.guard

import dev.chargeralarm.guard.GuardEffect.*
import dev.chargeralarm.guard.GuardEvent.*
import dev.chargeralarm.guard.GuardState.*
import org.junit.Assert.assertEquals
import org.junit.Test

class GuardLogicTest {
    private val both = listOf(true, false)

    /** Menguji semua kombinasi nilai yang diberikan, dan semuanya harus menghasilkan keputusan yang sama. */
    private fun check(
        state: GuardState,
        event: GuardEvent,
        plugged: List<Boolean>,
        full: List<Boolean>,
        keep: List<Boolean>,
        expected: Decision,
    ) {
        for (p in plugged) for (f in full) for (k in keep) {
            val conditions = Conditions(plugged = p, full = f, keepGuardingWhenFull = k)
            assertEquals("$state + $event, $conditions", expected, GuardLogic.decide(state, event, conditions))
        }
    }

    private val yes = listOf(true)
    private val no = listOf(false)

    // OFF

    @Test
    fun startWhilePluggedBeginsGuarding() =
        check(OFF, START_PRESSED, yes, no, both, Decision(GUARDING, BEGIN_GUARDING))

    @Test
    fun startWhenFullBeginsGuardingIfKeepGuarding() =
        check(OFF, START_PRESSED, yes, yes, yes, Decision(GUARDING, BEGIN_GUARDING))

    @Test
    fun startWhenFullIsRefusedIfNotKeepGuarding() =
        check(OFF, START_PRESSED, yes, yes, no, Decision(OFF, SAY_ALREADY_FULL))

    @Test
    fun startWithoutChargerAsksToPlugIn() =
        check(OFF, START_PRESSED, no, both, both, Decision(OFF, ASK_PLUG_IN))

    // GUARDING

    @Test
    fun stopEndsGuarding() =
        check(GUARDING, STOP_PRESSED, both, both, both, Decision(OFF, END_GUARDING))

    @Test
    fun unplugByOwnerEndsGuardingWithoutAlarm() =
        check(GUARDING, UNPLUGGED_OWNER_PRESENT, no, both, both, Decision(OFF, SAY_STOPPED))

    @Test
    fun unplugWithoutOwnerStartsAlarm() =
        check(GUARDING, UNPLUGGED_OWNER_ABSENT, no, both, both, Decision(ALARMING, START_ALARM))

    @Test
    fun reachingFullEndsGuardingIfNotKeepGuarding() =
        check(GUARDING, STATUS_CHANGED, yes, yes, no, Decision(OFF, NOTIFY_FULL))

    @Test
    fun reachingFullKeepsGuardingIfKeepGuarding() =
        check(GUARDING, STATUS_CHANGED, yes, yes, yes, Decision(GUARDING, NONE))

    @Test
    fun levelChangeKeepsGuarding() =
        check(GUARDING, STATUS_CHANGED, yes, no, both, Decision(GUARDING, NONE))

    @Test
    fun statusChangeWhileUnpluggedWaitsForUnplugWindow() =
        check(GUARDING, STATUS_CHANGED, no, both, both, Decision(GUARDING, NONE))

    @Test
    fun unlockKeepsGuarding() =
        check(GUARDING, UNLOCKED, both, both, both, Decision(GUARDING, NONE))

    @Test
    fun restoreResumesGuarding() {
        check(GUARDING, RESTORED, yes, no, both, Decision(GUARDING, BEGIN_GUARDING))
        check(GUARDING, RESTORED, yes, yes, yes, Decision(GUARDING, BEGIN_GUARDING))
        check(GUARDING, RESTORED, no, both, both, Decision(GUARDING, BEGIN_GUARDING))
    }

    @Test
    fun restoreWhenFullEndsGuardingIfNotKeepGuarding() =
        check(GUARDING, RESTORED, yes, yes, no, Decision(OFF, NOTIFY_FULL))

    // ALARMING

    @Test
    fun unlockStopsAlarm() =
        check(ALARMING, UNLOCKED, both, both, both, Decision(OFF, STOP_ALARM))

    @Test
    fun stopButtonStopsAlarm() =
        check(ALARMING, STOP_PRESSED, both, both, both, Decision(OFF, STOP_ALARM))

    @Test
    fun pluggingBackKeepsAlarming() =
        check(ALARMING, STATUS_CHANGED, both, both, both, Decision(ALARMING, NONE))

    @Test
    fun restoreResumesAlarm() =
        check(ALARMING, RESTORED, both, both, both, Decision(ALARMING, START_ALARM))

    // Selain di atas

    @Test
    fun unlistedPairsChangeNothing() {
        val listed = mapOf(
            OFF to setOf(START_PRESSED),
            GUARDING to setOf(
                STOP_PRESSED, UNPLUGGED_OWNER_PRESENT, UNPLUGGED_OWNER_ABSENT, STATUS_CHANGED, UNLOCKED, RESTORED,
            ),
            ALARMING to setOf(UNLOCKED, STOP_PRESSED, STATUS_CHANGED, RESTORED),
        )
        for (state in GuardState.entries) for (event in GuardEvent.entries - listed.getValue(state)) {
            check(state, event, both, both, both, Decision(state, NONE))
        }
    }
}
