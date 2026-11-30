package io.github.qwertyklave.readmc.ui.audiobooks

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import io.github.qwertyklave.readmc.data.db.dao.AudiobookWithTracks
import io.github.qwertyklave.readmc.ui.components.CoverArtwork
import io.github.qwertyklave.readmc.ui.components.TimeFormatters

/**
 * D3 — Folder Detail Screen (Klasör İçi).
 * Shows ONLY books inside [folderId], folder-independent Resume button,
 * YouTube-playlist style drag-and-drop reordering, and SAF + Kitap Ekle flow (D4).
 */
@Composable
fun FolderDetailScreen(
    folderId: Long,
    viewModel: AudiobooksViewModel,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit,
    onOpenFullPlayer: () -> Unit
) {
    val folder by viewModel.observeFolder(folderId).collectAsState(initial = null)
    val books by viewModel.observeBooksInFolder(folderId).collectAsState(initial = emptyList())
    val pendingImport by viewModel.pendingImport.collectAsState()
    val importProgress by viewModel.importProgress.collectAsState()
    val playerState by viewModel.playerController.uiState.collectAsState()

    var reorderMode by remember { mutableStateOf(false) }
    var localOrderBooks by remember(books) { mutableStateOf(books) }
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }

    var showTopMenu by remember { mutableStateOf(false) }
    var showRenameFolder by remember { mutableStateOf(false) }
    var showDeleteFolder by remember { mutableStateOf(false) }
    var renameBookTarget by remember { mutableStateOf<AudiobookWithTracks?>(null) }
    var removeBookTarget by remember { mutableStateOf<AudiobookWithTracks?>(null) }
    var tracksInspectBook by remember { mutableStateOf<AudiobookWithTracks?>(null) }
    var relinkTarget by remember { mutableStateOf<Pair<Long, Long>?>(null) } // bookId to trackId

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.prepareSafImport(folderId, uris)
        }
    }

    val relinkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val pair = relinkTarget
        relinkTarget = null
        if (uri != null && pair != null) {
            viewModel.relinkTrack(pair.first, pair.second, uri)
        }
    }

    val currentFolder = folder
    val totalDurationMs = books.sumOf { it.book.totalDurationMs }
    val resumeBook = books.firstOrNull { it.book.id == currentFolder?.lastPlayedBookId } ?: books.firstOrNull()

    Scaffold(
        containerColor = NocturneColors.Background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                containerColor = NocturneColors.PrimaryAccent,
                contentColor = NocturneColors.TextPrimary,
                shape = NocturneShapes.Pill,
                modifier = Modifier.padding(bottom = if (hasMiniPlayer) 72.dp else 8.dp),
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("Kitap Ekle", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = if (hasMiniPlayer) 180.dp else 110.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Bar (D3)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Geri",
                            tint = NocturneColors.TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentFolder?.name ?: "Klasör",
                            style = MaterialTheme.typography.headlineSmall,
                            color = NocturneColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = NocturneColors.SecondaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Klasör Koleksiyonu",
                                style = MaterialTheme.typography.labelSmall,
                                color = NocturneColors.SecondaryAccent
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showTopMenu = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Seçenekler",
                                tint = NocturneColors.TextPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false },
                            containerColor = NocturneColors.SurfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Klasörü Yeniden Adlandır", color = NocturneColors.TextPrimary) },
                                onClick = {
                                    showTopMenu = false
                                    showRenameFolder = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Klasörü Sil", color = NocturneColors.ErrorCoral) },
                                onClick = {
                                    showTopMenu = false
                                    showDeleteFolder = true
                                }
                            )
                        }
                    }
                }
            }

            // Folder Hero Summary & Independent Resume CTA (D3)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Card,
                    color = NocturneColors.Surface
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = currentFolder?.name ?: "",
                            style = MaterialTheme.typography.headlineMedium,
                            color = NocturneColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${books.size} kitap • ${TimeFormatters.formatHumanDuration(totalDurationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = NocturneColors.TextSecondary
                        )
                        if (resumeBook != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            val resumePos = if (currentFolder?.lastPlayedBookId == resumeBook.book.id) {
                                currentFolder.lastPositionMs
                            } else {
                                resumeBook.book.currentPositionMs
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(NocturneShapes.Pill)
                                    .background(NocturneColors.PrimaryAccent)
                                    .clickable {
                                        viewModel.playFolderFromResume(folderId)
                                        onOpenFullPlayer()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    tint = NocturneColors.TextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Kaldığın Yerden Dinle",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = NocturneColors.TextPrimary
                                    )
                                    Text(
                                        text = "${resumeBook.book.title} • ${TimeFormatters.formatClock(resumePos)}",
                                        style = NocturneTextStyles.CounterTabular,
                                        color = NocturneColors.TextPrimary.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = null,
                                    tint = NocturneColors.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Kitap Listesi Header + Reorder Toggle (D3)
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Kitap Listesi (${books.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = NocturneColors.TextPrimary
                    )
                    if (books.size > 1) {
                        Row(
                            modifier = Modifier
                                .clip(NocturneShapes.Pill)
                                .background(
                                    if (reorderMode) NocturneColors.PrimaryAccent else NocturneColors.Surface
                                )
                                .border(1.dp, NocturneColors.DividerSubtle, NocturneShapes.Pill)
                                .clickable { reorderMode = !reorderMode }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SwapVert,
                                contentDescription = "Sırala",
                                tint = if (reorderMode) NocturneColors.TextPrimary else NocturneColors.SecondaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (reorderMode) "Bitti" else "Sırala",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (reorderMode) NocturneColors.TextPrimary else NocturneColors.SecondaryAccent
                            )
                        }
                    }
                }
            }

            if (books.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = NocturneShapes.Card,
                        color = NocturneColors.Surface
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(
                                text = "Bu klasörde henüz kitap yok",
                                style = MaterialTheme.typography.titleMedium,
                                color = NocturneColors.TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Sağ alttaki 'Kitap Ekle' butonuyla telefonundan tek veya çok parçalı ses dosyaları seçebilirsin.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NocturneColors.TextSecondary
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(localOrderBooks, key = { _, item -> item.book.id }) { index, bookWithTracks ->
                    val isDragging = draggedIndex == index
                    val isCurrentlyPlaying = playerState.activeBookId == bookWithTracks.book.id &&
                        playerState.isPlaying

                    BookRowCard(
                        index = index,
                        totalCount = localOrderBooks.size,
                        bookWithTracks = bookWithTracks,
                        isPlaying = isCurrentlyPlaying,
                        reorderMode = reorderMode,
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragDeltaY else 0f
                            }
                            .pointerInput(localOrderBooks.size, reorderMode) {
                                if (localOrderBooks.size <= 1) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedIndex = index
                                        dragDeltaY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragDeltaY += dragAmount.y
                                        val rowHeightPx = 170f
                                        val curr = draggedIndex ?: return@detectDragGesturesAfterLongPress
                                        if (dragDeltaY > rowHeightPx && curr < localOrderBooks.lastIndex) {
                                            val mutable = localOrderBooks.toMutableList()
                                            val moved = mutable.removeAt(curr)
                                            mutable.add(curr + 1, moved)
                                            localOrderBooks = mutable
                                            draggedIndex = curr + 1
                                            dragDeltaY -= rowHeightPx
                                        } else if (dragDeltaY < -rowHeightPx && curr > 0) {
                                            val mutable = localOrderBooks.toMutableList()
                                            val moved = mutable.removeAt(curr)
                                            mutable.add(curr - 1, moved)
                                            localOrderBooks = mutable
                                            draggedIndex = curr - 1
                                            dragDeltaY += rowHeightPx
                                        }
                                    },
                                    onDragEnd = {
                                        draggedIndex = null
                                        dragDeltaY = 0f
                                        viewModel.reorderBooksInFolder(
                                            folderId,
                                            localOrderBooks.map { it.book.id }
                                        )
                                    },
                                    onDragCancel = {
                                        draggedIndex = null
                                        dragDeltaY = 0f
                                        localOrderBooks = books
                                    }
                                )
                            },
                        onPlay = {
                            viewModel.playBook(folderId, bookWithTracks.book.id)
                            onOpenFullPlayer()
                        },
                        onMoveUp = {
                            if (index > 0) {
                                val mutable = localOrderBooks.toMutableList()
                                val item = mutable.removeAt(index)
                                mutable.add(index - 1, item)
                                localOrderBooks = mutable
                                viewModel.reorderBooksInFolder(folderId, mutable.map { it.book.id })
                            }
                        },
                        onMoveDown = {
                            if (index < localOrderBooks.lastIndex) {
                                val mutable = localOrderBooks.toMutableList()
                                val item = mutable.removeAt(index)
                                mutable.add(index + 1, item)
                                localOrderBooks = mutable
                                viewModel.reorderBooksInFolder(folderId, mutable.map { it.book.id })
                            }
                        },
                        onInspectTracks = { tracksInspectBook = bookWithTracks },
                        onRename = { renameBookTarget = bookWithTracks },
                        onRemove = { removeBookTarget = bookWithTracks },
                        onRelinkFirstMissing = {
                            val missingTrack = bookWithTracks.orderedTracks.firstOrNull { !it.isAccessible }
                                ?: bookWithTracks.orderedTracks.firstOrNull()
                            if (missingTrack != null) {
                                relinkTarget = bookWithTracks.book.id to missingTrack.id
                                relinkPicker.launch(arrayOf("audio/*"))
                            }
                        },
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    pendingImport?.takeIf { it.folderId == folderId }?.let { pending ->
        AddAudiobookSheet(
            pending = pending,
            progress = importProgress,
            onDismiss = { viewModel.dismissPendingImport() },
            onCancelCopy = { viewModel.cancelActiveImport() },
            onConfirmImport = { merge, title, mode ->
                viewModel.startImport(merge, title, mode)
            }
        )
    }

    if (showRenameFolder && currentFolder != null) {
        CreateOrRenameFolderSheet(
            title = "Klasörü Yeniden Adlandır",
            initialName = currentFolder.name,
            confirmLabel = "Kaydet",
            onDismiss = { showRenameFolder = false },
            onConfirm = { newName ->
                viewModel.renameFolder(folderId, newName)
                showRenameFolder = false
            }
        )
    }

    if (showDeleteFolder && currentFolder != null) {
        AlertDialog(
            onDismissRequest = { showDeleteFolder = false },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("'${currentFolder.name}' klasörünü sil?") },
            text = { Text("Yalnızca ReadMC içindeki kayıtlar kaldırılır; telefonundaki orijinal dosyalar silinmez.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteFolder = false
                    viewModel.deleteFolder(folderId, onDeleted = onBack)
                }) {
                    Text("Klasörü Sil", color = NocturneColors.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteFolder = false }) {
                    Text("Vazgeç", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }

    renameBookTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target.book.title) }
        AlertDialog(
            onDismissRequest = { renameBookTarget = null },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            title = { Text("Kitabı Yeniden Adlandır") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 160) text = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NocturneColors.SecondaryAccent,
                        unfocusedBorderColor = NocturneColors.DividerSubtle,
                        focusedTextColor = NocturneColors.TextPrimary,
                        unfocusedTextColor = NocturneColors.TextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) viewModel.renameBook(target.book.id, text)
                    renameBookTarget = null
                }) {
                    Text("Kaydet", color = NocturneColors.SecondaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameBookTarget = null }) {
                    Text("Vazgeç", color = NocturneColors.TextSecondary)
                }
            }
        )
    }

    removeBookTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeBookTarget = null },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("'${target.book.title}' kaldırılsın mı?") },
            text = { Text("Kitap yalnızca ReadMC listesinden çıkarılır. Orijinal ses dosyan telefonundan silinmez.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeBookFromLibrary(target.book.id)
                    removeBookTarget = null
                }) {
                    Text("Listeden Kaldır", color = NocturneColors.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { removeBookTarget = null }) {
                    Text("Vazgeç", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }

    tracksInspectBook?.let { target ->
        AlertDialog(
            onDismissRequest = { tracksInspectBook = null },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("${target.book.title} — Parçalar (${target.tracks.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    target.orderedTracks.forEachIndexed { idx, track ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${track.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (track.isAccessible) NocturneColors.TextPrimary else NocturneColors.ErrorCoral,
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
                }
            },
            confirmButton = {
                TextButton(onClick = { tracksInspectBook = null }) {
                    Text("Kapat", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }
}

@Composable
private fun BookRowCard(
    index: Int,
    totalCount: Int,
    bookWithTracks: AudiobookWithTracks,
    isPlaying: Boolean,
    reorderMode: Boolean,
    modifier: Modifier = Modifier,
    viewModel: AudiobooksViewModel,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onInspectTracks: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onRelinkFirstMissing: () -> Unit
) {
    val book = bookWithTracks.book
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay),
        shape = NocturneShapes.Card,
        color = if (isPlaying) NocturneColors.SurfaceContainerHighest else NocturneColors.Surface
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.DragHandle,
                    contentDescription = "Basılı tutup sürükle",
                    tint = NocturneColors.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                CoverArtwork(
                    coverCache = viewModel.coverCache,
                    coverCacheKey = book.coverCacheKey,
                    contentDescription = book.title,
                    modifier = Modifier.size(48.dp),
                    shape = NocturneShapes.MiniCover
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (book.isCompleted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Tamamlandı",
                                tint = NocturneColors.SecondaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = "${index + 1}. ${book.title}",
                            style = MaterialTheme.typography.titleMedium,
                            color = NocturneColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    val trackInfo = if (bookWithTracks.tracks.size > 1) {
                        "${bookWithTracks.tracks.size} parça • "
                    } else ""
                    val posInfo = if (book.currentPositionMs > 0L) {
                        " • Kaldığın yer ${TimeFormatters.formatClock(book.currentPositionMs)}"
                    } else ""
                    Text(
                        text = "$trackInfo${TimeFormatters.formatHumanDuration(book.totalDurationMs)}$posInfo",
                        style = MaterialTheme.typography.bodySmall,
                        color = NocturneColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (reorderMode) {
                    IconButton(onClick = onMoveUp, enabled = index > 0) {
                        Icon(
                            imageVector = Icons.Outlined.ArrowUpward,
                            contentDescription = "Yukarı taşı",
                            tint = if (index > 0) NocturneColors.SecondaryAccent else NocturneColors.TextMuted
                        )
                    }
                    IconButton(onClick = onMoveDown, enabled = index < totalCount - 1) {
                        Icon(
                            imageVector = Icons.Outlined.ArrowDownward,
                            contentDescription = "Aşağı taşı",
                            tint = if (index < totalCount - 1) NocturneColors.SecondaryAccent else NocturneColors.TextMuted
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(NocturneShapes.Pill)
                            .background(NocturneColors.PrimaryAccent)
                            .clickable(onClick = onPlay),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Oynat",
                            tint = NocturneColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Kitap seçenekleri",
                                tint = NocturneColors.TextSecondary
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = NocturneColors.SurfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Parçaları Gör (${bookWithTracks.tracks.size})", color = NocturneColors.TextPrimary) },
                                onClick = {
                                    menuExpanded = false
                                    onInspectTracks()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Yeniden Adlandır", color = NocturneColors.TextPrimary) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Listeden Kaldır", color = NocturneColors.ErrorCoral) },
                                onClick = {
                                    menuExpanded = false
                                    onRemove()
                                }
                            )
                        }
                    }
                }
            }

            if (book.isMissingFile) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(NocturneShapes.Badge)
                        .background(NocturneColors.ErrorContainerBg)
                        .border(1.dp, NocturneColors.ErrorCoral, NocturneShapes.Badge)
                        .clickable(onClick = onRelinkFirstMissing)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = NocturneColors.ErrorCoral,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Dosyaya erişilemiyor",
                            style = MaterialTheme.typography.labelSmall,
                            color = NocturneColors.ErrorCoral
                        )
                    }
                    Text(
                        text = "Yeniden Bağla",
                        style = MaterialTheme.typography.labelSmall,
                        color = NocturneColors.TextPrimary
                    )
                }
            }
        }
    }
}
