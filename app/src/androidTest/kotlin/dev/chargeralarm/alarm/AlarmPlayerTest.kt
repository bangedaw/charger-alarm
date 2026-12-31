package dev.chargeralarm.alarm

import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chargeralarm.Device
import dev.chargeralarm.Device.eventually
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.sound.ImportResult
import dev.chargeralarm.sound.SoundPreview
import dev.chargeralarm.sound.SoundStore
import dev.chargeralarm.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AlarmPlayerTest {
    private val prefs = GuardPrefs(Device.context)
    private val store = SoundStore.create(Device.context)
    private val player = AlarmPlayer(Device.context, store, prefs)

    @Before
    fun setUp() {
        store.useSiren()
        prefs.savedAlarmVolume = null
        Device.alarmVolume = 2
    }

    @After
    fun tearDown() {
        Device.onMain { player.stop() }
        store.useSiren()
    }

    private fun start() {
        Device.onMain { player.start() }
        eventually("alarm berbunyi") { Device.isRinging() }
    }

    private fun stop() {
        Device.onMain { player.stop() }
        eventually("alarm berhenti") { !Device.isRinging() }
    }

    @Test
    fun startsAtMaxVolumeAndRestores() {
        start()
        eventually("volume maksimal") { Device.alarmVolume == Device.maxAlarmVolume }
        stop()
        eventually("volume semula") { Device.alarmVolume == 2 }
        assertNull(prefs.savedAlarmVolume)
    }

    @Test
    fun volumeIsForcedBackToMax() {
        start()
        Device.alarmVolume = 1
        eventually("volume kembali maksimal", timeoutMs = 1_000) { Device.alarmVolume == Device.maxAlarmVolume }
    }

    @Test
    fun corruptCustomSoundFallsBackToSiren() {
        File(Device.context.filesDir, "custom_sound").writeBytes(ByteArray(4096) { (it * 31).toByte() })
        start()
        Device.always("sirene berbunyi", 1_000) { Device.isRinging() }
    }

    @Test
    fun leftoverSavedVolumeIsNotOverwritten() {
        prefs.savedAlarmVolume = 2
        Device.alarmVolume = Device.maxAlarmVolume
        start()
        stop()
        eventually("volume semula") { Device.alarmVolume == 2 }
    }

    @Test
    fun mutedVolumeIsNotRestored() {
        assumeTrue(Build.VERSION.SDK_INT >= 28)
        Device.withAlarmsMuted {
            Device.onMain { player.start() }
            assertNull(prefs.savedAlarmVolume)
            Device.onMain { player.stop() }
        }
        eventually("volume tidak mengecil") { Device.alarmVolume == Device.maxAlarmVolume }
    }

    @Test
    fun startTwicePlaysOnce() {
        start()
        Device.onMain { player.start() }
        assertEquals(1, Device.alarmPlaybacks())
    }

    @Test
    fun keepsRingingAfterSoundEnds() {
        start()
        Thread.sleep(2_500) // sirene berdurasi 2 detik
        Device.always("alarm terus berbunyi", 1_000) { Device.isRinging() }
    }

    @Test
    fun realImportAcceptsAudioAndRejectsOtherFiles() {
        val siren = { Device.context.resources.openRawResource(R.raw.siren) }
        assertEquals(ImportResult.OK, store.import(siren))
        assertEquals(ImportResult.NOT_PLAYABLE, store.import { "bukan audio".repeat(100).byteInputStream() })
        start()
    }

    @Test
    fun previewStopsByItselfAndKeepsVolume() {
        val preview = SoundPreview(Device.context, store)
        var stopped = 0
        Device.onMain { preview.toggle { stopped++ } }
        eventually("contoh berbunyi") { Device.isRinging() }
        assertEquals(2, Device.alarmVolume)
        eventually("contoh berhenti sendiri", timeoutMs = 6_000) { stopped == 1 && !Device.isRinging() }
    }

    @Test
    fun previewStopsWhenToggledAgain() {
        val preview = SoundPreview(Device.context, store)
        var stopped = 0
        Device.onMain { preview.toggle { stopped++ } }
        eventually("contoh berbunyi") { Device.isRinging() }
        Device.onMain { preview.toggle { stopped++ } }
        eventually("contoh berhenti", timeoutMs = 1_000) { stopped == 1 && !Device.isRinging() }
    }

    @Test
    fun previewThatCannotStartIsReportedAsStopped() {
        val broken = object : ContextWrapper(Device.context) {
            override fun getResources(): Resources = throw IllegalStateException()
        }
        var stopped = 0
        Device.onMain { SoundPreview(broken, store).toggle { stopped++ } }
        assertEquals(1, stopped)
        assertEquals(0, Device.alarmPlaybacks())
    }
}
