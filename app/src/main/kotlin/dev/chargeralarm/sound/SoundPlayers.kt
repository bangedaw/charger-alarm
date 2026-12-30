package dev.chargeralarm.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import dev.chargeralarm.R
import java.io.File
import java.io.IOException

/** Memuat file untuk memastikan Android mengenali formatnya dan ada suara di dalamnya. */
internal fun canBePlayed(file: File): Boolean = try {
    val player = prepare { setDataSource(file.path) }
    val hasSound = player.duration != 0
    player.release()
    hasSound
} catch (e: IOException) {
    false
} catch (e: RuntimeException) {
    false
}

/**
 * Menyiapkan pemutar suara alarm yang berulang lewat speaker HP. Kalau [custom] tidak ada atau
 * tidak bisa dimuat, sirene bawaan yang dipakai.
 */
fun createAlarmMediaPlayer(context: Context, custom: File?): MediaPlayer {
    val speaker = context.getSystemService(AudioManager::class.java)
        .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

    fun load(setSource: MediaPlayer.() -> Unit) = prepare {
        setSource()
        isLooping = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && speaker != null) setPreferredDevice(speaker)
    }

    if (custom != null) {
        try {
            return load { setDataSource(custom.path) }
        } catch (e: IOException) {
            // Lanjut ke sirene bawaan.
        } catch (e: RuntimeException) {
            // Lanjut ke sirene bawaan.
        }
    }
    return load {
        context.resources.openRawResourceFd(R.raw.siren).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
    }
}

private fun prepare(configure: MediaPlayer.() -> Unit): MediaPlayer {
    val player = MediaPlayer()
    try {
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        player.configure()
        player.prepare()
        return player
    } catch (e: Exception) {
        player.release()
        throw e
    }
}
