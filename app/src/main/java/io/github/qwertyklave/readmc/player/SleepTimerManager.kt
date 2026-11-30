package io.github.qwertyklave.readmc.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SleepTimerMode {
    OFF,
    COUNTDOWN,
    END_OF_BOOK
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val selectedMinutes: Int = 0,
    val remainingSeconds: Long = 0L
) {
    val isActive: Boolean get() = mode != SleepTimerMode.OFF
}

/**
 * Manages countdown (5..60 min) and end-of-book sleep timers.
 */
class SleepTimerManager(
    private val scope: CoroutineScope,
    private val onExpired: () -> Unit
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun startMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 180)
        timerJob?.cancel()
        _state.value = SleepTimerState(
            mode = SleepTimerMode.COUNTDOWN,
            selectedMinutes = clamped,
            remainingSeconds = clamped * 60L
        )
        timerJob = scope.launch {
            while (true) {
                delay(1000L)
                val current = _state.value
                if (current.mode != SleepTimerMode.COUNTDOWN) break
                val next = current.remainingSeconds - 1L
                if (next <= 0L) {
                    _state.value = SleepTimerState()
                    onExpired()
                    break
                } else {
                    _state.value = current.copy(remainingSeconds = next)
                }
            }
        }
    }

    fun startEndOfBook() {
        timerJob?.cancel()
        _state.value = SleepTimerState(
            mode = SleepTimerMode.END_OF_BOOK,
            selectedMinutes = 0,
            remainingSeconds = 0L
        )
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState()
    }

    fun onBookFinished(): Boolean {
        if (_state.value.mode == SleepTimerMode.END_OF_BOOK) {
            cancel()
            onExpired()
            return true
        }
        return false
    }
}
