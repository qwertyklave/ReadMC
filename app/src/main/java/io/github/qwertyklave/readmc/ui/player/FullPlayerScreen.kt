package io.github.qwertyklave.readmc.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import io.github.qwertyklave.readmc.player.SleepTimerMode
import io.github.qwertyklave.readmc.ui.audiobooks.AudiobooksViewModel
import io.github.qwertyklave.readmc.ui.components.CoverArtwork
import io.github.qwertyklave.readmc.ui.components.TimeFormatters
import java.util.Locale

private enum class ActivePlayerSheet {
    NONE,
    SPEED,
    VOLUME_BOOST,
    SLEEP,
    QUEUE,
    BOOKMARKS
}

/**
 * D5 — Full-Screen Audiobook Player styled strictly with Nocturne tokens.
 */
@Composable
fun FullPlayerScreen(
    viewModel: AudiobooksViewModel,
    onCollapse: () -> Unit
) {
    val state by viewModel.playerController.uiState.collectAsState()
    val prefs by viewModel.userPreferences.collectAsState()
    val bookId = state.activeBookId
    val bookmarks by remember(bookId) {
        if (bookId != null) viewModel.observeBookmarks(bookId) else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    var activeSheet by remember { mutableStateOf(ActivePlayerSheet.NONE) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderPosMs by remember { mutableFloatStateOf(0f) }

    val durationFloat = state.durationMs.coerceAtLeast(1L).toFloat()
    val displayedPosMs = if (isDraggingSlider) sliderPosMs.toLong() else state.positionMs
    val remainingMs = (state.durationMs - displayedPosMs).coerceAtLeast(0L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top bar (D5)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onCollapse) {
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = "Küçült",
                    tint = NocturneColors.TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    text = state.activeFolderName.ifEmpty { "Sesli Kitap" },
                    style = MaterialTheme.typography.labelMedium,
                    color = NocturneColors.SecondaryAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.tracks.size > 1) {
                    Text(
                        text = "Parça ${state.currentTrackIndex + 1}/${state.tracks.size}",
                        style = NocturneTextStyles.CounterTabular,
                        color = NocturneColors.TextSecondary
                    )
                }
            }
            IconButton(
                onClick = {
                    val label = "${state.currentTrackTitle} (${TimeFormatters.formatClock(state.positionMs)})"
                    viewModel.addBookmarkForCurrentPosition(label)
                },
                enabled = state.hasActiveMedia
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkAdd,
                    contentDescription = "Yer imi ekle",
                    tint = NocturneColors.SecondaryAccent
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Large Cover Art (D5)
        CoverArtwork(
            coverCache = viewModel.coverCache,
            coverCacheKey = state.activeCoverKey,
            contentDescription = state.activeBookTitle,
            modifier = Modifier
                .widthIn(max = 264.dp)
                .fillMaxWidth(0.68f)
                .aspectRatio(1f),
            shape = NocturneShapes.Card,
            iconSize = 72.dp
        )

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = state.activeBookTitle.ifEmpty { "Kitap seçilmedi" },
            style = MaterialTheme.typography.headlineMedium,
            color = NocturneColors.TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = listOfNotNull(
                state.activeBookAuthor?.takeIf { it.isNotBlank() },
                state.currentTrackTitle.takeIf { it.isNotBlank() }
            ).joinToString(" • "),
            style = MaterialTheme.typography.bodyMedium,
            color = NocturneColors.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.weight(1f))

        // Seek bar + Tabular timers (D5)
        Slider(
            value = displayedPosMs.toFloat().coerceIn(0f, durationFloat),
            onValueChange = {
                isDraggingSlider = true
                sliderPosMs = it
            },
            onValueChangeFinished = {
                isDraggingSlider = false
                viewModel.playerController.seekTo(sliderPosMs.toLong())
            },
            valueRange = 0f..durationFloat,
            colors = SliderDefaults.colors(
                thumbColor = NocturneColors.SecondaryAccent,
                activeTrackColor = NocturneColors.PrimaryAccent,
                inactiveTrackColor = NocturneColors.SeekTrackInactive
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = TimeFormatters.formatClock(displayedPosMs),
                style = NocturneTextStyles.CounterTabular,
                color = NocturneColors.TextPrimary
            )
            Text(
                text = "-${TimeFormatters.formatClock(remainingMs)}",
                style = NocturneTextStyles.CounterTabular,
                color = NocturneColors.TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Primary Playback Controls (D5)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.playerController.skipToPreviousBook() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SkipPrevious,
                    contentDescription = "Önceki kitap",
                    tint = NocturneColors.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = { viewModel.playerController.seekBack() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Replay10,
                        contentDescription = "${prefs.rewindSeconds} sn geri",
                        tint = NocturneColors.TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    text = "${prefs.rewindSeconds}s",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(NocturneShapes.Pill)
                    .background(NocturneColors.PrimaryAccent)
                    .clickable { viewModel.playerController.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (state.isPlaying) "Duraklat" else "Oynat",
                    tint = NocturneColors.TextPrimary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = { viewModel.playerController.seekForward() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forward30,
                        contentDescription = "${prefs.forwardSeconds} sn ileri",
                        tint = NocturneColors.TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    text = "${prefs.forwardSeconds}s",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.TextSecondary
                )
            }
            IconButton(
                onClick = { viewModel.playerController.skipToNextBook() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SkipNext,
                    contentDescription = "Sonraki kitap",
                    tint = NocturneColors.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Bottom Utility Pills -> D7 sheets (Row 1: Speed + Safe Volume Booster side by side; Row 2: Sleep, Queue, Bookmarks)
        val sleepLabel = when (state.sleepTimer.mode) {
            SleepTimerMode.OFF -> "Uyku"
            SleepTimerMode.END_OF_BOOK -> "Kitap sonu"
            SleepTimerMode.COUNTDOWN -> TimeFormatters.formatClock(state.sleepTimer.remainingSeconds * 1000L)
        }
        val boostLabel = if (state.volumeBoostPercent > 0) {
            "Ses +%${state.volumeBoostPercent}"
        } else {
            "Ses Güçlendir"
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PlayerUtilityPill(
                icon = Icons.Outlined.Speed,
                label = String.format(Locale.US, "Hız %.2gx", state.playbackSpeed),
                active = state.playbackSpeed != 1.0f,
                modifier = Modifier.weight(1f),
                onClick = { activeSheet = ActivePlayerSheet.SPEED }
            )
            PlayerUtilityPill(
                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                label = boostLabel,
                active = state.volumeBoostPercent > 0,
                modifier = Modifier.weight(1f),
                onClick = { activeSheet = ActivePlayerSheet.VOLUME_BOOST }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PlayerUtilityPill(
                icon = Icons.Outlined.Bedtime,
                label = sleepLabel,
                active = state.sleepTimer.isActive,
                modifier = Modifier.weight(1f),
                onClick = { activeSheet = ActivePlayerSheet.SLEEP }
            )
            PlayerUtilityPill(
                icon = Icons.AutoMirrored.Outlined.QueueMusic,
                label = "Sıra (${state.folderQueueBooks.size})",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = { activeSheet = ActivePlayerSheet.QUEUE }
            )
            PlayerUtilityPill(
                icon = Icons.Outlined.Bookmarks,
                label = "İmler (${bookmarks.size})",
                active = bookmarks.isNotEmpty(),
                modifier = Modifier.weight(1f),
                onClick = { activeSheet = ActivePlayerSheet.BOOKMARKS }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    when (activeSheet) {
        ActivePlayerSheet.SPEED -> SpeedControlSheet(
            currentSpeed = state.playbackSpeed,
            onSelectSpeed = { viewModel.playerController.setPlaybackSpeed(it) },
            onDismiss = { activeSheet = ActivePlayerSheet.NONE }
        )
        ActivePlayerSheet.VOLUME_BOOST -> VolumeBoostSheet(
            currentBoostPercent = state.volumeBoostPercent,
            onSelectBoostPercent = { viewModel.playerController.setVolumeBoostPercent(it) },
            onDismiss = { activeSheet = ActivePlayerSheet.NONE }
        )
        ActivePlayerSheet.SLEEP -> SleepTimerSheet(
            sleepState = state.sleepTimer,
            onSelectMinutes = { viewModel.playerController.sleepTimerManager.startMinutes(it) },
            onSelectEndOfBook = { viewModel.playerController.sleepTimerManager.startEndOfBook() },
            onCancelTimer = { viewModel.playerController.sleepTimerManager.cancel() },
            onDismiss = { activeSheet = ActivePlayerSheet.NONE }
        )
        ActivePlayerSheet.QUEUE -> FolderQueueAndTracksSheet(
            state = state,
            onSelectTrack = { idx ->
                viewModel.playerController.playTrackIndex(idx)
                activeSheet = ActivePlayerSheet.NONE
            },
            onSelectBook = { folderId, targetBookId ->
                viewModel.playBook(folderId, targetBookId)
                activeSheet = ActivePlayerSheet.NONE
            },
            onDismiss = { activeSheet = ActivePlayerSheet.NONE }
        )
        ActivePlayerSheet.BOOKMARKS -> BookmarksSheet(
            bookmarks = bookmarks,
            onJumpTo = { bm ->
                val fId = state.activeFolderId
                val bId = state.activeBookId
                if (fId != null && bId != null) {
                    if (bm.trackIndex == state.currentTrackIndex) {
                        viewModel.playerController.seekTo(bm.positionMs)
                    } else {
                        viewModel.jumpToBookmark(fId, bId, bm.trackIndex, bm.positionMs)
                    }
                }
                activeSheet = ActivePlayerSheet.NONE
            },
            onAddCurrent = { label -> viewModel.addBookmarkForCurrentPosition(label) },
            onDelete = { id -> viewModel.deleteBookmark(id) },
            onDismiss = { activeSheet = ActivePlayerSheet.NONE }
        )
        ActivePlayerSheet.NONE -> Unit
    }

    state.errorMessage?.let { err ->
        AlertDialog(
            onDismissRequest = { viewModel.playerController.clearError() },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.ErrorCoral,
            textContentColor = NocturneColors.TextPrimary,
            title = { Text("Oynatma Hatası") },
            text = { Text(err) },
            confirmButton = {
                TextButton(onClick = { viewModel.playerController.clearError() }) {
                    Text("Tamam", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }
}

@Composable
private fun PlayerUtilityPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(NocturneShapes.Pill)
            .background(if (active) NocturneColors.PrimaryAccent else NocturneColors.Surface)
            .border(
                width = 1.dp,
                color = if (active) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                shape = NocturneShapes.Pill
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) NocturneColors.TextPrimary else NocturneColors.SecondaryAccent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = NocturneTextStyles.CounterTabular,
            color = if (active) NocturneColors.TextPrimary else NocturneColors.SecondaryAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
