package dev.chargeralarm.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState
import dev.chargeralarm.ui.MainActivity

/** Tombol "Jaga charger" di Quick Settings. Dari layar kunci, kunci harus dibuka dulu. */
class GuardTileService : TileService() {
    private var prefsObserver: AutoCloseable? = null

    /** Dipanggil setiap kali panel dibuka. Status dibaca ulang supaya tombol tidak menampilkan penjagaan yang sudah mati. */
    override fun onStartListening() {
        prefsObserver?.close()
        prefsObserver = GuardPrefs(this).observe(::render)
        render()
    }

    override fun onStopListening() {
        prefsObserver?.close()
        prefsObserver = null
    }

    /**
     * Maksud pengguna ditentukan saat tombol ditekan. Membuka kunci bisa lebih dulu menghentikan alarm,
     * dan memeriksa status setelahnya akan membuat tombol ini memulai penjagaan baru.
     */
    override fun onClick() {
        val stopping = isGuarding()
        unlockAndRun { if (stopping) GuardService.stop(this) else openAppToStart() }
    }

    private fun render() {
        val tile = qsTile ?: return
        tile.state = if (isGuarding()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    private fun isGuarding() = GuardPrefs(this).state != GuardState.OFF && GuardService.isRunning

    /** Penjagaan dimulai dari layar app, karena Android tidak menjamin tombol ini boleh memulainya langsung. */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAppToStart() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_START_GUARD)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
