package dev.chargeralarm.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnplugWindowTest {
    private val window = UnplugWindow()

    @Test
    fun ownerAbsent() {
        window.start(ownerPresent = false)
        assertEquals(false, window.finish())
    }

    @Test
    fun ownerPresentAtUnplug() {
        window.start(ownerPresent = true)
        assertEquals(true, window.finish())
    }

    @Test
    fun ownerSeenDuringWindow() {
        window.start(ownerPresent = false)
        window.onOwnerSeen()
        assertEquals(true, window.finish())
    }

    @Test
    fun cancelledWindowHasNoResult() {
        window.start(ownerPresent = false)
        window.cancel()
        assertNull(window.finish())
    }

    @Test
    fun windowThatNeverStartedHasNoResult() = assertNull(window.finish())

    @Test
    fun secondStartKeepsOwnerPresence() {
        window.start(ownerPresent = true)
        window.start(ownerPresent = false)
        assertEquals(true, window.finish())
    }

    @Test
    fun ownerSeenBeforeStartDoesNotCount() {
        window.onOwnerSeen()
        window.start(ownerPresent = false)
        assertEquals(false, window.finish())
    }

    @Test
    fun ownerPresenceDoesNotLeakIntoNextWindow() {
        window.start(ownerPresent = true)
        window.finish()
        window.start(ownerPresent = false)
        assertEquals(false, window.finish())
    }

    @Test
    fun runningOnlyBetweenStartAndEnd() {
        assertFalse(window.isRunning)
        window.start(ownerPresent = false)
        assertTrue(window.isRunning)
        window.finish()
        assertFalse(window.isRunning)
        window.start(ownerPresent = false)
        window.cancel()
        assertFalse(window.isRunning)
    }
}
