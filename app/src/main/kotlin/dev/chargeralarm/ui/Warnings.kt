package dev.chargeralarm.ui

import dev.chargeralarm.guard.GuardState

/** Urutannya adalah urutan tampil di layar, dari yang paling penting. */
enum class Warning { GUARD_WAS_STOPPED, NO_SCREEN_LOCK, ALARMS_MUTED, NOTIFICATIONS_OFF, BATTERY_RESTRICTED }

data class PhoneStatus(
    val guardInterrupted: Boolean,
    val hasScreenLock: Boolean,
    val alarmsMuted: Boolean,
    val notificationsAllowed: Boolean,
    val batteryUnrestricted: Boolean,
)

fun warningsFor(status: PhoneStatus): List<Warning> = buildList {
    if (status.guardInterrupted) add(Warning.GUARD_WAS_STOPPED)
    if (!status.hasScreenLock) add(Warning.NO_SCREEN_LOCK)
    if (status.alarmsMuted) add(Warning.ALARMS_MUTED)
    if (!status.notificationsAllowed) add(Warning.NOTIFICATIONS_OFF)
    if (!status.batteryUnrestricted) add(Warning.BATTERY_RESTRICTED)
}

/** Status tersimpan masih aktif, tetapi service sudah tidak ada. Artinya sistem mematikan penjagaan. */
fun isInterrupted(savedState: GuardState, serviceRunning: Boolean): Boolean =
    savedState != GuardState.OFF && !serviceRunning
