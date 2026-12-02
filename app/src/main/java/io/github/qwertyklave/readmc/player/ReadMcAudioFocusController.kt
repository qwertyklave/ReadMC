package io.github.qwertyklave.readmc.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure state machine + Android platform bridge for audiobook audio focus and call interruptions:
 * 1. Notifications (`AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`): NEVER pauses or cuts out; smoothly
 *    fades volume down to [DUCK_VOLUME] and smoothly fades back up to 1.0f when the chime ends.
 * 2. Phone calls / VoIP / Car transient exclusive focus (`AUDIOFOCUS_LOSS_TRANSIENT` or
 *    `AudioManager` call modes `MODE_RINGTONE` / `MODE_IN_CALL` / `MODE_IN_COMMUNICATION`):
 *    Immediately pauses playback without abandoning focus, then resumes with smart rewind + smooth fade-in.
 * 3. Other media apps (`AUDIOFOCUS_LOSS`): Immediately pauses permanently and abandons focus.
 */
class ReadMcAudioFocusStateMachine(
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun isCurrentlyPlaying(): Boolean
        fun getPlayerVolume(): Float
        fun setPlayerVolume(volume: Float)
        fun pauseForInterruption()
        fun resumeAfterInterruption()
        fun abandonSystemFocus()
        fun requestSystemFocus(): Int
    }

    var hasFocus: Boolean = false
        private set
    var isDucked: Boolean = false
        private set
    var pausedByTransientLoss: Boolean = false
        private set
    var pausedByCallMode: Boolean = false
        private set
    var currentAudioMode: Int = AudioManager.MODE_NORMAL
        private set

    fun onPlayRequested(initialAudioMode: Int = currentAudioMode): Boolean {
        currentAudioMode = initialAudioMode
        if (isCallMode(initialAudioMode)) {
            pausedByCallMode = true
            return false
        }
        return when (callbacks.requestSystemFocus()) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                hasFocus = true
                isDucked = false
                pausedByTransientLoss = false
                pausedByCallMode = false
                callbacks.setPlayerVolume(FULL_VOLUME)
                true
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                hasFocus = false
                pausedByTransientLoss = true
                false
            }
            else -> {
                hasFocus = false
                pausedByTransientLoss = false
                false
            }
        }
    }

    fun onExplicitPauseOrStop() {
        isDucked = false
        pausedByTransientLoss = false
        pausedByCallMode = false
        hasFocus = false
        callbacks.setPlayerVolume(FULL_VOLUME)
        callbacks.abandonSystemFocus()
    }

    fun onAudioFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (callbacks.isCurrentlyPlaying()) {
                    isDucked = true
                    callbacks.setPlayerVolume(DUCK_VOLUME)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasFocus = false
                if (isDucked) {
                    isDucked = false
                    callbacks.setPlayerVolume(FULL_VOLUME)
                }
                if (callbacks.isCurrentlyPlaying() || pausedByCallMode || pausedByTransientLoss) {
                    pausedByTransientLoss = true
                    callbacks.pauseForInterruption()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                isDucked = false
                pausedByTransientLoss = false
                pausedByCallMode = false
                callbacks.setPlayerVolume(FULL_VOLUME)
                if (callbacks.isCurrentlyPlaying()) {
                    callbacks.pauseForInterruption()
                }
                callbacks.abandonSystemFocus()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (isDucked) {
                    isDucked = false
                    callbacks.setPlayerVolume(FULL_VOLUME)
                } else if (pausedByTransientLoss && !isCallMode(currentAudioMode)) {
                    pausedByTransientLoss = false
                    pausedByCallMode = false
                    callbacks.resumeAfterInterruption()
                }
            }
        }
    }

    fun onAudioModeChanged(newMode: Int) {
        currentAudioMode = newMode
        if (isCallMode(newMode)) {
            if (callbacks.isCurrentlyPlaying()) {
                pausedByCallMode = true
                if (isDucked) {
                    isDucked = false
                    callbacks.setPlayerVolume(FULL_VOLUME)
                }
                callbacks.pauseForInterruption()
            }
        } else if (newMode == AudioManager.MODE_NORMAL) {
            if (pausedByCallMode) {
                pausedByCallMode = false
                if (hasFocus) {
                    pausedByTransientLoss = false
                    callbacks.resumeAfterInterruption()
                } else if (!pausedByTransientLoss) {
                    if (callbacks.requestSystemFocus() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        hasFocus = true
                        callbacks.resumeAfterInterruption()
                    }
                }
                // If pausedByTransientLoss is true and !hasFocus, AUDIOFOCUS_GAIN from Telecom will resume cleanly.
            }
        }
    }

    companion object {
        const val FULL_VOLUME = 1.0f
        const val DUCK_VOLUME = 0.28f

        fun isCallMode(mode: Int): Boolean {
            return mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == 4 // AudioManager.MODE_CALL_SCREENING (API 30+)
        }
    }
}

