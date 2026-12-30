package dev.chargeralarm.guard

/**
 * Menilai apakah HP sedang dibuka oleh pemiliknya.
 *
 * Sebagian HP menyalakan layar sendiri saat charger dicabut. Karena itu, layar yang baru menyala
 * tanpa kunci dibuka belum dianggap terbuka sampai [SETTLE_MS] berlalu.
 */
class OwnerPresence(private var screenOn: Boolean, private var keyguardLocked: Boolean) {
    /** Kondisi awal dianggap sudah stabil, karena penjagaan dimulai dari layar yang sedang dipakai. */
    private var settled = true
    private var screenOnAtMs = 0L
    private var lockSeen = keyguardLocked

    fun onScreenOn(keyguardLocked: Boolean, nowMs: Long) {
        if (!screenOn) {
            screenOn = true
            settled = false
            screenOnAtMs = nowMs
        }
        this.keyguardLocked = keyguardLocked
        if (keyguardLocked) lockSeen = true
    }

    fun onScreenOff() {
        screenOn = false
        settled = false
    }

    /** Menyamakan dengan kondisi HP yang sebenarnya, karena kabar dari sistem bisa terlambat atau hilang. */
    fun sync(screenOn: Boolean, keyguardLocked: Boolean, nowMs: Long) =
        if (screenOn) onScreenOn(keyguardLocked, nowMs) else onScreenOff()

    /**
     * Dipanggil saat sistem mengirim `USER_PRESENT`. Mengembalikan `true` hanya jika kunci benar-benar dibuka.
     *
     * HP tanpa kunci layar mengirim `USER_PRESENT` setiap kali layar menyala, jadi kejadian itu
     * hanya dihitung jika HP punya kunci aman, atau kunci geser sempat terlihat aktif.
     */
    fun onUserPresent(deviceSecure: Boolean): Boolean {
        keyguardLocked = false
        val unlocked = deviceSecure || lockSeen
        lockSeen = false
        if (unlocked) {
            screenOn = true // Kabar layar menyala bisa datang belakangan, dan tidak boleh mengulang masa tunggu.
            settled = true
        }
        return unlocked
    }

    fun isOpen(nowMs: Long): Boolean =
        screenOn && !keyguardLocked && (settled || nowMs - screenOnAtMs >= SETTLE_MS)

    companion object {
        const val SETTLE_MS = 2000L
    }
}
