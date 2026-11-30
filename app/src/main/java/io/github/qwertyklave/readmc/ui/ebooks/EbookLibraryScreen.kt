package io.github.qwertyklave.readmc.ui.ebooks

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.ViewModule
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
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import io.github.qwertyklave.readmc.ui.components.CoverArtwork

/**
 * D8 — E-Book Library Screen (flat independent list, EPUB/PDF/TXT via SAF).
 */
@Composable
fun EbookLibraryScreen(
    viewModel: EbooksViewModel,
    hasMiniPlayer: Boolean,
    onOpenReader: (Long) -> Unit
) {
    val ebooks by viewModel.ebooks.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val isGrid by viewModel.isGridView.collectAsState()

    var removeTarget by remember { mutableStateOf<EbookEntity?>(null) }
    var relinkTargetId by remember { mutableStateOf<Long?>(null) }

    val ebookPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importEbooks(uris)
        }
    }

    val relinkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val id = relinkTargetId
        relinkTargetId = null
        if (uri != null && id != null) {
            viewModel.relinkEbook(id, uri)
        }
    }

    val continueBook = ebooks.firstOrNull { it.lastReadAt != null }
    val bottomPadding = if (hasMiniPlayer) 144.dp else 96.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneColors.Background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "E-Kitap",
                    style = MaterialTheme.typography.headlineMedium,
                    color = NocturneColors.TextPrimary
                )
                IconButton(onClick = { viewModel.toggleGridView() }) {
                    Icon(
                        imageVector = if (isGrid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.ViewModule,
                        contentDescription = "Görünüm değiştir",
                        tint = NocturneColors.SecondaryAccent
                    )
                }
            }
        }

        // Sort Chips (D8)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EbookSortOption.entries) { opt ->
                    val selected = opt == sortOption
                    Row(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(if (selected) NocturneColors.PrimaryAccent else NocturneColors.Surface)
                            .border(
                                1.dp,
                                if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                                NocturneShapes.Pill
                            )
                            .clickable { viewModel.setSortOption(opt) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = opt.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) NocturneColors.TextPrimary else NocturneColors.SecondaryAccent
                        )
                    }
                }
            }
        }

        if (continueBook != null) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenReader(continueBook.id) },
                    shape = NocturneShapes.Card,
                    color = NocturneColors.Surface
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArtwork(
                            coverCache = viewModel.coverCache,
                            coverCacheKey = continueBook.coverCacheKey,
                            contentDescription = continueBook.title,
                            modifier = Modifier
                                .width(64.dp)
                                .aspectRatio(0.67f),
                            shape = NocturneShapes.Cover,
                            fallbackIcon = Icons.AutoMirrored.Outlined.MenuBook
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = continueBook.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = NocturneColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${continueBook.format} • %${continueBook.progressPercent.toInt()}",
                                style = NocturneTextStyles.CounterTabular,
                                color = NocturneColors.SecondaryAccent
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { onOpenReader(continueBook.id) },
                                shape = NocturneShapes.Pill,
                                colors = ButtonDefaults.buttonColors(containerColor = NocturneColors.PrimaryAccent)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Okumaya Devam Et", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tüm E-Kitaplar (${ebooks.size})",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NocturneColors.TextPrimary
                )
            }
        }

        if (ebooks.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Card,
                    color = NocturneColors.Surface
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "E-kitap kitaplığınız boş",
                            style = MaterialTheme.typography.titleMedium,
                            color = NocturneColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "EPUB, PDF veya TXT dosyalarınızı aşağıdan seçerek ekleyebilirsiniz.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NocturneColors.TextSecondary
                        )
                    }
                }
            }
        } else if (isGrid) {
            val rows = ebooks.chunked(2)
            items(rows) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { book ->
                        Box(modifier = Modifier.weight(1f)) {
                            EbookGridCard(
                                book = book,
                                viewModel = viewModel,
                                onOpen = { onOpenReader(book.id) },
                                onRemove = { removeTarget = book },
                                onRelink = {
                                    relinkTargetId = book.id
                                    relinkPicker.launch(arrayOf("application/epub+zip", "application/pdf", "text/plain", "*/*"))
                                }
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(ebooks, key = { it.id }) { book ->
                EbookListCard(
                    book = book,
                    viewModel = viewModel,
                    onOpen = { onOpenReader(book.id) },
                    onRemove = { removeTarget = book },
                    onRelink = {
                        relinkTargetId = book.id
                        relinkPicker.launch(arrayOf("application/epub+zip", "application/pdf", "text/plain", "*/*"))
                    }
                )
            }
        }

        item {
            Button(
                onClick = {
                    ebookPicker.launch(
                        arrayOf("application/epub+zip", "application/pdf", "text/plain")
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = NocturneShapes.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NocturneColors.PrimaryAccent,
                    contentColor = NocturneColors.TextPrimary
                )
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Kitap Ekle (EPUB, PDF, TXT)", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("'${target.title}' kaldırılsın mı?") },
            text = { Text("Yalnızca ReadMC listesinden kaldırılır; orijinal dosyanız telefonunuzdan silinmez.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeEbook(target.id)
                    removeTarget = null
                }) {
                    Text("Kaldır", color = NocturneColors.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) {
                    Text("Vazgeç", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }
}

@Composable
private fun EbookGridCard(
    book: EbookEntity,
    viewModel: EbooksViewModel,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onRelink: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = NocturneShapes.Card,
        color = NocturneColors.Surface
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                CoverArtwork(
                    coverCache = viewModel.coverCache,
                    coverCacheKey = book.coverCacheKey,
                    contentDescription = book.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.67f),
                    shape = NocturneShapes.Cover,
                    fallbackIcon = Icons.AutoMirrored.Outlined.MenuBook,
                    iconSize = 36.dp
                )
                Icon(
                    imageVector = Icons.Outlined.OfflinePin,
                    contentDescription = null,
                    tint = NocturneColors.SecondaryAccent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NocturneColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Seçenekler",
                            tint = NocturneColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = NocturneColors.SurfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            text = { Text("Yeniden Bağla", color = NocturneColors.TextPrimary) },
                            onClick = {
                                menuOpen = false
                                onRelink()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Listeden Kaldır", color = NocturneColors.ErrorCoral) },
                            onClick = {
                                menuOpen = false
                                onRemove()
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${book.format} • %${book.progressPercent.toInt()}",
                style = NocturneTextStyles.CounterTabular,
                color = NocturneColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (book.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(NocturneShapes.Pill),
                color = NocturneColors.PrimaryAccent,
                trackColor = NocturneColors.SeekTrackInactive
            )
            if (book.isMissingFile) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Dosya bulunamadı • Bağla",
                    style = MaterialTheme.typography.labelSmall,
                    color = NocturneColors.ErrorCoral,
                    modifier = Modifier.clickable(onClick = onRelink)
                )
            }
        }
    }
}

@Composable
private fun EbookListCard(
    book: EbookEntity,
    viewModel: EbooksViewModel,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onRelink: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = NocturneShapes.Card,
        color = NocturneColors.Surface
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArtwork(
                coverCache = viewModel.coverCache,
                coverCacheKey = book.coverCacheKey,
                contentDescription = book.title,
                modifier = Modifier.size(52.dp),
                shape = NocturneShapes.MiniCover,
                fallbackIcon = Icons.AutoMirrored.Outlined.MenuBook
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NocturneColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.format} • %${book.progressPercent.toInt()}",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.TextSecondary
                )
                if (book.isMissingFile) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(onClick = onRelink)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = NocturneColors.ErrorCoral, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Dosyaya erişilemiyor — Yeniden Bağla", style = MaterialTheme.typography.labelSmall, color = NocturneColors.ErrorCoral)
                    }
                }
            }
            TextButton(onClick = onRemove) {
                Text("Kaldır", color = NocturneColors.ErrorCoral)
            }
        }
    }
}
