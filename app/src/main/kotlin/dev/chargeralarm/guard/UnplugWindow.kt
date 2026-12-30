package dev.chargeralarm.guard

/**
 * Jeda singkat setelah daya terputus, supaya kabel yang goyang sesaat tidak dianggap pencabutan.
 * Pemilik dianggap hadir jika HP terbuka pada titik mana pun selama jeda.
 */
class UnplugWindow {
    var isRunning = false
        private set
    private var ownerPresent = false

    fun start(ownerPresent: Boolean) {
        this.ownerPresent = ownerPresent || (isRunning && this.ownerPresent)
        isRunning = true
    }

    fun onOwnerSeen() {
        if (isRunning) ownerPresent = true
    }

    fun cancel() {
        isRunning = false
    }

    /** Mengakhiri jeda. Mengembalikan apakah pemilik hadir, atau `null` jika jeda tidak sedang berjalan. */
    fun finish(): Boolean? {
        if (!isRunning) return null
        isRunning = false
        return ownerPresent
    }

    companion object {
        const val DELAY_MS = 1000L
    }
}
