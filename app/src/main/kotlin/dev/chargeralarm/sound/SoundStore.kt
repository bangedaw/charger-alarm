package dev.chargeralarm.sound

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class ImportResult { OK, TOO_LARGE, NOT_PLAYABLE, READ_FAILED }

/**
 * Menyimpan salinan suara pilihan pengguna, supaya alarm tetap punya suara walau file aslinya dihapus.
 * Suara lama hanya diganti setelah suara baru terbukti bisa diputar.
 */
class SoundStore(private val dir: File, private val isPlayable: (File) -> Boolean) {
    private val current = File(dir, "custom_sound")
    private val incoming = File(dir, "custom_sound.tmp")

    fun import(open: () -> InputStream?): ImportResult {
        try {
            val input = open() ?: return ImportResult.READ_FAILED
            return when {
                !copyWithinLimit(input) -> ImportResult.TOO_LARGE
                incoming.length() == 0L || !isPlayable(incoming) -> ImportResult.NOT_PLAYABLE
                else -> {
                    Files.move(incoming.toPath(), current.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    ImportResult.OK
                }
            }
        } catch (e: Exception) { // Penyedia file dari app lain bisa gagal dengan error apa pun.
            return ImportResult.READ_FAILED
        } finally {
            incoming.delete()
        }
    }

    /** Suara pilihan pengguna, atau `null` jika sirene bawaan yang harus dipakai. */
    fun customSound(): File? = current.takeIf { it.length() > 0 }

    fun useSiren() {
        current.delete()
    }

    private fun copyWithinLimit(input: InputStream): Boolean = input.use { source ->
        incoming.outputStream().use { target ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            var count = source.read(buffer)
            while (count >= 0 && total <= MAX_BYTES) {
                target.write(buffer, 0, count)
                total += count
                count = source.read(buffer)
            }
            total <= MAX_BYTES
        }
    }

    companion object {
        const val MAX_BYTES = 20L * 1024 * 1024

        fun create(context: Context): SoundStore = SoundStore(context.filesDir, ::canBePlayed)
    }
}
