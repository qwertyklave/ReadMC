package io.github.qwertyklave.readmc.ui.audiobooks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import io.github.qwertyklave.readmc.data.db.dao.FolderSummaryRow
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.ui.components.CoverArtwork
import io.github.qwertyklave.readmc.ui.components.TimeFormatters

/**
 * D1 — Audiobook Library Home Screen (Stitch Nocturne Audio & Reader).
 * Preserves the strict Folder -> Book -> Track hierarchy:
 * Home screen lists ONLY logical folders + optional last-played resume card.
 */
@Composable
fun AudiobooksHomeScreen(
    viewModel: AudiobooksViewModel,
    hasMiniPlayer: Boolean,
    onOpenFolder: (Long) -> Unit
) {
    val folders by viewModel.folders.collectAsState()
    val recentBook by viewModel.mostRecentlyPlayedBook.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()

    var showSearchBar by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FolderSummaryRow?>(null) }
    var deleteTarget by remember { mutableStateOf<FolderSummaryRow?>(null) }

    val bottomListPadding = if (hasMiniPlayer) 144.dp else 96.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneColors.Background),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomListPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Header (D1)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(NocturneShapes.Badge)
                            .background(NocturneColors.Surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Headphones,
                            contentDescription = null,
                            tint = NocturneColors.SecondaryAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Sesli Kitap",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NocturneColors.TextPrimary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(NocturneColors.Surface)
                            .border(1.dp, NocturneColors.DividerSubtle, NocturneShapes.Pill)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = "Çevrimdışı",
                            tint = NocturneColors.SecondaryAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Yerel",
                            style = MaterialTheme.typography.labelSmall,
                            color = NocturneColors.SecondaryAccent
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(onClick = {
                        showSearchBar = !showSearchBar
                        if (!showSearchBar) viewModel.setSearchQuery("")
                    }) {
                        Icon(
                            imageVector = if (showSearchBar) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = "Ara",
                            tint = NocturneColors.TextPrimary
                        )
                    }
                }
            }
        }

        if (showSearchBar) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    singleLine = true,
                    placeholder = { Text("Klasör veya son dinlenen kitap ara...") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Pill,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NocturneColors.SecondaryAccent,
                        unfocusedBorderColor = NocturneColors.DividerSubtle,
                        focusedTextColor = NocturneColors.TextPrimary,
                        unfocusedTextColor = NocturneColors.TextPrimary
                    )
                )
            }
        }

        // Conditional Resume Hero Card (ONLY when an actual book has been played)
        val activeRecent = recentBook
        if (activeRecent != null && searchQuery.isBlank()) {
            item {
                ResumeHeroCard(
                    book = activeRecent,
                    viewModel = viewModel,
                    onPlay = { viewModel.playBook(activeRecent.folderId, activeRecent.id) },
                    onOpenFolder = { onOpenFolder(activeRecent.folderId) }
                )
            }
        }

        // Klasörlerim Section Header + Sort
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Klasörlerim",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NocturneColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "(${folders.size} Klasör)",
                        style = MaterialTheme.typography.bodySmall,
                        color = NocturneColors.TextSecondary
                    )
                }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(NocturneColors.Surface)
                            .border(1.dp, NocturneColors.DividerSubtle, NocturneShapes.Pill)
                            .clickable { showSortMenu = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sortOption.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = NocturneColors.SecondaryAccent
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Sırala",
                            tint = NocturneColors.SecondaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        containerColor = NocturneColors.SurfaceContainerHigh
                    ) {
                        FolderSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        option.label,
                                        color = if (option == sortOption) NocturneColors.SecondaryAccent else NocturneColors.TextPrimary
                                    )
                                },
                                onClick = {
                                    viewModel.setSortOption(option)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        if (folders.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Card,
                    color = NocturneColors.Surface
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = NocturneColors.SecondaryAccent,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isBlank()) "Henüz klasör oluşturulmadı" else "Eşleşen klasör bulunamadı",
                            style = MaterialTheme.typography.titleMedium,
                            color = NocturneColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Sesli kitapların düzenli ve kaldığı yerlerin bağımsız kalması için önce bir klasör oluşturun, ardından içine kitap ekleyin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NocturneColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(folders, key = { it.id }) { folder ->
                FolderCard(
                    folder = folder,
                    onClick = { onOpenFolder(folder.id) },
                    onResumeFolder = { viewModel.playFolderFromResume(folder.id) },
                    onRename = { renameTarget = folder },
                    onDelete = { deleteTarget = folder }
                )
            }
        }

        // + Yeni Klasör CTA (D1)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = { showCreateFolder = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = NocturneShapes.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NocturneColors.PrimaryAccent,
                    contentColor = NocturneColors.TextPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "+ Yeni Klasör",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }

    if (showCreateFolder) {
        CreateOrRenameFolderSheet(
            title = "Yeni Klasör Oluştur",
            confirmLabel = "Oluştur",
            onDismiss = { showCreateFolder = false },
            onConfirm = { newName ->
                viewModel.createFolder(newName) { createdId ->
                    showCreateFolder = false
                    onOpenFolder(createdId)
                }
            }
        )
    }

    renameTarget?.let { target ->
        CreateOrRenameFolderSheet(
            title = "Klasörü Yeniden Adlandır",
            initialName = target.name,
            confirmLabel = "Kaydet",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                viewModel.renameFolder(target.id, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("'${target.name}' klasörünü sil?") },
            text = {
                Text("Bu işlem yalnızca ReadMC içindeki klasör ve dinleme kayıtlarını kaldırır. Telefonunuzdaki orijinal ses dosyaları silinmez.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteFolder(target.id)
                    deleteTarget = null
                }) {
                    Text("Klasörü Sil", color = NocturneColors.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Vazgeç", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }
}

@Composable
private fun ResumeHeroCard(
    book: AudiobookEntity,
    viewModel: AudiobooksViewModel,
    onPlay: () -> Unit,
    onOpenFolder: () -> Unit
) {
    val progressPct = if (book.totalDurationMs > 0L) {
        ((book.currentPositionMs.toFloat() / book.totalDurationMs.toFloat()) * 100f).coerceIn(0f, 100f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenFolder),
        shape = NocturneShapes.Card,
        color = NocturneColors.Surface
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.OfflinePin,
                        contentDescription = null,
                        tint = NocturneColors.SecondaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Kaldığın Yerden Devam Et",
                        style = MaterialTheme.typography.labelMedium,
                        color = NocturneColors.SecondaryAccent
                    )
                }
                Text(
                    text = "%${progressPct.toInt()}",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.SecondaryAccent
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtwork(
                    coverCache = viewModel.coverCache,
                    coverCacheKey = book.coverCacheKey,
                    contentDescription = book.title,
                    modifier = Modifier.size(64.dp),
                    shape = NocturneShapes.Cover
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = NocturneColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Konum: ${TimeFormatters.formatClock(book.currentPositionMs)}",
                        style = NocturneTextStyles.CounterTabular,
                        color = NocturneColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(NocturneShapes.Pill)
                        .background(NocturneColors.PrimaryAccent)
                        .clickable(onClick = onPlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Oynat",
                        tint = NocturneColors.TextPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: FolderSummaryRow,
    onClick: () -> Unit,
    onResumeFolder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val completionFraction = if (folder.bookCount > 0) {
        (folder.completedCount.toFloat() / folder.bookCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = NocturneShapes.Card,
        color = NocturneColors.Surface
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(NocturneShapes.Cover)
                        .background(NocturneColors.SurfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = NocturneColors.SecondaryAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = NocturneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${folder.completedCount}/${folder.bookCount} kitap bitti • ${TimeFormatters.formatHumanDuration(folder.totalDurationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = NocturneColors.TextSecondary
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Klasör seçenekleri",
                            tint = NocturneColors.TextSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = NocturneColors.SurfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            text = { Text("Yeniden Adlandır", color = NocturneColors.TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Klasörü Sil", color = NocturneColors.ErrorCoral) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Klasörü aç",
                    tint = NocturneColors.SecondaryAccent
                )
            }

            if (folder.bookCount > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { completionFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(NocturneShapes.Pill),
                    color = NocturneColors.PrimaryAccent,
                    trackColor = NocturneColors.SeekTrackInactive
                )
            }

            if (folder.lastPlayedBookId != null && folder.lastPlayedBookTitle != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(NocturneShapes.Cover)
                        .background(NocturneColors.SurfaceContainerHigh)
                        .clickable(onClick = onResumeFolder)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bookmark,
                        contentDescription = null,
                        tint = NocturneColors.SecondaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${folder.lastPlayedBookTitle} • ${TimeFormatters.formatClock(folder.lastPositionMs)}",
                        style = NocturneTextStyles.CounterTabular,
                        color = NocturneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Klasörden devam et",
                        tint = NocturneColors.SecondaryAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (folder.hasMissingFiles) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(NocturneShapes.Badge)
                        .background(NocturneColors.ErrorContainerBg)
                        .border(1.dp, NocturneColors.ErrorCoral, NocturneShapes.Badge)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = NocturneColors.ErrorCoral,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Klasörde erişilemeyen dosya var",
                        style = MaterialTheme.typography.labelSmall,
                        color = NocturneColors.ErrorCoral
                    )
                }
            }
        }
    }
}
