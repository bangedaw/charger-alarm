package dev.chargeralarm.guard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerPresenceTest {
    @Test
    fun openWhenServiceStartsOnUnlockedScreen() =
        assertTrue(OwnerPresence(screenOn = true, keyguardLocked = false).isOpen(0))

    @Test
    fun lockedScreenIsNotOpen() =
        assertFalse(OwnerPresence(screenOn = true, keyguardLocked = true).isOpen(0))

    @Test
    fun screenOffIsNotOpenEvenIfNotLocked() {
        val presence = OwnerPresence(screenOn = true, keyguardLocked = false)
        presence.onScreenOff()
        assertFalse(presence.isOpen(10_000))
    }

    @Test
    fun screenWokenByUnplugIsNotOpenYet() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = false)
        presence.onScreenOn(keyguardLocked = false, nowMs = 1_000)
        assertFalse(presence.isOpen(2_999))
        assertTrue(presence.isOpen(3_000))
    }

    @Test
    fun wakingToLockScreenNeverBecomesOpenByItself() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = false)
        presence.onScreenOn(keyguardLocked = true, nowMs = 1_000)
        assertFalse(presence.isOpen(60_000))
    }

    @Test
    fun realUnlockIsOpenImmediately() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = true)
        presence.onScreenOn(keyguardLocked = true, nowMs = 1_000)
        assertTrue(presence.onUserPresent(deviceSecure = true))
        assertTrue(presence.isOpen(1_001))
    }

    @Test
    fun fingerprintUnlockCountsEvenIfLockWasNeverSeen() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = false)
        presence.onScreenOn(keyguardLocked = false, nowMs = 1_000)
        assertTrue(presence.onUserPresent(deviceSecure = true))
        assertTrue(presence.isOpen(1_001))
    }

    @Test
    fun swipeLockCountsAsUnlock() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = true)
        presence.onScreenOn(keyguardLocked = true, nowMs = 1_000)
        assertTrue(presence.onUserPresent(deviceSecure = false))
        assertTrue(presence.isOpen(1_001))
    }

    @Test
    fun userPresentWithoutAnyLockIsIgnored() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = false)
        presence.onScreenOn(keyguardLocked = false, nowMs = 1_000)
        assertFalse(presence.onUserPresent(deviceSecure = false))
        assertFalse(presence.isOpen(1_001))
    }

    @Test
    fun oldUnlockDoesNotCountAfterScreenTurnsOff() {
        val presence = OwnerPresence(screenOn = true, keyguardLocked = true)
        presence.onUserPresent(deviceSecure = false)
        presence.onScreenOff()
        presence.onScreenOn(keyguardLocked = false, nowMs = 5_000)
        assertFalse(presence.onUserPresent(deviceSecure = false))
        assertFalse(presence.isOpen(5_001))
    }

    /** Android bisa menggabungkan layar mati dan menyala yang berdekatan, sehingga kabarnya tidak pernah datang. */
    @Test
    fun syncCatchesScreenOffThatWasNeverAnnounced() {
        val presence = OwnerPresence(screenOn = true, keyguardLocked = false)
        presence.sync(screenOn = false, keyguardLocked = false, nowMs = 1_000)
        assertFalse(presence.isOpen(1_000))
        presence.sync(screenOn = true, keyguardLocked = false, nowMs = 1_200)
        assertFalse(presence.isOpen(2_000))
        assertTrue(presence.isOpen(3_200))
    }

    @Test
    fun syncCatchesLockThatWasNeverAnnounced() {
        val presence = OwnerPresence(screenOn = true, keyguardLocked = false)
        presence.sync(screenOn = true, keyguardLocked = true, nowMs = 1_000)
        assertFalse(presence.isOpen(10_000))
    }

    @Test
    fun syncKeepsUnlockedPhoneOpen() {
        val presence = OwnerPresence(screenOn = true, keyguardLocked = false)
        presence.sync(screenOn = true, keyguardLocked = false, nowMs = 1_000)
        assertTrue(presence.isOpen(1_000))
    }

    /** Android tidak menjamin urutan kabar "kunci dibuka" dan "layar menyala". */
    @Test
    fun realUnlockCountsEvenWhenScreenOnArrivesLater() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = true)
        presence.onUserPresent(deviceSecure = true)
        presence.onScreenOn(keyguardLocked = false, nowMs = 1_000)
        assertTrue(presence.isOpen(1_001))
    }

    @Test
    fun repeatedScreenOnDoesNotRestartSettling() {
        val presence = OwnerPresence(screenOn = false, keyguardLocked = false)
        presence.onScreenOn(keyguardLocked = false, nowMs = 1_000)
        presence.onScreenOn(keyguardLocked = false, nowMs = 2_500)
        assertTrue(presence.isOpen(3_000))
    }
}
