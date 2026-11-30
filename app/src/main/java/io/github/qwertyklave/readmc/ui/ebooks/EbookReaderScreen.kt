package io.github.qwertyklave.readmc.ui.ebooks

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Toc
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qwertyklave.readmc.core.designsystem.InterFontFamily
import io.github.qwertyklave.readmc.core.designsystem.MerriweatherFontFamily
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import io.github.qwertyklave.readmc.data.db.entity.EbookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookFormat
import io.github.qwertyklave.readmc.data.preferences.ReaderFontType
import io.github.qwertyklave.readmc.data.preferences.ReaderThemeMode
import io.github.qwertyklave.readmc.data.preferences.UserPreferences
import io.github.qwertyklave.readmc.reader.epub.EpubComposeParser
import io.github.qwertyklave.readmc.reader.epub.EpubSecurityParser
import io.github.qwertyklave.readmc.reader.pdf.SafePdfReader
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged

private val TopBarHeight = 56.dp
private val BottomBarHeight = 52.dp

/**
 * D9 — 100% Native Jetpack Compose E-Book Reader Screen supporting EPUB, PDF, and TXT.
 * Eliminates any browser component completely and keeps top/bottom bars non-overlapping with centered pages.
 */
@Composable
fun EbookReaderScreen(
    ebookId: Long,
    viewModel: EbooksViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val sessionState by viewModel.readerSession.collectAsState()
    val prefs by viewModel.userPreferences.collectAsState()
    val bookmarks by viewModel.observeBookmarks(ebookId).collectAsState(initial = emptyList())

    var showBars by remember { mutableStateOf(true) }
    var showAaSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }

    LaunchedEffect(ebookId) {
        viewModel.openReaderSession(ebookId)
    }

    val exitReader: () -> Unit = {
        viewModel.closeReaderSession()
        onBack()
    }

    // Intercept hardware/gesture Back so it exits ONLY the reader back to E-Kitap tab.
    BackHandler(onBack = exitReader)

    // Apply user brightness preference safely while reader is active; restore on exit.
    DisposableEffect(prefs.readerBrightness) {
        val window = (context as? Activity)?.window
        val origBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (window != null && prefs.readerBrightness >= 0f) {
            val lp = window.attributes
            lp.screenBrightness = prefs.readerBrightness.coerceIn(0.05f, 1f)
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = origBrightness
                window.attributes = lp
            }
        }
    }

    val session = sessionState?.takeIf { it.ebookId == ebookId }
    val isLoading = session?.isLoading != false
    val loadError = session?.errorMessage
    val currentUnit = session?.currentUnit ?: 0
    val totalUnits = (session?.totalUnits ?: 1).coerceAtLeast(1)

    val (bgColor, fgColor) = when (prefs.readerTheme) {
        ReaderThemeMode.WHITE -> NocturneColors.ReaderWhiteBg to NocturneColors.ReaderWhiteText
        ReaderThemeMode.SEPIA -> NocturneColors.ReaderSepiaBg to NocturneColors.ReaderSepiaText
        ReaderThemeMode.BLACK -> NocturneColors.ReaderBlackBg to NocturneColors.ReaderBlackText
        ReaderThemeMode.NIGHT_GREEN -> NocturneColors.ReaderNightGreenBg to NocturneColors.ReaderNightGreenText
    }

    val topInset by animateDpAsState(
        targetValue = if (showBars) TopBarHeight else 8.dp,
        label = "readerTopInset"
    )
    val bottomInset by animateDpAsState(
        targetValue = if (showBars) BottomBarHeight else 8.dp,
        label = "readerBottomInset"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Reading Viewport
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = NocturneColors.PrimaryAccent
                    )
                }
                loadError != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clickable { showBars = !showBars }
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Bu dosya okunamadı",
                            style = MaterialTheme.typography.headlineSmall,
                            color = NocturneColors.ErrorCoral
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = loadError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                session?.format == EbookFormat.EPUB && session.parsedEpub != null -> {
                    ComposeEpubReaderContent(
                        parsed = session.parsedEpub,
                        currentChapter = currentUnit,
                        prefs = prefs,
                        bgColor = bgColor,
                        fgColor = fgColor,
                        topInset = topInset,
                        bottomInset = bottomInset,
                        onChapterChanged = { unit -> viewModel.setReaderUnit(ebookId, unit) },
                        onToggleBars = { showBars = !showBars }
                    )
                }
                session?.format == EbookFormat.PDF && session.pdfReader != null -> {
                    PdfReaderContent(
                        reader = session.pdfReader,
                        currentPage = currentUnit,
                        continuousScroll = prefs.readerContinuousScroll,
                        topInset = topInset,
                        bottomInset = bottomInset,
                        onPageChanged = { page -> viewModel.setReaderUnit(ebookId, page) },
                        onToggleBars = { showBars = !showBars }
                    )
                }
                session?.format == EbookFormat.TXT -> {
                    TxtReaderContent(
                        pages = session.txtPages,
                        currentPage = currentUnit,
                        prefs = prefs,
                        bgColor = bgColor,
                        fgColor = fgColor,
                        topInset = topInset,
                        bottomInset = bottomInset,
                        onPageChanged = { page -> viewModel.setReaderUnit(ebookId, page) },
                        onToggleBars = { showBars = !showBars }
                    )
                }
            }
        }

        // Top Reader Bar (tap-toggled, never overlaps viewport content when topInset is applied)
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TopBarHeight)
                    .background(NocturneColors.Surface)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = exitReader) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Geri",
                        tint = NocturneColors.TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session?.title ?: "Okuyucu",
                        style = MaterialTheme.typography.titleMedium,
                        color = NocturneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${currentUnit + 1} / $totalUnits",
                        style = NocturneTextStyles.CounterTabular,
                        color = NocturneColors.SecondaryAccent,
                        modifier = Modifier.clickable { showGoToPageDialog = true }
                    )
                }
                IconButton(onClick = {
                    viewModel.addBookmark(ebookId, currentUnit, 0, "Sayfa / Bölüm ${currentUnit + 1}")
                }) {
                    Icon(
                        Icons.Outlined.BookmarkAdd,
                        contentDescription = "Yer imi",
                        tint = NocturneColors.SecondaryAccent
                    )
                }
                IconButton(onClick = { showTocSheet = true }) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Toc,
                        contentDescription = "İçindekiler",
                        tint = NocturneColors.SecondaryAccent
                    )
                }
                IconButton(onClick = { showAaSheet = true }) {
                    Icon(
                        Icons.Outlined.FormatSize,
                        contentDescription = "Okuma Seçenekleri",
                        tint = NocturneColors.SecondaryAccent
                    )
                }
            }
        }

        // Bottom Reader Pager (tap-toggled)
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BottomBarHeight)
                    .background(NocturneColors.Surface)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.setReaderUnit(ebookId, currentUnit - 1) },
                    enabled = currentUnit > 0
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Önceki",
                        tint = if (currentUnit > 0) NocturneColors.TextPrimary else NocturneColors.TextMuted
                    )
                }
                Text(
                    text = "Git: ${currentUnit + 1} / $totalUnits",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.SecondaryAccent,
                    modifier = Modifier
                        .clip(NocturneShapes.Pill)
                        .clickable { showGoToPageDialog = true }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
                IconButton(
                    onClick = { viewModel.setReaderUnit(ebookId, currentUnit + 1) },
                    enabled = currentUnit < totalUnits - 1
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = "Sonraki",
                        tint = if (currentUnit < totalUnits - 1) NocturneColors.TextPrimary else NocturneColors.TextMuted
                    )
                }
            }
        }
    }

    if (showAaSheet) {
        ReaderOptionsSheet(
            prefs = prefs,
            onSelectTheme = { viewModel.setReaderTheme(it) },
            onSelectFont = { viewModel.setReaderFontType(it) },
            onFontSizeChange = { viewModel.setReaderFontSize(it) },
            onLineHeightChange = { viewModel.setReaderLineHeight(it) },
            onMarginChange = { viewModel.setReaderMargin(it) },
            onBrightnessChange = { viewModel.setReaderBrightness(it) },
            onContinuousScrollChange = { viewModel.setReaderContinuousScroll(it) },
            onDismiss = { showAaSheet = false }
        )
    }

    if (showTocSheet) {
        val tocItems = session?.parsedEpub?.toc ?: (0 until totalUnits).map {
            EpubSecurityParser.TocItem("Sayfa ${it + 1}", it)
        }
        TocAndBookmarksSheet(
            toc = tocItems,
            bookmarks = bookmarks,
            onJump = { unit ->
                viewModel.setReaderUnit(ebookId, unit)
                showTocSheet = false
            },
            onDeleteBookmark = { viewModel.deleteBookmark(it) },
            onDismiss = { showTocSheet = false }
        )
    }

    if (showGoToPageDialog) {
        var pageInput by remember(currentUnit) { mutableStateOf((currentUnit + 1).toString()) }
        AlertDialog(
            onDismissRequest = { showGoToPageDialog = false },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            title = { Text("Sayfaya / Bölüme Git (1–$totalUnits)") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { pageInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = (pageInput.toIntOrNull() ?: (currentUnit + 1)) - 1
                    viewModel.setReaderUnit(ebookId, target)
                    showGoToPageDialog = false
                }) {
                    Text("Git", color = NocturneColors.SecondaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoToPageDialog = false }) {
                    Text("Vazgeç", color = NocturneColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ComposeEpubReaderContent(
    parsed: EpubSecurityParser.ParsedEbook,
    currentChapter: Int,
    prefs: UserPreferences,
    bgColor: Color,
    fgColor: Color,
    topInset: Dp,
    bottomInset: Dp,
    onChapterChanged: (Int) -> Unit,
    onToggleBars: () -> Unit
) {
    val chapterCount = parsed.spinePaths.size.coerceAtLeast(1)
    var pinchScale by remember { mutableFloatStateOf(1f) }
    val family = if (prefs.readerFontType == ReaderFontType.SANS) InterFontFamily else MerriweatherFontFamily
    val effectiveSizeSp = (prefs.readerFontSizeSp * pinchScale).coerceIn(12f, 42f)
    val baseBodyStyle = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = family,
        fontSize = effectiveSizeSp.sp,
        lineHeight = (effectiveSizeSp * prefs.readerLineHeightMultiplier).sp,
        color = fgColor
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onToggleBars() })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            pinchScale = (pinchScale * zoom).coerceIn(0.75f, 2.5f)
                            event.changes.forEach { it.consume() }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
    ) {
        if (prefs.readerContinuousScroll) {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = currentChapter.coerceIn(0, chapterCount - 1)
            )
            var lastReportedChapter by remember { mutableIntStateOf(currentChapter) }

            LaunchedEffect(currentChapter) {
                val safe = currentChapter.coerceIn(0, chapterCount - 1)
                if (safe != lastReportedChapter) {
                    lastReportedChapter = safe
                    listState.scrollToItem(safe)
                }
            }
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }
                    .distinctUntilChanged()
                    .collect { idx ->
                        lastReportedChapter = idx
                        onChapterChanged(idx)
                    }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = topInset + 12.dp,
                    bottom = bottomInset + 16.dp,
                    start = prefs.readerMarginDp.dp,
                    end = prefs.readerMarginDp.dp
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                itemsIndexed(parsed.spinePaths) { idx, _ ->
                    val blocks = remember(parsed, idx) {
                        EpubComposeParser.parseChapterBlocks(parsed, idx)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        blocks.forEach { block ->
                            EpubBlockView(
                                block = block,
                                entries = parsed.entries,
                                bodyStyle = baseBodyStyle,
                                baseFontSizeSp = effectiveSizeSp,
                                accentColor = NocturneColors.PrimaryAccent,
                                dividerColor = fgColor.copy(alpha = 0.2f),
                                isCoverOnly = false
                            )
                        }
                        if (idx < chapterCount - 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = fgColor.copy(alpha = 0.18f))
                        }
                    }
                }
            }
        } else {
            val pagerState = rememberPagerState(
                initialPage = currentChapter.coerceIn(0, chapterCount - 1),
                pageCount = { chapterCount }
            )
            var lastReportedChapter by remember { mutableIntStateOf(pagerState.settledPage) }

            LaunchedEffect(currentChapter) {
                val safe = currentChapter.coerceIn(0, chapterCount - 1)
                if (safe != lastReportedChapter && safe != pagerState.settledPage) {
                    lastReportedChapter = safe
                    pagerState.scrollToPage(safe)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { page ->
                        lastReportedChapter = page
                        onChapterChanged(page)
                    }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { chapterIdx ->
                val blocks = remember(parsed, chapterIdx) {
                    EpubComposeParser.parseChapterBlocks(parsed, chapterIdx)
                }
                if (blocks.size == 1 && blocks[0] is EpubComposeParser.EpubRenderBlock.Image) {
                    val imgBlock = blocks[0] as EpubComposeParser.EpubRenderBlock.Image
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = topInset + 8.dp,
                                bottom = bottomInset + 8.dp,
                                start = prefs.readerMarginDp.dp,
                                end = prefs.readerMarginDp.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        EpubBlockImage(
                            entries = parsed.entries,
                            entryPath = imgBlock.entryPath,
                            altText = imgBlock.altText,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = topInset + 12.dp,
                            bottom = bottomInset + 16.dp,
                            start = prefs.readerMarginDp.dp,
                            end = prefs.readerMarginDp.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                    ) {
                        if (blocks.isEmpty()) {
                            item {
                                Text(
                                    text = "Bu bölümde görüntülenecek içerik yok.",
                                    style = baseBodyStyle,
                                    color = fgColor.copy(alpha = 0.7f),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            itemsIndexed(blocks) { _, block ->
                                EpubBlockView(
                                    block = block,
                                    entries = parsed.entries,
                                    bodyStyle = baseBodyStyle,
                                    baseFontSizeSp = effectiveSizeSp,
                                    accentColor = NocturneColors.PrimaryAccent,
                                    dividerColor = fgColor.copy(alpha = 0.2f),
                                    isCoverOnly = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpubBlockView(
    block: EpubComposeParser.EpubRenderBlock,
    entries: Map<String, ByteArray>,
    bodyStyle: androidx.compose.ui.text.TextStyle,
    baseFontSizeSp: Float,
    accentColor: Color,
    dividerColor: Color,
    isCoverOnly: Boolean
) {
    when (block) {
        is EpubComposeParser.EpubRenderBlock.Heading -> {
            val scale = when (block.level) {
                1 -> 1.48f
                2 -> 1.32f
                3 -> 1.18f
                else -> 1.08f
            }
            Text(
                text = block.text,
                style = bodyStyle.copy(
                    fontSize = (baseFontSizeSp * scale).sp,
                    lineHeight = (baseFontSizeSp * scale * 1.25f).sp,
                    fontWeight = FontWeight.Bold
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
            )
        }
        is EpubComposeParser.EpubRenderBlock.Paragraph -> {
            Text(
                text = block.text,
                style = bodyStyle,
                textAlign = if (block.isCentered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
        is EpubComposeParser.EpubRenderBlock.Quote -> {
            Text(
                text = block.text,
                style = bodyStyle.copy(
                    fontStyle = FontStyle.Italic,
                    color = bodyStyle.color.copy(alpha = 0.88f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .drawBehind {
                        drawLine(
                            color = accentColor,
                            start = Offset(0f, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = 3.dp.toPx()
                        )
                    }
                    .padding(start = 14.dp)
            )
        }
        is EpubComposeParser.EpubRenderBlock.ListItem -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = block.marker, style = bodyStyle)
                Text(text = block.text, style = bodyStyle, modifier = Modifier.weight(1f))
            }
        }
        is EpubComposeParser.EpubRenderBlock.Image -> {
            EpubBlockImage(
                entries = entries,
                entryPath = block.entryPath,
                altText = block.altText,
                contentScale = if (isCoverOnly) ContentScale.Fit else ContentScale.FillWidth,
                modifier = if (isCoverOnly) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
            )
        }
        EpubComposeParser.EpubRenderBlock.Divider -> {
            HorizontalDivider(
                color = dividerColor,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun EpubBlockImage(
    entries: Map<String, ByteArray>,
    entryPath: String,
    altText: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(entryPath) { mutableStateOf<Bitmap?>(null) }
    var attempted by remember(entryPath) { mutableStateOf(false) }

    LaunchedEffect(entryPath) {
        bitmap = EpubComposeParser.decodeArchiveImage(entries, entryPath)
        attempted = true
    }

    val bmp = bitmap
    if (bmp != null && !bmp.isRecycled) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = altText ?: "Kitap görseli",
            contentScale = contentScale,
            modifier = modifier.clip(NocturneShapes.Cover)
        )
    } else if (!attempted) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = NocturneColors.PrimaryAccent)
        }
    }
}

@Composable
private fun PdfReaderContent(
    reader: SafePdfReader,
    currentPage: Int,
    continuousScroll: Boolean,
    topInset: Dp,
    bottomInset: Dp,
    onPageChanged: (Int) -> Unit,
    onToggleBars: () -> Unit
) {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
    val targetWidthPx = (screenWidthPx * 1.35f).toInt().coerceIn(900, 1600)

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(currentPage, continuousScroll) {
        if (!continuousScroll) {
            zoomScale = 1f
            panX = 0f
            panY = 0f
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topInset, bottom = bottomInset)
            .clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleBars() },
                    onDoubleTap = {
                        if (zoomScale > 1.1f) {
                            zoomScale = 1f
                            panX = 0f
                            panY = 0f
                        } else {
                            zoomScale = 2.2f
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2 || zoomScale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                            zoomScale = newScale
                            if (newScale > 1.02f) {
                                val maxOffsetX = size.width * (newScale - 1f) * 0.5f
                                val maxOffsetY = size.height * (newScale - 1f) * 0.5f
                                panX = (panX + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                                panY = (panY + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                                if (pointerCount >= 2 || abs(panChange.x) > 1f || abs(panChange.y) > 1f) {
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                zoomScale = 1f
                                panX = 0f
                                panY = 0f
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
            .graphicsLayer {
                scaleX = zoomScale
                scaleY = zoomScale
                translationX = panX
                translationY = panY
            }
    ) {
        if (continuousScroll) {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = currentPage.coerceIn(0, (reader.pageCount - 1).coerceAtLeast(0))
            )
            var lastReportedPage by remember { mutableIntStateOf(currentPage) }

            LaunchedEffect(currentPage) {
                val safe = currentPage.coerceIn(0, (reader.pageCount - 1).coerceAtLeast(0))
                if (safe != lastReportedPage) {
                    lastReportedPage = safe
                    listState.scrollToItem(safe)
                }
            }
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }
                    .distinctUntilChanged()
                    .collect { idx ->
                        lastReportedPage = idx
                        onPageChanged(idx)
                    }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = 12.dp,
                    start = 6.dp,
                    end = 6.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(reader.pageCount) { pageIdx ->
                    PdfSinglePageImage(
                        reader = reader,
                        pageIndex = pageIdx,
                        targetWidthPx = targetWidthPx,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            val pagerState = rememberPagerState(
                initialPage = currentPage.coerceIn(0, (reader.pageCount - 1).coerceAtLeast(0)),
                pageCount = { reader.pageCount }
            )
            var lastReportedPage by remember { mutableIntStateOf(pagerState.settledPage) }

            LaunchedEffect(currentPage) {
                val safe = currentPage.coerceIn(0, (reader.pageCount - 1).coerceAtLeast(0))
                if (safe != lastReportedPage && safe != pagerState.settledPage) {
                    lastReportedPage = safe
                    pagerState.scrollToPage(safe)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { page ->
                        lastReportedPage = page
                        onPageChanged(page)
                    }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = zoomScale <= 1.02f,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PdfSinglePageImage(
                        reader = reader,
                        pageIndex = pageIdx,
                        targetWidthPx = targetWidthPx,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfSinglePageImage(
    reader: SafePdfReader,
    pageIndex: Int,
    targetWidthPx: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    var bmp by remember(reader, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(reader, pageIndex) { mutableStateOf(false) }

    LaunchedEffect(reader, pageIndex) {
        failed = false
        val rendered = reader.renderPage(pageIndex, targetWidthPx)
        bmp = rendered
        failed = rendered == null
    }

    val loaded = bmp
    when {
        loaded != null && !loaded.isRecycled -> {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = "Sayfa ${pageIndex + 1}",
                contentScale = contentScale,
                alignment = Alignment.Center,
                modifier = modifier
            )
        }
        failed -> {
            Box(
                modifier = modifier.heightIn(min = 240.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sayfa ${pageIndex + 1} oluşturulamadı",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NocturneColors.TextMuted
                )
            }
        }
        else -> {
            Box(
                modifier = modifier.heightIn(min = 320.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = NocturneColors.PrimaryAccent)
            }
        }
    }
}

@Composable
private fun TxtReaderContent(
    pages: List<String>,
    currentPage: Int,
    prefs: UserPreferences,
    bgColor: Color,
    fgColor: Color,
    topInset: Dp,
    bottomInset: Dp,
    onPageChanged: (Int) -> Unit,
    onToggleBars: () -> Unit
) {
    val safePages = pages.ifEmpty { listOf("") }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    val family = if (prefs.readerFontType == ReaderFontType.SANS) InterFontFamily else MerriweatherFontFamily
    val effectiveSizeSp = (prefs.readerFontSizeSp * pinchScale).coerceIn(11f, 44f)
    val style = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = family,
        fontSize = effectiveSizeSp.sp,
        lineHeight = (effectiveSizeSp * prefs.readerLineHeightMultiplier).sp,
        color = fgColor
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onToggleBars() })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            pinchScale = (pinchScale * zoom).coerceIn(0.75f, 2.5f)
                            event.changes.forEach { it.consume() }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
    ) {
        if (prefs.readerContinuousScroll) {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = currentPage.coerceIn(0, safePages.lastIndex)
            )
            var lastReportedPage by remember { mutableIntStateOf(currentPage) }

            LaunchedEffect(currentPage) {
                val safe = currentPage.coerceIn(0, safePages.lastIndex)
                if (safe != lastReportedPage) {
                    lastReportedPage = safe
                    listState.scrollToItem(safe)
                }
            }
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }
                    .distinctUntilChanged()
                    .collect { idx ->
                        lastReportedPage = idx
                        onPageChanged(idx)
                    }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = topInset + 12.dp,
                    bottom = bottomInset + 16.dp,
                    start = prefs.readerMarginDp.dp,
                    end = prefs.readerMarginDp.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            ) {
                itemsIndexed(safePages) { _, chunk ->
                    Text(text = chunk, style = style)
                }
            }
        } else {
            val pagerState = rememberPagerState(
                initialPage = currentPage.coerceIn(0, safePages.lastIndex),
                pageCount = { safePages.size }
            )
            var lastReportedPage by remember { mutableIntStateOf(pagerState.settledPage) }

            LaunchedEffect(currentPage) {
                val safe = currentPage.coerceIn(0, safePages.lastIndex)
                if (safe != lastReportedPage && safe != pagerState.settledPage) {
                    lastReportedPage = safe
                    pagerState.scrollToPage(safe)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { page ->
                        lastReportedPage = page
                        onPageChanged(page)
                    }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = topInset + 12.dp,
                        bottom = bottomInset + 16.dp,
                        start = prefs.readerMarginDp.dp,
                        end = prefs.readerMarginDp.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                ) {
                    item {
                        Text(text = safePages[pageIdx], style = style)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderOptionsSheet(
    prefs: UserPreferences,
    onSelectTheme: (ReaderThemeMode) -> Unit,
    onSelectFont: (ReaderFontType) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onMarginChange: (Int) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onContinuousScrollChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Okuma Seçenekleri", style = MaterialTheme.typography.headlineSmall)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChip("Gece Yeşili", prefs.readerTheme == ReaderThemeMode.NIGHT_GREEN, Modifier.weight(1f)) {
                    onSelectTheme(ReaderThemeMode.NIGHT_GREEN)
                }
                ThemeChip("Siyah", prefs.readerTheme == ReaderThemeMode.BLACK, Modifier.weight(1f)) {
                    onSelectTheme(ReaderThemeMode.BLACK)
                }
                ThemeChip("Sepya", prefs.readerTheme == ReaderThemeMode.SEPIA, Modifier.weight(1f)) {
                    onSelectTheme(ReaderThemeMode.SEPIA)
                }
                ThemeChip("Beyaz", prefs.readerTheme == ReaderThemeMode.WHITE, Modifier.weight(1f)) {
                    onSelectTheme(ReaderThemeMode.WHITE)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChip("Sans (Inter)", prefs.readerFontType == ReaderFontType.SANS, Modifier.weight(1f)) {
                    onSelectFont(ReaderFontType.SANS)
                }
                ThemeChip("Serif (Merriweather)", prefs.readerFontType == ReaderFontType.SERIF, Modifier.weight(1f)) {
                    onSelectFont(ReaderFontType.SERIF)
                }
            }

            Text("Yazı Boyutu: ${prefs.readerFontSizeSp} sp", style = NocturneTextStyles.CounterTabular)
            Slider(
                value = prefs.readerFontSizeSp.toFloat(),
                onValueChange = { onFontSizeChange(it.toInt()) },
                valueRange = 12f..30f,
                colors = SliderDefaults.colors(
                    thumbColor = NocturneColors.SecondaryAccent,
                    activeTrackColor = NocturneColors.PrimaryAccent
                )
            )

            Text(
                text = "Satır Aralığı: ${String.format(java.util.Locale.US, "%.1fx", prefs.readerLineHeightMultiplier)}",
                style = NocturneTextStyles.CounterTabular
            )
            Slider(
                value = prefs.readerLineHeightMultiplier,
                onValueChange = { onLineHeightChange((Math.round(it * 10f) / 10f)) },
                valueRange = 1.2f..2.2f,
                colors = SliderDefaults.colors(
                    thumbColor = NocturneColors.SecondaryAccent,
                    activeTrackColor = NocturneColors.PrimaryAccent
                )
            )

            Text("Kenar Boşluğu: ${prefs.readerMarginDp} dp", style = NocturneTextStyles.CounterTabular)
            Slider(
                value = prefs.readerMarginDp.toFloat(),
                onValueChange = { onMarginChange(it.toInt()) },
                valueRange = 8f..36f,
                colors = SliderDefaults.colors(
                    thumbColor = NocturneColors.SecondaryAccent,
                    activeTrackColor = NocturneColors.PrimaryAccent
                )
            )

            Text(
                text = if (prefs.readerBrightness < 0f) {
                    "Parlaklık: Sistem"
                } else {
                    "Parlaklık: %${(prefs.readerBrightness * 100).toInt()}"
                },
                style = NocturneTextStyles.CounterTabular
            )
            Slider(
                value = if (prefs.readerBrightness < 0f) 0.5f else prefs.readerBrightness,
                onValueChange = { onBrightnessChange(it) },
                valueRange = 0.05f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = NocturneColors.SecondaryAccent,
                    activeTrackColor = NocturneColors.PrimaryAccent
                )
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChip("Sayfa Sayfa", !prefs.readerContinuousScroll, Modifier.weight(1f)) {
                    onContinuousScrollChange(false)
                }
                ThemeChip("Sürekli Kaydır", prefs.readerContinuousScroll, Modifier.weight(1f)) {
                    onContinuousScrollChange(true)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ThemeChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(NocturneShapes.Pill)
            .background(if (selected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
            .border(
                width = 1.dp,
                color = if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                shape = NocturneShapes.Pill
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = NocturneColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TocAndBookmarksSheet(
    toc: List<EpubSecurityParser.TocItem>,
    bookmarks: List<EbookBookmarkEntity>,
    onJump: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            TabRow(
                selectedTabIndex = tab,
                containerColor = NocturneColors.Surface,
                contentColor = NocturneColors.SecondaryAccent
            ) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("İçindekiler (${toc.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Yer İmleri (${bookmarks.size})") })
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (tab == 0) {
                    itemsIndexed(toc) { _, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(NocturneShapes.Cover)
                                .background(NocturneColors.SurfaceContainerHigh)
                                .clickable { onJump(item.chapterIndex) }
                                .padding(12.dp)
                        ) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NocturneColors.TextPrimary
                            )
                        }
                    }
                } else {
                    itemsIndexed(bookmarks) { _, bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(NocturneShapes.Cover)
                                .background(NocturneColors.SurfaceContainerHigh)
                                .clickable { onJump(bm.chapterOrPage) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bm.label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Sil",
                                    tint = NocturneColors.ErrorCoral
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
