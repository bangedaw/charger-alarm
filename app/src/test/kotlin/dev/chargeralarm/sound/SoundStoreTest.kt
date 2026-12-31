package dev.chargeralarm.sound

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class SoundStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var playable = true
    private lateinit var dir: File
    private lateinit var store: SoundStore

    @Before
    fun setUp() {
        dir = folder.newFolder()
        store = SoundStore(dir) { playable }
    }

    private fun bytes(text: String): () -> InputStream? = { ByteArrayInputStream(text.toByteArray()) }

    private fun assertCurrentSound(expected: String) =
        assertArrayEquals(expected.toByteArray(), store.customSound()!!.readBytes())

    @Test
    fun usesSirenByDefault() = assertNull(store.customSound())

    @Test
    fun importStoresPlayableFile() {
        assertEquals(ImportResult.OK, store.import(bytes("suara")))
        assertCurrentSound("suara")
    }

    @Test
    fun importReplacesPreviousSound() {
        store.import(bytes("lama"))
        assertEquals(ImportResult.OK, store.import(bytes("baru")))
        assertCurrentSound("baru")
    }

    @Test
    fun largestAllowedFileIsAccepted() =
        assertEquals(ImportResult.OK, store.import { ZeroStream(SoundStore.MAX_BYTES) })

    @Test
    fun oversizedFileIsRejected() {
        store.import(bytes("lama"))
        assertEquals(ImportResult.TOO_LARGE, store.import { ZeroStream(SoundStore.MAX_BYTES + 1) })
        assertCurrentSound("lama")
    }

    @Test
    fun unplayableFileKeepsPreviousSound() {
        store.import(bytes("lama"))
        playable = false
        assertEquals(ImportResult.NOT_PLAYABLE, store.import(bytes("rusak")))
        assertCurrentSound("lama")
    }

    @Test
    fun emptyFileIsNotPlayable() {
        assertEquals(ImportResult.NOT_PLAYABLE, store.import(bytes("")))
        assertNull(store.customSound())
    }

    @Test
    fun providerErrorKeepsPreviousSound() {
        store.import(bytes("lama"))
        assertEquals(ImportResult.READ_FAILED, store.import { throw IOException() })
        assertEquals(ImportResult.READ_FAILED, store.import { throw SecurityException() })
        assertEquals(ImportResult.READ_FAILED, store.import { throw IllegalStateException() })
        assertEquals(ImportResult.READ_FAILED, store.import { null })
        assertEquals(ImportResult.READ_FAILED, store.import { BrokenStream() })
        assertCurrentSound("lama")
    }

    @Test
    fun useSirenRemovesCustomSound() {
        store.import(bytes("suara"))
        store.useSiren()
        assertNull(store.customSound())
    }

    @Test
    fun storedFileThatBecameEmptyIsIgnored() {
        store.import(bytes("suara"))
        store.customSound()!!.writeBytes(ByteArray(0))
        assertNull(store.customSound())
    }

    @Test
    fun noTempFileLeftBehind() {
        store.import(bytes("suara"))
        store.import { ZeroStream(SoundStore.MAX_BYTES + 1) }
        store.import { BrokenStream() }
        playable = false
        store.import(bytes("rusak"))
        assertEquals(listOf(store.customSound()!!.name), dir.list()!!.toList())
    }

    /** Menghasilkan byte nol sebanyak [remaining] tanpa memakai memori sebesar itu. */
    private class ZeroStream(private var remaining: Long) : InputStream() {
        override fun read(): Int = if (remaining-- > 0) 0 else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val count = minOf(len.toLong(), remaining).toInt()
            remaining -= count
            return count
        }
    }

    /** Terputus setelah beberapa byte, seperti file cloud yang gagal diunduh. */
    private class BrokenStream : InputStream() {
        private var count = 0
        override fun read(): Int = if (count++ < 10) 1 else throw IOException("terputus")
    }
}
