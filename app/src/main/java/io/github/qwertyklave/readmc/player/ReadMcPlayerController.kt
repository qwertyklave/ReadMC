package io.github.qwertyklave.readmc.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.data.db.dao.AudiobookWithTracks
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import io.github.qwertyklave.readmc.data.repository.AudiobookRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class PlayerUiState(
    val hasActiveMedia: Boolean = false,
    val activeFolderId: Long? = null,
    val activeFolderName: String = "",
    val activeBookId: Long? = null,
    val activeBookTitle: String = "",
    val activeBookAuthor: String? = null,
    val activeCoverKey: String? = null,
    val tracks: List<AudiobookTrackEntity> = emptyList(),
    val currentTrackIndex: Int = 0,
    val currentTrackTitle: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bookElapsedMs: Long = 0L,
    val bookTotalDurationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val volumeBoostPercent: Int = 0,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val folderQueueBooks: List<AudiobookWithTracks> = emptyList(),
    val errorMessage: String? = null
)

/**
 * UI-facing Media3 controller coordinating folder-scoped audiobook playback,
 * multi-track books, live playlist reordering, sleep timer, and safe error handling.
 */
class ReadMcPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val audiobookRepository: AudiobookRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val uriManager: PersistableUriManager,
    private val coverCache: LocalCoverCache,
    private val registry: PlaybackMediaRegistry,
    private val volumeBoostProcessor: SafeVolumeBoostAudioProcessor,
    val sleepTimerManager: SleepTimerManager
) {
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var uiTickerJob: Job? = null

    init {
        scope.launch {
            sleepTimerManager.state.collect { sleep ->
                _uiState.update { it.copy(sleepTimer = sleep) }
            }
        }
        scope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                volumeBoostProcessor.setBoostPercent(prefs.volumeBoostPercent)
                _uiState.update { it.copy(volumeBoostPercent = prefs.volumeBoostPercent) }
            }
        }
    }

    fun pauseFromSleepTimer() {
        scope.launch(Dispatchers.Main) {
            val ctrl = mediaController ?: return@launch
            ctrl.pause()
            flushCurrentPositionNow()
        }
    }

    suspend fun playFolderFromResume(folderId: Long) {
        val folder = audiobookRepository.getFolderById(folderId) ?: return
        val books = audiobookRepository.getBooksInFolder(folderId)
        if (books.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Bu klasörde henüz dinlenecek kitap yok.") }
            return
        }
        val targetBook = books.firstOrNull { it.book.id == folder.lastPlayedBookId } ?: books.first()
        val trackIdx = if (targetBook.book.id == folder.lastPlayedBookId) {
            folder.lastPlayedTrackIndex
        } else {
            targetBook.book.currentTrackIndex
        }
        val posMs = if (targetBook.book.id == folder.lastPlayedBookId) {
            folder.lastPositionMs
        } else {
            targetBook.book.currentPositionMs
        }
        playBook(folderId, targetBook.book.id, trackIdx, posMs)
    }

    suspend fun playBook(
        folderId: Long,
        bookId: Long,
        overrideTrackIndex: Int? = null,
        overridePositionMs: Long? = null
    ) {
        val folder = audiobookRepository.getFolderById(folderId)
        val booksInFolder = audiobookRepository.getBooksInFolder(folderId)
        val targetBookWithTracks = booksInFolder.firstOrNull { it.book.id == bookId }
        if (folder == null || targetBookWithTracks == null) {
            _uiState.update { it.copy(errorMessage = "Seçilen kitap veya klasör bulunamadı.") }
            return
        }

        val targetTracks = targetBookWithTracks.orderedTracks
        if (targetTracks.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Bu kitapta oynatılabilir ses parçası bulunamadı.") }
            return
        }

        // Verify all tracks of the target book are accessible before launching playback
        val inaccessible = withContext(Dispatchers.IO) {
            targetTracks.firstOrNull { !uriManager.isUriAccessible(it.sourceUri) }
        }
        if (inaccessible != null) {
            audiobookRepository.verifyAllTracksAccessibility()
            _uiState.update {
                it.copy(
                    errorMessage = "'${targetBookWithTracks.book.title}' dosyasına erişilemiyor. Ayarlar veya klasörden dosyayı yeniden bağlayın."
                )
            }
            return
        }

        val prefs = preferencesRepository.getSnapshot()
        volumeBoostProcessor.setBoostPercent(prefs.volumeBoostPercent)
        val desiredTrackIdx = (overrideTrackIndex ?: targetBookWithTracks.book.currentTrackIndex)
            .coerceIn(0, targetTracks.lastIndex)
        val rawSavedPos = (overridePositionMs ?: targetBookWithTracks.book.currentPositionMs).coerceAtLeast(0L)
        val smartRewindMs = if (rawSavedPos > 5000L) prefs.smartRewindOnResumeSeconds * 1000L else 0L
        val resumePosMs = (rawSavedPos - smartRewindMs).coerceAtLeast(0L)

        // Build full folder queue into Media3 playlist
        val queueTargets = mutableListOf<PlaybackMediaRegistry.TrackTarget>()
        val mediaItems = mutableListOf<MediaItem>()
        var startMediaItemIndex = 0

        for (bwt in booksInFolder) {
            val ordered = bwt.orderedTracks
            val artBytes = withContext(Dispatchers.IO) {
                coverCache.loadCoverBytesSync(bwt.book.coverCacheKey)
            }
            ordered.forEachIndexed { tIdx, tr ->
                val mediaId = PlaybackMediaRegistry.buildMediaId(folderId, bwt.book.id, tIdx, tr.id)
                if (bwt.book.id == bookId && tIdx == desiredTrackIdx) {
                    startMediaItemIndex = mediaItems.size
                }
                val target = PlaybackMediaRegistry.TrackTarget(
                    mediaId = mediaId,
                    folderId = folderId,
                    folderName = folder.name,
                    bookId = bwt.book.id,
                    bookTitle = bwt.book.title,
                    bookAuthor = bwt.book.author,
                    coverCacheKey = bwt.book.coverCacheKey,
                    trackIndex = tIdx,
                    trackCount = ordered.size,
                    trackId = tr.id,
                    trackTitle = tr.title,
                    trackDurationMs = tr.durationMs,
                    sourceUri = tr.sourceUri
                )
                queueTargets.add(target)
                mediaItems.add(buildPrivacySafeMediaItem(target, artBytes))
            }
        }

        registry.clearAndRegister(queueTargets)

        val controller = ensureConnectedController() ?: run {
            _uiState.update { it.copy(errorMessage = "Oynatma servisi başlatılamadı.") }
            return
        }

        withContext(Dispatchers.Main) {
            controller.setMediaItems(mediaItems, startMediaItemIndex, resumePosMs)
            controller.setPlaybackSpeed(prefs.defaultPlaybackSpeed.coerceIn(0.5f, 3.0f))
            controller.prepare()
            controller.play()
        }

        preferencesRepository.setLastActiveFolderId(folderId)
        _uiState.update {
            it.copy(
                hasActiveMedia = true,
                activeFolderId = folderId,
                activeFolderName = folder.name,
                activeBookId = bookId,
                activeBookTitle = targetBookWithTracks.book.title,
                activeBookAuthor = targetBookWithTracks.book.author,
                activeCoverKey = targetBookWithTracks.book.coverCacheKey,
                tracks = targetTracks,
                currentTrackIndex = desiredTrackIdx,
                currentTrackTitle = targetTracks[desiredTrackIdx].title,
                positionMs = resumePosMs,
                durationMs = targetTracks[desiredTrackIdx].durationMs,
                bookTotalDurationMs = targetBookWithTracks.book.totalDurationMs,
                playbackSpeed = prefs.defaultPlaybackSpeed.coerceIn(0.5f, 3.0f),
                folderQueueBooks = booksInFolder,
                errorMessage = null
            )
        }
        syncUiFromController()
    }

    /**
     * Reorders the Media3 playlist safely when books are dragged in FolderDetailScreen (D3),
     * without interrupting or resetting the currently playing track & position.
     */
    suspend fun onFolderQueueReordered(folderId: Long) {
        val state = _uiState.value
        if (!state.hasActiveMedia || state.activeFolderId != folderId) return
        val controller = mediaController ?: return
        val booksInFolder = audiobookRepository.getBooksInFolder(folderId)

        val currentMediaId = withContext(Dispatchers.Main) {
            controller.currentMediaItem?.mediaId
        }

        val newTargets = mutableListOf<PlaybackMediaRegistry.TrackTarget>()
        for (bwt in booksInFolder) {
            val ordered = bwt.orderedTracks
            ordered.forEachIndexed { tIdx, tr ->
                val mediaId = PlaybackMediaRegistry.buildMediaId(folderId, bwt.book.id, tIdx, tr.id)
                newTargets.add(
                    PlaybackMediaRegistry.TrackTarget(
                        mediaId = mediaId,
                        folderId = folderId,
                        folderName = state.activeFolderName,
                        bookId = bwt.book.id,
                        bookTitle = bwt.book.title,
                        bookAuthor = bwt.book.author,
                        coverCacheKey = bwt.book.coverCacheKey,
                        trackIndex = tIdx,
                        trackCount = ordered.size,
                        trackId = tr.id,
                        trackTitle = tr.title,
                        trackDurationMs = tr.durationMs,
                        sourceUri = tr.sourceUri
                    )
                )
            }
        }
        registry.clearAndRegister(newTargets)

        withContext(Dispatchers.Main) {
            val currentIdx = controller.currentMediaItemIndex
            val newActiveIdx = newTargets.indexOfFirst { it.mediaId == currentMediaId }
            if (newActiveIdx >= 0 && currentIdx >= 0) {
                // Remove everything after current, then before current, then re-insert around current item
                val totalCount = controller.mediaItemCount
                if (currentIdx + 1 < totalCount) {
                    controller.removeMediaItems(currentIdx + 1, totalCount)
                }
                if (currentIdx > 0) {
                    controller.removeMediaItems(0, currentIdx)
                }
                val beforeItems = newTargets.subList(0, newActiveIdx).map { target ->
                    buildPrivacySafeMediaItem(target, coverCache.loadCoverBytesSync(target.coverCacheKey))
                }
                val afterItems = newTargets.subList(newActiveIdx + 1, newTargets.size).map { target ->
                    buildPrivacySafeMediaItem(target, coverCache.loadCoverBytesSync(target.coverCacheKey))
                }
                if (beforeItems.isNotEmpty()) controller.addMediaItems(0, beforeItems)
                if (afterItems.isNotEmpty()) controller.addMediaItems(controller.mediaItemCount, afterItems)
            }
        }

        _uiState.update { it.copy(folderQueueBooks = booksInFolder) }
    }

    fun togglePlayPause() {
        scope.launch(Dispatchers.Main) {
            val ctrl = mediaController ?: return@launch
            if (ctrl.isPlaying) {
                ctrl.pause()
                flushCurrentPositionNow()
            } else {
                // PlaybackService ForwardingPlayer handles smartRewindOnResumeSeconds uniformly
                // across UI, notification, headphones, and car Bluetooth AVRCP resume.
                ctrl.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        scope.launch(Dispatchers.Main) {
            val ctrl = mediaController ?: return@launch
            ctrl.seekTo(positionMs.coerceAtLeast(0L))
            flushCurrentPositionNow()
            syncUiFromController()
        }
    }

    fun seekBack() {
        scope.launch(Dispatchers.Main) {
            val ctrl = mediaController ?: return@launch
            val secs = withContext(Dispatchers.IO) { preferencesRepository.getSnapshot().rewindSeconds }
            ctrl.seekTo((ctrl.currentPosition - secs * 1000L).coerceAtLeast(0L))
            flushCurrentPositionNow()
            syncUiFromController()
        }
    }

    fun seekForward() {
        scope.launch(Dispatchers.Main) {
            val ctrl = mediaController ?: return@launch
            val secs = withContext(Dispatchers.IO) { preferencesRepository.getSnapshot().forwardSeconds }
            val maxDur = ctrl.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            ctrl.seekTo((ctrl.currentPosition + secs * 1000L).coerceAtMost(maxDur))
            flushCurrentPositionNow()
            syncUiFromController()
        }
    }

    fun playTrackIndex(trackIndex: Int) {
        val state = _uiState.value
        val bookId = state.activeBookId ?: return
        val folderId = state.activeFolderId ?: return
        scope.launch {
            playBook(folderId, bookId, overrideTrackIndex = trackIndex, overridePositionMs = 0L)
        }
    }

    fun skipToNextBook() {
        val state = _uiState.value
        val folderId = state.activeFolderId ?: return
        val currentBookId = state.activeBookId ?: return
        val queue = state.folderQueueBooks
        val idx = queue.indexOfFirst { it.book.id == currentBookId }
        if (idx >= 0 && idx + 1 < queue.size) {
            flushCurrentPositionNow()
            scope.launch {
                val nextBook = queue[idx + 1]
                playBook(folderId, nextBook.book.id)
            }
        }
    }

    fun skipToPreviousBook() {
        val state = _uiState.value
        val folderId = state.activeFolderId ?: return
        val currentBookId = state.activeBookId ?: return
        val queue = state.folderQueueBooks
        val idx = queue.indexOfFirst { it.book.id == currentBookId }
        if (idx > 0) {
            flushCurrentPositionNow()
            scope.launch {
                val prevBook = queue[idx - 1]
                playBook(folderId, prevBook.book.id)
            }
        } else {
            seekTo(0L)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        scope.launch(Dispatchers.Main) {
            mediaController?.setPlaybackSpeed(clamped)
            _uiState.update { it.copy(playbackSpeed = clamped) }
        }
    }

    fun setVolumeBoostPercent(percent: Int) {
        val snapped = SafeVolumeBoostAudioProcessor.snapBoostPercent(percent)
        volumeBoostProcessor.setBoostPercent(snapped)
        _uiState.update { it.copy(volumeBoostPercent = snapped) }
        scope.launch(Dispatchers.IO) {
            preferencesRepository.setVolumeBoostPercent(snapped)
        }
    }

    fun flushOnBackground() {
        flushCurrentPositionNow()
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun flushCurrentPositionNow() {
        val ctrl = mediaController ?: return
        val target = registry.resolve(ctrl.currentMediaItem?.mediaId) ?: return
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        val dur = ctrl.duration.takeIf { it > 0L } ?: target.trackDurationMs
        val isCompleted = target.trackIndex >= target.trackCount - 1 &&
            dur > 0L &&
            pos >= (dur - 2000L).coerceAtLeast(0L)

        scope.launch(Dispatchers.IO) {
            audiobookRepository.savePlaybackPosition(
                folderId = target.folderId,
                bookId = target.bookId,
                trackIndex = target.trackIndex,
                positionMs = pos,
                isCompleted = isCompleted
            )
        }
    }

    private suspend fun ensureConnectedController(): MediaController? {
        mediaController?.let { if (it.isConnected) return it }
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val future = MediaController.Builder(context, sessionToken).buildAsync()
                controllerFuture = future
                future.addListener(
                    {
                        try {
                            val ctrl = future.get()
                            ctrl.addListener(controllerListener)
                            mediaController = ctrl
                            startUiTicker()
                            if (cont.isActive) cont.resume(ctrl)
                        } catch (_: Exception) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                    ContextCompat.getMainExecutor(context)
                )
            }
        }
    }

    private val controllerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncUiFromController()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncUiFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncUiFromController()
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "Ses dosyası oynatılamadı (bozuk, desteklenmeyen biçim veya erişim izni yok)."
                )
            }
        }
    }

    private fun startUiTicker() {
        uiTickerJob?.cancel()
        uiTickerJob = scope.launch(Dispatchers.Main) {
            while (true) {
                syncUiFromController()
                delay(500L)
            }
        }
    }

    private fun syncUiFromController() {
        val ctrl = mediaController ?: return
        val mediaId = ctrl.currentMediaItem?.mediaId
        val target = registry.resolve(mediaId) ?: return
        val posMs = ctrl.currentPosition.coerceAtLeast(0L)
        val durMs = ctrl.duration.takeIf { it > 0L } ?: target.trackDurationMs

        val bookWithTracks = _uiState.value.folderQueueBooks.firstOrNull { it.book.id == target.bookId }
        val orderedTracks = bookWithTracks?.orderedTracks ?: _uiState.value.tracks
        val priorTracksDuration = orderedTracks
            .take(target.trackIndex)
            .sumOf { it.durationMs }
        val totalBookDuration = orderedTracks.sumOf { it.durationMs }.coerceAtLeast(durMs)

        _uiState.update {
            it.copy(
                hasActiveMedia = true,
                activeFolderId = target.folderId,
                activeFolderName = target.folderName,
                activeBookId = target.bookId,
                activeBookTitle = target.bookTitle,
                activeBookAuthor = target.bookAuthor,
                activeCoverKey = target.coverCacheKey,
                tracks = orderedTracks,
                currentTrackIndex = target.trackIndex,
                currentTrackTitle = target.trackTitle,
                positionMs = posMs,
                durationMs = durMs,
                bookElapsedMs = priorTracksDuration + posMs,
                bookTotalDurationMs = totalBookDuration,
                isPlaying = ctrl.isPlaying,
                playbackSpeed = ctrl.playbackParameters.speed
            )
        }
    }

    private fun buildPrivacySafeMediaItem(
        target: PlaybackMediaRegistry.TrackTarget,
        artBytes: ByteArray?
    ): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(target.bookTitle)
            .setAlbumTitle(target.folderName)
            .setArtist(target.bookAuthor ?: target.trackTitle)
            .setDisplayTitle(target.bookTitle)
            .setSubtitle(target.trackTitle)
        if (artBytes != null && artBytes.isNotEmpty()) {
            metadataBuilder.setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
        return MediaItem.Builder()
            .setMediaId(target.mediaId)
            .setUri(Uri.parse(target.sourceUri))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }
}
