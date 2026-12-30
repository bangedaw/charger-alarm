package dev.chargeralarm.guard

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/**
 * Pengaturan pengguna dan status terakhir penjagaan.
 *
 * [state] dan [savedAlarmVolume] ditulis dengan `commit()`, karena keduanya harus sudah tersimpan
 * kalau sistem mematikan app tepat setelahnya.
 */
@SuppressLint("ApplySharedPref")
class GuardPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("guard", Context.MODE_PRIVATE)

    var state: GuardState
        get() = GuardState.entries.firstOrNull { it.name == prefs.getString(STATE, null) } ?: GuardState.OFF
        set(value) {
            prefs.edit().putString(STATE, value.name).commit()
        }

    var keepGuardingWhenFull: Boolean
        get() = prefs.getBoolean(KEEP_GUARDING, true)
        set(value) = prefs.edit().putBoolean(KEEP_GUARDING, value).apply()

    /** Nama file suara pilihan untuk ditampilkan, atau `null` jika memakai sirene bawaan. */
    var soundName: String?
        get() = prefs.getString(SOUND_NAME, null)
        set(value) = prefs.edit().putString(SOUND_NAME, value).apply()

    /** Volume alarm sebelum dinaikkan ke maksimal, atau `null` jika tidak ada yang perlu dikembalikan. */
    var savedAlarmVolume: Int?
        get() = if (prefs.contains(SAVED_VOLUME)) prefs.getInt(SAVED_VOLUME, 0) else null
        set(value) {
            prefs.edit().apply { if (value == null) remove(SAVED_VOLUME) else putInt(SAVED_VOLUME, value) }.commit()
        }

    /** Penjagaan pernah dimatikan sistem, dan pengguna belum mulai menjaga lagi sejak itu. */
    var guardInterrupted: Boolean
        get() = prefs.getBoolean(INTERRUPTED, false)
        set(value) = prefs.edit().putBoolean(INTERRUPTED, value).apply()

    /** Memanggil [onChange] di main thread setiap kali ada nilai yang berubah, sampai hasilnya ditutup. */
    fun observe(onChange: () -> Unit): AutoCloseable = Subscription(prefs, onChange).also { it.open() }

    /** `SharedPreferences` hanya memegang listener secara lemah, jadi objek ini yang menahannya tetap hidup. */
    private class Subscription(private val prefs: SharedPreferences, onChange: () -> Unit) : AutoCloseable {
        private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        fun open() = prefs.registerOnSharedPreferenceChangeListener(listener)
        override fun close() = prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private companion object {
        const val STATE = "state"
        const val KEEP_GUARDING = "keep_guarding_when_full"
        const val SOUND_NAME = "sound_name"
        const val INTERRUPTED = "guard_interrupted"
        const val SAVED_VOLUME = "saved_alarm_volume"
    }
}
