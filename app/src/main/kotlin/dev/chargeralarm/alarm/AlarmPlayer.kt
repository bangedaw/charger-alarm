package dev.chargeralarm.alarm

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.sound.SoundStore
import dev.chargeralarm.sound.createAlarmMediaPlayer

/**
 * Membunyikan alarm pada volume maksimal sampai dihentikan.
 *
 * Selama berbunyi, volume dan pemutar diperiksa setiap [CHECK_MS]. Pemeriksaan berkala dipilih
 * karena berlaku sama di semua merek, dan hanya berjalan saat alarm berbunyi.
 */
class AlarmPlayer(
    private val context: Context,
    private val store: SoundStore,
    private val prefs: GuardPrefs,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var ringing = false
    private var player: MediaPlayer? = null
    private var customSoundFailed = false

    fun start() {
        if (ringing) return
        ringing = true
        customSoundFailed = false
        // Nilai yang tersisa berarti app sempat mati saat alarm berbunyi. Volume sekarang sudah maksimal,
        // jadi menyimpannya akan menghapus volume pengguna yang sebenarnya.
        // Saat dibisukan, Android melaporkan 0. Mengembalikan angka itu membuat alarm lain nyaris tidak terdengar.
        if (prefs.savedAlarmVolume == null && !audio.isStreamMute(AudioManager.STREAM_ALARM)) {
            prefs.savedAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        }
        keepRinging()
    }

    fun stop() {
        if (!ringing) return
        ringing = false
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        restoreAlarmVolume(context, prefs)
    }

    private fun keepRinging() {
        if (!ringing) return
        setAlarmVolume(audio, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
        if (player == null) play()
        handler.postDelayed(::keepRinging, CHECK_MS)
    }

    private fun play() {
        try {
            player = createAlarmMediaPlayer(context, if (customSoundFailed) null else store.customSound()).apply {
                setOnErrorListener { _, _, _ ->
                    val wasCustom = !customSoundFailed
                    customSoundFailed = true
                    releasePlayer()
                    // Sirene yang gagal menunggu pemeriksaan berikutnya, supaya tidak berputar tanpa henti.
                    if (wasCustom) play()
                    true
                }
                start()
            }
        } catch (e: Exception) {
            releasePlayer() // Dicoba lagi pada pemeriksaan berikutnya.
        }
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private companion object {
        const val CHECK_MS = 500L
    }
}

/** Mengembalikan volume alarm pengguna. Tidak melakukan apa-apa jika tidak ada volume yang tersimpan. */
fun restoreAlarmVolume(context: Context, prefs: GuardPrefs) {
    val volume = prefs.savedAlarmVolume ?: return
    setAlarmVolume(context.getSystemService(AudioManager::class.java), volume)
    prefs.savedAlarmVolume = null
}

private fun setAlarmVolume(audio: AudioManager, volume: Int) {
    if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == volume) return
    try {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
    } catch (e: SecurityException) {
        // Sebagian mode Jangan Ganggu melarang perubahan volume. Alarm tetap berbunyi pada volume sekarang.
    }
}
