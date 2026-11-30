package io.github.qwertyklave.readmc.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.qwertyklave.readmc.MainActivity
import io.github.qwertyklave.readmc.ReadMcApplication
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Foreground Media3 playback service for ReadMC audiobooks.
 * - Independent from Activity lifecycle (continues when screen locks or app backgrounds).
 * - Respects `continueOnTaskRemoved` preference when swiped from Recents.
 * - Enforces controller access policy via [PlaybackSecurityPolicy].
 * - Saves playback position on ~1s controlled IO checkpoints and immediately on state transitions.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var checkpointJob: Job? = null

    private var lastSavedBookId: Long = -1L
    private var lastSavedTrackIndex: Int = -1
    private var lastSavedPositionMs: Long = -1L

    private val appContainer
        get() = (application as ReadMcApplication).container

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true) // handleAudioFocus = true
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(playerListener)
        exoPlayer = player

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPi = PendingIntent.getActivity(
            this,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val customRewindBtn = CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15)
            .setDisplayName("Geri Sar")
            .setSessionCommand(SessionCommand(ACTION_REWIND, Bundle.EMPTY))
            .build()

        val customForwardBtn = CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30)
            .setDisplayName("İleri Sar")
            .setSessionCommand(SessionCommand(ACTION_FORWARD, Bundle.EMPTY))
            .build()

        val session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPi)
            .setCustomLayout(ImmutableList.of(customRewindBtn, customForwardBtn))
            .setCallback(sessionCallback)
            .build()

        mediaSession = session

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(io.github.qwertyklave.readmc.R.string.app_name)
                .build()
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val continueInBg = runBlocking(Dispatchers.IO) {
            appContainer.userPreferencesRepository.getSnapshot().continueOnTaskRemoved
        }
        val player = exoPlayer
        if (player == null || !continueInBg || !player.playWhenReady) {
            flushPositionBlocking()
            player?.pause()
            player?.stop()
            stopSelf()
        } else {
            flushPositionAsync(force = true)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        checkpointJob?.cancel()
        flushPositionBlocking()
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val allowed = PlaybackSecurityPolicy.isAllowedController(
                ownPackageName = packageName,
                controllerPackageName = controller.packageName,
                isSystemTrusted = controller.isTrusted
            )
            if (!allowed) {
                return MediaSession.ConnectionResult.reject()
            }

            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(ACTION_REWIND, Bundle.EMPTY))
                .add(SessionCommand(ACTION_FORWARD, Bundle.EMPTY))
                .build()

            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val player = session.player
            val prefs = runBlocking(Dispatchers.IO) {
                appContainer.userPreferencesRepository.getSnapshot()
            }
            when (customCommand.customAction) {
                ACTION_REWIND -> {
                    val deltaMs = prefs.rewindSeconds * 1000L
                    player.seekTo((player.currentPosition - deltaMs).coerceAtLeast(0L))
                    flushPositionAsync(force = true)
                }
                ACTION_FORWARD -> {
                    val deltaMs = prefs.forwardSeconds * 1000L
                    val maxPos = if (player.duration > 0) player.duration else Long.MAX_VALUE
                    player.seekTo((player.currentPosition + deltaMs).coerceAtMost(maxPos))
                    flushPositionAsync(force = true)
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startControlledCheckpoints()
            } else {
                checkpointJob?.cancel()
                flushPositionAsync(force = true)
            }
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            flushPositionAsync(force = true)
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                val previousIndex = (exoPlayer?.currentMediaItemIndex ?: 0) - 1
                val prevTarget = exoPlayer?.takeIf { previousIndex >= 0 }
                    ?.getMediaItemAt(previousIndex)
                    ?.mediaId
                    ?.let { appContainer.playbackMediaRegistry.resolve(it) }
                val currTarget = mediaItem?.mediaId?.let { appContainer.playbackMediaRegistry.resolve(it) }

                if (prevTarget != null && currTarget != null && prevTarget.bookId != currTarget.bookId) {
                    // Previous book finished
                    serviceScope.launch(Dispatchers.IO) {
                        appContainer.audiobookRepository.savePlaybackPosition(
                            folderId = prevTarget.folderId,
                            bookId = prevTarget.bookId,
                            trackIndex = prevTarget.trackCount - 1,
                            positionMs = prevTarget.trackDurationMs,
                            isCompleted = true
                        )
                    }
                    if (appContainer.sleepTimerManager.onBookFinished()) {
                        return
                    }
                    val autoNext = runBlocking(Dispatchers.IO) {
                        appContainer.userPreferencesRepository.getSnapshot().autoPlayNextBook
                    }
                    if (!autoNext) {
                        exoPlayer?.pause()
                    }
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                flushPositionAsync(force = true)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                checkpointJob?.cancel()
                val currentItem = exoPlayer?.currentMediaItem
                val target = appContainer.playbackMediaRegistry.resolve(currentItem?.mediaId)
                if (target != null) {
                    val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: target.trackDurationMs
                    serviceScope.launch(Dispatchers.IO) {
                        appContainer.audiobookRepository.savePlaybackPosition(
                            folderId = target.folderId,
                            bookId = target.bookId,
                            trackIndex = target.trackIndex,
                            positionMs = pos,
                            isCompleted = true
                        )
                    }
                }
                appContainer.sleepTimerManager.onBookFinished()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            checkpointJob?.cancel()
            flushPositionAsync(force = true)
        }
    }

    private fun startControlledCheckpoints() {
        checkpointJob?.cancel()
        checkpointJob = serviceScope.launch {
            while (true) {
                delay(1000L)
                flushPositionAsync(force = false)
            }
        }
    }

    private fun flushPositionAsync(force: Boolean) {
        val player = exoPlayer ?: return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val target = appContainer.playbackMediaRegistry.resolve(mediaId) ?: return
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it > 0L } ?: target.trackDurationMs

        if (!force &&
            target.bookId == lastSavedBookId &&
            target.trackIndex == lastSavedTrackIndex &&
            abs(posMs - lastSavedPositionMs) < 250L
        ) {
            return
        }

        lastSavedBookId = target.bookId
        lastSavedTrackIndex = target.trackIndex
        lastSavedPositionMs = posMs

        val isCompleted = target.trackIndex >= target.trackCount - 1 &&
            duration > 0L &&
            posMs >= (duration - 2000L).coerceAtLeast(0L)

        serviceScope.launch(Dispatchers.IO) {
            appContainer.audiobookRepository.savePlaybackPosition(
                folderId = target.folderId,
                bookId = target.bookId,
                trackIndex = target.trackIndex,
                positionMs = posMs,
                isCompleted = isCompleted
            )
        }
    }

    private fun flushPositionBlocking() {
        val player = exoPlayer ?: return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val target = appContainer.playbackMediaRegistry.resolve(mediaId) ?: return
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it > 0L } ?: target.trackDurationMs
        val isCompleted = target.trackIndex >= target.trackCount - 1 &&
            duration > 0L &&
            posMs >= (duration - 2000L).coerceAtLeast(0L)

        runBlocking {
            withContext(Dispatchers.IO + NonCancellable) {
                appContainer.audiobookRepository.savePlaybackPosition(
                    folderId = target.folderId,
                    bookId = target.bookId,
                    trackIndex = target.trackIndex,
                    positionMs = posMs,
                    isCompleted = isCompleted
                )
            }
        }
    }

    companion object {
        const val ACTION_REWIND = "io.github.qwertyklave.readmc.ACTION_REWIND"
        const val ACTION_FORWARD = "io.github.qwertyklave.readmc.ACTION_FORWARD"
    }
}
