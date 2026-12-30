package dev.chargeralarm.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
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
    override fun onStartListening() {
        qsTile?.apply {
            state = if (GuardPrefs(this@GuardTileService).state == GuardState.OFF) Tile.STATE_INACTIVE
            else Tile.STATE_ACTIVE
            updateTile()
        }
    }

    override fun onClick() = unlockAndRun {
        if (GuardPrefs(this).state != GuardState.OFF && GuardService.isRunning) GuardService.stop(this)
        else openAppToStart()
    }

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

    companion object {
        /** Meminta sistem membaca ulang status, karena tombol tidak diperbarui dengan sendirinya. */
        fun refresh(context: Context) =
            requestListeningState(context, ComponentName(context, GuardTileService::class.java))
    }
}
