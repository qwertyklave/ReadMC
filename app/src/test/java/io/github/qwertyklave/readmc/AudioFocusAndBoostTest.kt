package io.github.qwertyklave.readmc

import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.session.MediaSession
import io.github.qwertyklave.readmc.player.PlaybackSecurityPolicy
import io.github.qwertyklave.readmc.player.ReadMcAudioFocusStateMachine
import io.github.qwertyklave.readmc.player.SafeVolumeBoostAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusAndBoostTest {

    @Test
    fun notificationDucking_lowersVolumeWithoutPausingAndRestoresOnGain() {
        val harness = FakeFocusCallbacks(playing = true)
        val sm = ReadMcAudioFocusStateMachine(harness)

        assertTrue(sm.onPlayRequested())
        assertEquals(1.0f, harness.volume, 0.001f)
        assertEquals(0, harness.pauseCount)

        // Notification arrives -> AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertTrue(sm.isDucked)
        assertEquals("Must NOT pause during notification!", 0, harness.pauseCount)
        assertTrue(harness.isCurrentlyPlaying())
        assertEquals(ReadMcAudioFocusStateMachine.DUCK_VOLUME, harness.volume, 0.001f)

        // Notification finishes -> AUDIOFOCUS_GAIN
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(sm.isDucked)
        assertEquals(1.0f, harness.volume, 0.001f)
        assertEquals(0, harness.pauseCount)
        assertEquals(0, harness.resumeCount) // Never paused, so no restart needed
    }

    @Test
    fun transientFocusLoss_pausesOnPhoneCallOrCarAlertAndResumesWhenEnded() {
        val harness = FakeFocusCallbacks(playing = true)
        val sm = ReadMcAudioFocusStateMachine(harness)
        assertTrue(sm.onPlayRequested())

        // Phone call or car reverse audio focus takes exclusive transient focus
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(harness.isCurrentlyPlaying())
        assertEquals(1, harness.pauseCount)
        assertTrue(sm.pausedByTransientLoss)

        // Call / transient prompt ends -> AUDIOFOCUS_GAIN
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(harness.isCurrentlyPlaying())
        assertEquals(1, harness.resumeCount)
        assertFalse(sm.pausedByTransientLoss)
    }

    @Test
    fun silentRingtoneCallMode_pausesImmediatelyAndResumesWhenModeNormal() {
        val harness = FakeFocusCallbacks(playing = true)
        val sm = ReadMcAudioFocusStateMachine(harness)
        assertTrue(sm.onPlayRequested())

        // Incoming phone call while phone is on Vibrate/Silent (mode -> MODE_RINGTONE without focus change)
        sm.onAudioModeChanged(AudioManager.MODE_RINGTONE)
        assertFalse(harness.isCurrentlyPlaying())
        assertEquals(1, harness.pauseCount)
        assertTrue(sm.pausedByCallMode)

        // Call ends -> MODE_NORMAL
        sm.onAudioModeChanged(AudioManager.MODE_NORMAL)
        assertTrue(harness.isCurrentlyPlaying())
        assertEquals(1, harness.resumeCount)
        assertFalse(sm.pausedByCallMode)
    }

    @Test
    fun permanentFocusLoss_pausesAndDoesNotAutoResumeWhenOtherMediaAppPlays() {
        val harness = FakeFocusCallbacks(playing = true)
        val sm = ReadMcAudioFocusStateMachine(harness)
        assertTrue(sm.onPlayRequested())

        // User opens YouTube / Spotify -> AUDIOFOCUS_LOSS
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(harness.isCurrentlyPlaying())
        assertEquals(1, harness.pauseCount)
        assertEquals(1, harness.abandonCount)
        assertFalse(sm.pausedByTransientLoss)

        // Even if a stray AUDIOFOCUS_GAIN were delivered, it must NOT auto-resume
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(harness.isCurrentlyPlaying())
        assertEquals(0, harness.resumeCount)
    }

    @Test
    fun manualUserPause_clearsTransientStateSoEndingCallNeverUnpausesAgainstUserWill() {
        val harness = FakeFocusCallbacks(playing = true)
        val sm = ReadMcAudioFocusStateMachine(harness)
        assertTrue(sm.onPlayRequested())

        sm.onExplicitPauseOrStop()
        harness.playing = false

        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        sm.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(0, harness.resumeCount)
        assertFalse(harness.isCurrentlyPlaying())
    }

    @Test
    fun playbackSecurityPolicy_allowsMainlineBluetoothAndCarAvrcpLegacyController() {
        val own = "io.github.qwertyklave.readmc"
        assertTrue(
            PlaybackSecurityPolicy.isAllowedController(
                own,
                MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME,
                false
            )
        )
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, "com.google.android.bluetooth", false))
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, "com.samsung.android.bluetooth", false))
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, "com.android.server.telecom", false))
        assertFalse(PlaybackSecurityPolicy.isAllowedController(own, "com.malicious.spyapp", false))
    }

    @Test
    fun safeVolumeBoostProcessor_boostsQuietSpeechMonotonicallyAndSoftLimitsPeaksWithoutClipping() {
        val processor = SafeVolumeBoostAudioProcessor()
        val format = AudioFormat(44100, 1, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush()

        // 0% passthrough must be bit-identical
        processor.setBoostPercent(0)
        val quietSample: Short = 6000
        val passthroughOut = processSinglePcm16(processor, quietSample)
        assertEquals(quietSample.toInt(), passthroughOut.toInt())

        // Monotonic increase across +10%, +20%, +30%, +40%, +50%
        var prevOut = quietSample.toInt()
        for (step in listOf(10, 20, 30, 40, 50)) {
            processor.setBoostPercent(step)
            val boostedOut = processSinglePcm16(processor, quietSample).toInt()
            assertTrue("Step +$step% must increase quiet speech ($boostedOut > $prevOut)", boostedOut > prevOut)
            prevOut = boostedOut
        }

        // Extreme peak input (32500 / 32767) at +50% boost must soft-limit below 32767 (zero wrap/clipping!)
        processor.setBoostPercent(50)
        val loudPositive = processSinglePcm16(processor, 32500.toShort()).toInt()
        val loudNegative = processSinglePcm16(processor, (-32500).toShort()).toInt()
        assertTrue("Peak positive must stay safely below full-scale ceiling: $loudPositive", loudPositive in 28000..32000)
        assertTrue("Peak negative must stay safely above -full-scale ceiling: $loudNegative", loudNegative in -32000..-28000)
    }

    private fun processSinglePcm16(processor: SafeVolumeBoostAudioProcessor, sample: Short): Short {
        val inBuf = ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN)
        inBuf.putShort(sample)
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        return outBuf.short
    }

    private class FakeFocusCallbacks(var playing: Boolean) : ReadMcAudioFocusStateMachine.Callbacks {
        var volume: Float = 1.0f
        var pauseCount: Int = 0
        var resumeCount: Int = 0
        var abandonCount: Int = 0
        var focusGrantResult: Int = AudioManager.AUDIOFOCUS_REQUEST_GRANTED

        override fun isCurrentlyPlaying(): Boolean = playing
        override fun getPlayerVolume(): Float = volume
        override fun setPlayerVolume(volume: Float) {
            this.volume = volume
        }

        override fun pauseForInterruption() {
            playing = false
            pauseCount++
        }

        override fun resumeAfterInterruption() {
            playing = true
            resumeCount++
        }

        override fun abandonSystemFocus() {
            abandonCount++
        }

        override fun requestSystemFocus(): Int = focusGrantResult
    }
}
