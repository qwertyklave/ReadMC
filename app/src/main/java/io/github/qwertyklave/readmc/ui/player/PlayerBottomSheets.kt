package io.github.qwertyklave.readmc.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import io.github.qwertyklave.readmc.data.db.entity.AudiobookBookmarkEntity
import io.github.qwertyklave.readmc.player.PlayerUiState
import io.github.qwertyklave.readmc.player.SafeVolumeBoostAudioProcessor
import io.github.qwertyklave.readmc.player.SleepTimerMode
import io.github.qwertyklave.readmc.player.SleepTimerState
import io.github.qwertyklave.readmc.ui.components.TimeFormatters
import java.util.Locale

/**
 * D7 — Player Bottom Sheets: Speed (0.5x..3.0x), Sleep Timer, Queue/Tracks, Bookmarks.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedControlSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Oynatma Hızı", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = String.format(Locale.US, "%.2fx", currentSpeed),
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.SecondaryAccent
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Slider(
                value = currentSpeed.coerceIn(0.5f, 3.0f),
                onValueChange = { onSelectSpeed((Math.round(it * 20f) / 20f).coerceIn(0.5f, 3.0f)) },
                valueRange = 0.5f..3.0f,
                colors = SliderDefaults.colors(
                    thumbColor = NocturneColors.SecondaryAccent,
                    activeTrackColor = NocturneColors.PrimaryAccent,
                    inactiveTrackColor = NocturneColors.SeekTrackInactive
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    val selected = kotlin.math.abs(currentSpeed - preset) < 0.03f
                    Row(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(if (selected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                            .border(
                                1.dp,
                                if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                                NocturneShapes.Pill
                            )
                            .clickable { onSelectSpeed(preset) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${preset}x",
                            style = NocturneTextStyles.CounterTabular,
                            color = NocturneColors.TextPrimary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VolumeBoostSheet(
    currentBoostPercent: Int,
    onSelectBoostPercent: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val steps = SafeVolumeBoostAudioProcessor.ALLOWED_STEPS

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ses Güçlendirici", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = if (currentBoostPercent > 0) "+%$currentBoostPercent" else "Kapalı",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.SecondaryAccent
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Kısık kayıtları kulaklığa zarar vermeden ve cızırtı oluşturmadan güvenli sınırlayıcı ile güçlendirir.",
                style = MaterialTheme.typography.bodySmall,
                color = NocturneColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))
            Slider(
                value = currentBoostPercent.coerceIn(0, 50).toFloat(),
                onValueChange = { raw ->
                    onSelectBoostPercent(SafeVolumeBoostAudioProcessor.snapBoostPercent(raw.toInt()))
                },
                valueRange = 0f..50f,
                steps = 4,
                colors = SliderDefaults.colors(
                    thumbColor = NocturneColors.SecondaryAccent,
                    activeTrackColor = NocturneColors.PrimaryAccent,
                    inactiveTrackColor = NocturneColors.SeekTrackInactive
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                steps.forEach { step ->
                    val selected = currentBoostPercent == step
                    val label = if (step == 0) "Kapalı (%0)" else "+%$step"
                    Row(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(if (selected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                            .border(
                                1.dp,
                                if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                                NocturneShapes.Pill
                            )
                            .clickable { onSelectBoostPercent(step) }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selected) {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = label,
                            style = NocturneTextStyles.CounterTabular,
                            color = NocturneColors.TextPrimary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    sleepState: SleepTimerState,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfBook: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val minuteChoices = listOf(5, 10, 15, 30, 45, 60)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("Uyku Zamanlayıcısı", style = MaterialTheme.typography.headlineSmall)
            if (sleepState.isActive) {
                Spacer(modifier = Modifier.height(4.dp))
                val msg = if (sleepState.mode == SleepTimerMode.END_OF_BOOK) {
                    "Aktif: Kitap bitince duraklatılacak"
                } else {
                    "Kalan süre: ${TimeFormatters.formatClock(sleepState.remainingSeconds * 1000L)}"
                }
                Text(msg, style = NocturneTextStyles.CounterTabular, color = NocturneColors.SecondaryAccent)
            }
            Spacer(modifier = Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                minuteChoices.forEach { min ->
                    val selected = sleepState.mode == SleepTimerMode.COUNTDOWN && sleepState.selectedMinutes == min
                    Row(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(if (selected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                            .border(
                                1.dp,
                                if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                                NocturneShapes.Pill
                            )
                            .clickable {
                                onSelectMinutes(min)
                                onDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selected) {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text("$min dk", style = NocturneTextStyles.CounterTabular)
                    }
                }
                val eobSelected = sleepState.mode == SleepTimerMode.END_OF_BOOK
                Row(
                    modifier = Modifier
                        .clip(NocturneShapes.Pill)
                        .background(if (eobSelected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                        .border(
                            1.dp,
                            if (eobSelected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                            NocturneShapes.Pill
                        )
                        .clickable {
                            onSelectEndOfBook()
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Kitap bitince", style = MaterialTheme.typography.labelLarge)
                }
            }
            if (sleepState.isActive) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        onCancelTimer()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NocturneColors.ErrorCoral)
                ) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Geri Sayımı İptal Et")
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderQueueAndTracksSheet(
    state: PlayerUiState,
    onSelectTrack: (Int) -> Unit,
    onSelectBook: (folderId: Long, bookId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tabIndex by remember { mutableIntStateOf(if (state.tracks.size > 1) 0 else 1) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            TabRow(
                selectedTabIndex = tabIndex,
                containerColor = NocturneColors.Surface,
                contentColor = NocturneColors.SecondaryAccent,
                indicator = { positions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(positions[tabIndex]),
                        color = NocturneColors.SecondaryAccent
                    )
                }
            ) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text("Parçalar (${state.tracks.size})") }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text("Klasör Sırası (${state.folderQueueBooks.size})") }
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (tabIndex == 0) {
                    itemsIndexed(state.tracks, key = { _, t -> t.id }) { idx, track ->
                        val active = idx == state.currentTrackIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(NocturneShapes.Cover)
                                .background(if (active) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                                .clickable { onSelectTrack(idx) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (active) {
                                Icon(Icons.Outlined.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = "${idx + 1}. ${track.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = TimeFormatters.formatClock(track.durationMs),
                                style = NocturneTextStyles.CounterTabular,
                                color = NocturneColors.TextSecondary
                            )
                        }
                    }
                } else {
                    itemsIndexed(state.folderQueueBooks, key = { _, b -> b.book.id }) { idx, bwt ->
                        val active = bwt.book.id == state.activeBookId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(NocturneShapes.Cover)
                                .background(if (active) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                                .clickable { onSelectBook(bwt.book.folderId, bwt.book.id) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${bwt.book.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = TimeFormatters.formatHumanDuration(bwt.book.totalDurationMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = NocturneColors.TextSecondary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<AudiobookBookmarkEntity>,
    onJumpTo: (AudiobookBookmarkEntity) -> Unit,
    onAddCurrent: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newLabel by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("Yer İmleri (${bookmarks.size})", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newLabel,
                    onValueChange = { if (it.length <= 120) newLabel = it },
                    singleLine = true,
                    placeholder = { Text("Yer imi notu...") },
                    modifier = Modifier.weight(1f),
                    shape = NocturneShapes.Cover,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NocturneColors.SecondaryAccent,
                        unfocusedBorderColor = NocturneColors.DividerSubtle,
                        focusedTextColor = NocturneColors.TextPrimary,
                        unfocusedTextColor = NocturneColors.TextPrimary
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onAddCurrent(newLabel.ifBlank { "Yer İmi" })
                        newLabel = ""
                    },
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.buttonColors(containerColor = NocturneColors.PrimaryAccent)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Ekle")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(bookmarks, key = { _, bm -> bm.id }) { _, bm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(NocturneShapes.Cover)
                            .background(NocturneColors.SurfaceContainerHigh)
                            .clickable { onJumpTo(bm) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bm.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "Parça ${bm.trackIndex + 1} • ${TimeFormatters.formatClock(bm.positionMs)}",
                                style = NocturneTextStyles.CounterTabular,
                                color = NocturneColors.SecondaryAccent
                            )
                        }
                        IconButton(onClick = { onDelete(bm.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = NocturneColors.ErrorCoral)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
