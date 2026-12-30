package dev.chargeralarm.sound

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import java.io.IOException

/** "Coba suara": memutar suara terpilih pada volume alarm saat ini, lalu berhenti sendiri. */
class SoundPreview(private val context: Context, private val store: SoundStore) {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var onStopped: () -> Unit = {}

    fun toggle(onStopped: () -> Unit) {
        if (player != null) {
            stop()
            return
        }
        this.onStopped = onStopped
        try {
            player = createAlarmMediaPlayer(context, store.customSound()).apply {
                setOnErrorListener { _, _, _ -> stop(); true }
                start()
            }
            handler.postDelayed(::stop, DURATION_MS)
        } catch (e: IOException) {
            onStopped()
        }
    }

    fun stop() {
        val playing = player ?: return
        player = null
        handler.removeCallbacksAndMessages(null)
        playing.release()
        onStopped()
    }

    private companion object {
        const val DURATION_MS = 5_000L
    }
}
