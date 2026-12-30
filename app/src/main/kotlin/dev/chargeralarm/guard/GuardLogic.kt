package dev.chargeralarm.guard

enum class GuardState { OFF, GUARDING, ALARMING }

enum class GuardEvent {
    START_PRESSED,
    STOP_PRESSED,
    UNPLUGGED_OWNER_PRESENT,
    UNPLUGGED_OWNER_ABSENT,

    /** Baterai, charger, atau pengaturan berubah. */
    STATUS_CHANGED,
    UNLOCKED,

    /** Sistem menghidupkan ulang service yang sempat mati. */
    RESTORED,
}

enum class GuardEffect {
    NONE,
    BEGIN_GUARDING,
    ASK_PLUG_IN,
    SAY_ALREADY_FULL,
    END_GUARDING,
    SAY_STOPPED,
    NOTIFY_FULL,
    START_ALARM,
    STOP_ALARM,
}

data class Conditions(val plugged: Boolean, val full: Boolean, val keepGuardingWhenFull: Boolean)

data class Decision(val state: GuardState, val effect: GuardEffect)

object GuardLogic {
    /**
     * Menentukan status berikutnya dan efek yang harus dijalankan.
     * Pasangan status dan kejadian yang tidak ada di tabel tidak mengubah apa pun.
     */
    fun decide(state: GuardState, event: GuardEvent, conditions: Conditions): Decision {
        // Hanya berlaku selama charger terpasang. Tanpa syarat itu, pencabutan di 100% bisa lolos tanpa alarm.
        val done = conditions.plugged && conditions.full && !conditions.keepGuardingWhenFull
        val unchanged = Decision(state, GuardEffect.NONE)

        return when (state) {
            GuardState.OFF -> when {
                event != GuardEvent.START_PRESSED -> unchanged
                !conditions.plugged -> Decision(GuardState.OFF, GuardEffect.ASK_PLUG_IN)
                done -> Decision(GuardState.OFF, GuardEffect.SAY_ALREADY_FULL)
                else -> Decision(GuardState.GUARDING, GuardEffect.BEGIN_GUARDING)
            }

            GuardState.GUARDING -> when (event) {
                GuardEvent.STOP_PRESSED -> Decision(GuardState.OFF, GuardEffect.END_GUARDING)
                GuardEvent.UNPLUGGED_OWNER_PRESENT -> Decision(GuardState.OFF, GuardEffect.SAY_STOPPED)
                GuardEvent.UNPLUGGED_OWNER_ABSENT -> Decision(GuardState.ALARMING, GuardEffect.START_ALARM)
                GuardEvent.STATUS_CHANGED ->
                    if (done) Decision(GuardState.OFF, GuardEffect.NOTIFY_FULL) else unchanged
                GuardEvent.RESTORED ->
                    if (done) Decision(GuardState.OFF, GuardEffect.NOTIFY_FULL)
                    else Decision(GuardState.GUARDING, GuardEffect.BEGIN_GUARDING)
                GuardEvent.START_PRESSED, GuardEvent.UNLOCKED -> unchanged
            }

            GuardState.ALARMING -> when (event) {
                GuardEvent.UNLOCKED, GuardEvent.STOP_PRESSED -> Decision(GuardState.OFF, GuardEffect.STOP_ALARM)
                GuardEvent.RESTORED -> Decision(GuardState.ALARMING, GuardEffect.START_ALARM)
                GuardEvent.START_PRESSED, GuardEvent.UNPLUGGED_OWNER_PRESENT,
                GuardEvent.UNPLUGGED_OWNER_ABSENT, GuardEvent.STATUS_CHANGED -> unchanged
            }
        }
    }
}
