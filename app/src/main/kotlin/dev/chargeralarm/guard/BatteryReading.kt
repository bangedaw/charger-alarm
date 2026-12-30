package dev.chargeralarm.guard

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * [plugged] berarti charger terpasang, walau baterai tidak bertambah. Keduanya dibedakan karena
 * charger lemah atau fitur pembatas 80% membuat [charging] bernilai `false` tanpa charger dicabut.
 */
data class BatteryReading(val percent: Int, val plugged: Boolean, val full: Boolean, val charging: Boolean) {
    companion object {
        fun of(level: Int, scale: Int, pluggedExtra: Int, status: Int): BatteryReading = BatteryReading(
            percent = if (scale > 0) (level * 100 / scale).coerceIn(0, 100) else 0,
            plugged = pluggedExtra != 0,
            full = (scale > 0 && level >= scale) || status == BatteryManager.BATTERY_STATUS_FULL,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING,
        )

        /** Membaca isi `ACTION_BATTERY_CHANGED`. */
        fun from(intent: Intent): BatteryReading = of(
            level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 0),
            pluggedExtra = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN),
        )

        /** Membaca kondisi terakhir yang disimpan sistem, tanpa menunggu perubahan berikutnya. */
        fun current(context: Context): BatteryReading {
            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            return from(sticky ?: Intent())
        }
    }
}