/**
 * Android runtime wrapper around [ReadMcAudioFocusStateMachine] with smooth coroutine volume ramps
 * and API 31+ zero-permission `OnModeChangedListener` call detection.
 */
class ReadMcAudioFocusController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isPlayerPlaying: () -> Boolean,
    private val getVolume: () -> Float,
    private val setVolume: (Float) -> Unit,
    private val onPauseForInterruption: () -> Unit,
    private val onResumeAfterInterruption: () -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var volumeRampJob: Job? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        stateMachine.onAudioFocusChange(change)
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                // CONTENT_TYPE_MUSIC + setWillPauseWhenDucked(false) ensures Android 8+ automatic ducking
                // gently lowers volume during notifications instead of cutting/pausing speech abruptly.
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setWillPauseWhenDucked(false)
        .setAcceptsDelayedFocusGain(true)
        .setOnAudioFocusChangeListener(focusListener, mainHandler)
        .build()

    private val stateMachine = ReadMcAudioFocusStateMachine(
        object : ReadMcAudioFocusStateMachine.Callbacks {
            override fun isCurrentlyPlaying(): Boolean = isPlayerPlaying()

            override fun getPlayerVolume(): Float = getVolume()

            override fun setPlayerVolume(volume: Float) {
                rampVolumeSmoothly(
                    target = volume,
                    durationMs = if (volume < getVolume()) 180L else 340L
                )
            }

            override fun pauseForInterruption() {
                volumeRampJob?.cancel()
                setVolume(ReadMcAudioFocusStateMachine.FULL_VOLUME)
                onPauseForInterruption()
            }

            override fun resumeAfterInterruption() {
                volumeRampJob?.cancel()
                setVolume(0.35f)
                onResumeAfterInterruption()
                rampVolumeSmoothly(target = ReadMcAudioFocusStateMachine.FULL_VOLUME, durationMs = 300L)
            }

            override fun abandonSystemFocus() {
                try {
                    audioManager.abandonAudioFocusRequest(focusRequest)
                } catch (_: Throwable) {
                }
            }

            override fun requestSystemFocus(): Int {
                return try {
                    audioManager.requestAudioFocus(focusRequest)
                } catch (_: Throwable) {
                    AudioManager.AUDIOFOCUS_REQUEST_FAILED
                }
            }
        }
    )

    private var modeListenerRegistration: Any? = null

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = AudioManager.OnModeChangedListener { mode ->
                mainHandler.post {
                    stateMachine.onAudioModeChanged(mode)
                }
            }
            try {
                audioManager.addOnModeChangedListener(ContextCompat.getMainExecutor(context), listener)
                modeListenerRegistration = listener
            } catch (_: Throwable) {
            }
        }
    }

    fun requestPlayAllowed(): Boolean {
        volumeRampJob?.cancel()
        val currentMode = try {
            audioManager.mode
        } catch (_: Throwable) {
            AudioManager.MODE_NORMAL
        }
        return stateMachine.onPlayRequested(currentMode)
    }

    fun notifyExplicitPauseOrStop() {
        volumeRampJob?.cancel()
        stateMachine.onExplicitPauseOrStop()
    }

    fun release() {
        volumeRampJob?.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = modeListenerRegistration as? AudioManager.OnModeChangedListener
            if (listener != null) {
                try {
                    audioManager.removeOnModeChangedListener(listener)
                } catch (_: Throwable) {
                }
            }
            modeListenerRegistration = null
        }
        stateMachine.onExplicitPauseOrStop()
    }

    private fun rampVolumeSmoothly(target: Float, durationMs: Long) {
        volumeRampJob?.cancel()
        val start = getVolume().coerceIn(0f, 1f)
        val clampedTarget = target.coerceIn(0f, 1f)
        if (kotlin.math.abs(start - clampedTarget) < 0.02f || durationMs <= 0L) {
            setVolume(clampedTarget)
            return
        }
        volumeRampJob = scope.launch {
            val steps = 10
            val stepDelay = (durationMs / steps).coerceAtLeast(15L)
            for (i in 1..steps) {
                val fraction = i.toFloat() / steps.toFloat()
                val nextVol = start + (clampedTarget - start) * fraction
                setVolume(nextVol.coerceIn(0f, 1f))
                delay(stepDelay)
            }
            setVolume(clampedTarget)
        }
    }
}
