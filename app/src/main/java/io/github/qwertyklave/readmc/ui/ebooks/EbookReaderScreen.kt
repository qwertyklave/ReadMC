package io.github.qwertyklave.readmc.ui.ebooks

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.qwertyklave.readmc.R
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
import io.github.qwertyklave.readmc.reader.epub.EpubSecurityParser
import io.github.qwertyklave.readmc.reader.pdf.SafePdfReader
import io.github.qwertyklave.readmc.reader.txt.SafeTxtReader
import java.io.ByteArrayInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * D9 — E-Book Reader Screen supporting EPUB (hardened networkless WebView),
 * PDF (platform PdfRenderer), and TXT, with:
 * - System BackHandler returning cleanly to E-Kitap library
 * - Tap-to-toggle immersive fullscreen top & bottom bars
 * - Pinch-to-zoom across EPUB, PDF, and TXT
 * - Aa settings, TOC, bookmarks, and Go-to-Page
 */
@Composable
fun EbookReaderScreen(
    ebookId: Long,
    viewModel: EbooksViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ebook by viewModel.observeEbook(ebookId).collectAsState(initial = null)
    val prefs by viewModel.userPreferences.collectAsState()
    val bookmarks by viewModel.observeBookmarks(ebookId).collectAsState(initial = emptyList())

    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var parsedEpub by remember { mutableStateOf<EpubSecurityParser.ParsedEbook?>(null) }
    var pdfReader by remember { mutableStateOf<SafePdfReader?>(null) }
    var txtPages by remember { mutableStateOf<List<String>>(emptyList()) }

    var currentUnit by remember(ebookId) { mutableIntStateOf(0) }
    var initializedPosition by remember(ebookId) { mutableStateOf(false) }

    var showBars by remember { mutableStateOf(true) }
    var showAaSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }

    val totalUnits = when (ebook?.format) {
        EbookFormat.EPUB -> parsedEpub?.spinePaths?.size ?: 1
        EbookFormat.PDF -> pdfReader?.pageCount ?: 1
        EbookFormat.TXT -> txtPages.size.coerceAtLeast(1)
        else -> 1
    }

    // Intercept system hardware/gesture Back button so it closes ONLY the reader, never the app.
    BackHandler {
        viewModel.saveReadingProgress(ebookId, currentUnit, 0, totalUnits)
        onBack()
    }

    // Toggle immersive system bars when reading chrome is hidden; always restore on exit.
    DisposableEffect(showBars) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (showBars) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Apply brightness setting cleanly while reader is open, restore on exit
    DisposableEffect(prefs.readerBrightness) {
        val activity = context as? Activity
        val window = activity?.window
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

    DisposableEffect(ebookId) {
        onDispose {
            pdfReader?.close()
            pdfReader = null
        }
    }

    LaunchedEffect(ebook?.id, ebook?.sourceUri) {
        val book = ebook ?: return@LaunchedEffect
        if (!initializedPosition) {
            currentUnit = book.currentPageOrChapter
            initializedPosition = true
        }
        isLoading = true
        loadError = null
        try {
            when (book.format) {
                EbookFormat.EPUB -> {
                    val parsed = withContext(Dispatchers.IO) {
                        EpubSecurityParser.parseFromUri(context, book.sourceUri)
                    }
                    parsedEpub = parsed
                    viewModel.updateBookMetadata(
                        ebookId = book.id,
                        title = parsed.title,
                        author = parsed.author,
                        totalUnits = parsed.spinePaths.size,
                        coverBytes = parsed.coverBytes
                    )
                }
                EbookFormat.PDF -> {
                    pdfReader?.close()
                    val reader = withContext(Dispatchers.IO) {
                        SafePdfReader.open(context, book.sourceUri)
                    }
                    pdfReader = reader
                    viewModel.updateBookMetadata(book.id, null, null, reader.pageCount, null)
                }
                EbookFormat.TXT -> {
                    val pages = withContext(Dispatchers.IO) {
                        SafeTxtReader.loadPages(context, book.sourceUri)
                    }
                    txtPages = pages
                    viewModel.updateBookMetadata(book.id, null, null, pages.size, null)
                }
            }
        } catch (t: Throwable) {
            loadError = t.message ?: "Bu dosya okunamadı."
        } finally {
            isLoading = false
        }
    }

    val (bgColor, fgColor) = when (prefs.readerTheme) {
        ReaderThemeMode.WHITE -> NocturneColors.ReaderWhiteBg to NocturneColors.ReaderWhiteText
        ReaderThemeMode.SEPIA -> NocturneColors.ReaderSepiaBg to NocturneColors.ReaderSepiaText
        ReaderThemeMode.BLACK -> NocturneColors.ReaderBlackBg to NocturneColors.ReaderBlackText
        ReaderThemeMode.NIGHT_GREEN -> NocturneColors.ReaderNightGreenBg to NocturneColors.ReaderNightGreenText
    }

    fun navigateToUnit(target: Int) {
        val clamped = target.coerceIn(0, (totalUnits - 1).coerceAtLeast(0))
        currentUnit = clamped
        viewModel.saveReadingProgress(ebookId, clamped, 0, totalUnits)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // Full-screen reading surface
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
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
                            text = loadError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                    }
                }
                ebook?.format == EbookFormat.EPUB && parsedEpub != null -> {
                    HardenedEpubWebView(
                        parsed = parsedEpub!!,
                        chapterIndex = currentUnit,
                        prefs = prefs,
                        onToggleBars = { showBars = !showBars }
                    )
                }
                ebook?.format == EbookFormat.PDF && pdfReader != null -> {
                    PdfReaderContent(
                        reader = pdfReader!!,
                        currentPage = currentUnit,
                        continuousScroll = prefs.readerContinuousScroll,
                        onToggleBars = { showBars = !showBars }
                    )
                }
                ebook?.format == EbookFormat.TXT -> {
                    TxtReaderContent(
                        pages = txtPages,
                        currentPage = currentUnit,
                        prefs = prefs,
                        bgColor = bgColor,
                        fgColor = fgColor,
                        onToggleBars = { showBars = !showBars }
                    )
                }
            }
        }

        // Top Reader Bar (tap-toggled)
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NocturneColors.Surface.copy(alpha = 0.96f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    viewModel.saveReadingProgress(ebookId, currentUnit, 0, totalUnits)
                    onBack()
                }) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Geri",
                        tint = NocturneColors.TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ebook?.title ?: "Okuyucu",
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
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Yer imi", tint = NocturneColors.SecondaryAccent)
                }
                IconButton(onClick = { showTocSheet = true }) {
                    Icon(Icons.AutoMirrored.Outlined.Toc, contentDescription = "İçindekiler", tint = NocturneColors.SecondaryAccent)
                }
                IconButton(onClick = { showAaSheet = true }) {
                    Icon(Icons.Outlined.FormatSize, contentDescription = "Okuma Seçenekleri", tint = NocturneColors.SecondaryAccent)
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
                    .background(NocturneColors.Surface.copy(alpha = 0.96f))
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { navigateToUnit(currentUnit - 1) },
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
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
                IconButton(
                    onClick = { navigateToUnit(currentUnit + 1) },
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
        val tocItems = parsedEpub?.toc ?: (0 until totalUnits).map {
            EpubSecurityParser.TocItem("Sayfa ${it + 1}", it)
        }
        TocAndBookmarksSheet(
            toc = tocItems,
            bookmarks = bookmarks,
            onJump = { unit ->
                navigateToUnit(unit)
                showTocSheet = false
            },
            onDeleteBookmark = { viewModel.deleteBookmark(it) },
            onDismiss = { showTocSheet = false }
        )
    }

    if (showGoToPageDialog) {
        var pageInput by remember { mutableStateOf((currentUnit + 1).toString()) }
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
                    navigateToUnit(target)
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

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Suppress("DEPRECATION")
@Composable
private fun HardenedEpubWebView(
    parsed: EpubSecurityParser.ParsedEbook,
    chapterIndex: Int,
    prefs: UserPreferences,
    onToggleBars: () -> Unit
) {
    val context = LocalContext.current
    val html = remember(
        parsed,
        chapterIndex,
        prefs.readerTheme,
        prefs.readerFontType,
        prefs.readerFontSizeSp,
        prefs.readerLineHeightMultiplier,
        prefs.readerMarginDp
    ) {
        EpubSecurityParser.buildStyledChapterHtml(
            parsed = parsed,
            chapterIndex = chapterIndex,
            theme = prefs.readerTheme,
            fontType = prefs.readerFontType,
            fontSizeSp = prefs.readerFontSizeSp,
            lineHeight = prefs.readerLineHeightMultiplier,
            marginDp = prefs.readerMarginDp
        )
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    // Must allow Chromium to dispatch https://readmc.local/* to shouldInterceptRequest;
                    // external hosts are blocked in shouldInterceptRequest + manifest has zero INTERNET permission.
                    blockNetworkLoads = false
                    blockNetworkImage = false
                    loadsImagesAutomatically = true
                    domStorageEnabled = false
                    databaseEnabled = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                val tapDetector = GestureDetector(
                    ctx,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            onToggleBars()
                            return false
                        }
                    }
                )
                setOnTouchListener { _, event ->
                    tapDetector.onTouchEvent(event)
                    false
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        return true
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse {
                        val url = request?.url ?: return forbiddenResponse()
                        if (url.host != EpubSecurityParser.VIRTUAL_HOST) {
                            return forbiddenResponse()
                        }
                        val rawPath = url.path?.trimStart('/') ?: return forbiddenResponse()
                        if (rawPath == "__fonts/inter.ttf") {
                            return WebResourceResponse("font/ttf", null, context.resources.openRawResource(R.font.inter_variable))
                        }
                        if (rawPath == "__fonts/merriweather.ttf") {
                            return WebResourceResponse("font/ttf", null, context.resources.openRawResource(R.font.merriweather_variable))
                        }
                        val normalized = try {
                            EpubSecurityParser.resolveRelativePath("", rawPath)
                        } catch (_: Exception) {
                            return forbiddenResponse()
                        }
                        val entryBytes = EpubSecurityParser.findEntryBytes(parsed.entries, normalized)
                            ?: return forbiddenResponse()
                        return WebResourceResponse(
                            EpubSecurityParser.guessMimeType(normalized),
                            "UTF-8",
                            ByteArrayInputStream(entryBytes)
                        )
                    }
                }
            }
        },
        update = { webView ->
            val chapterPath = parsed.spinePaths[chapterIndex.coerceIn(0, parsed.spinePaths.lastIndex)]
            val chapterDir = chapterPath.substringBeforeLast('/', "")
            val baseUrl = if (chapterDir.isEmpty()) {
                "${EpubSecurityParser.VIRTUAL_ORIGIN}/"
            } else {
                "${EpubSecurityParser.VIRTUAL_ORIGIN}/$chapterDir/"
            }
            webView.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
        }
    )
}

private fun forbiddenResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

@Composable
private fun PdfReaderContent(
    reader: SafePdfReader,
    currentPage: Int,
    continuousScroll: Boolean,
    onToggleBars: () -> Unit
) {
    val config = LocalConfiguration.current
    val density = config.densityDpi / 160f
    val targetWidthPx = (config.screenWidthDp * density).toInt().coerceIn(480, 1440)

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleBars() },
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2f
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2 || scale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            scale = newScale
                            if (newScale > 1f) {
                                offsetX += panChange.x
                                offsetY += panChange.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                            if (pointerCount >= 2) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            }
    ) {
        if (continuousScroll) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(reader.pageCount) { pageIdx ->
                    PdfSinglePageImage(reader, pageIdx, targetWidthPx)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PdfSinglePageImage(reader, currentPage, targetWidthPx)
            }
        }
    }
}

@Composable
private fun PdfSinglePageImage(
    reader: SafePdfReader,
    pageIndex: Int,
    targetWidthPx: Int
) {
    var bmp by remember(reader, pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(reader, pageIndex) {
        bmp = reader.renderPage(pageIndex, targetWidthPx)
    }
    val loaded = bmp
    if (loaded != null && !loaded.isRecycled) {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = "Sayfa ${pageIndex + 1}",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = NocturneColors.PrimaryAccent)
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
    onToggleBars: () -> Unit
) {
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = prefs.readerMarginDp.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(pages) { _, chunk ->
                    Text(text = chunk, style = style)
                }
            }
        } else {
            val text = pages.getOrElse(currentPage) { "" }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = prefs.readerMarginDp.dp, vertical = 16.dp)
            ) {
                Text(text = text, style = style)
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
                colors = SliderDefaults.colors(thumbColor = NocturneColors.SecondaryAccent, activeTrackColor = NocturneColors.PrimaryAccent)
            )

            Text("Satır Aralığı: ${String.format(java.util.Locale.US, "%.1fx", prefs.readerLineHeightMultiplier)}", style = NocturneTextStyles.CounterTabular)
            Slider(
                value = prefs.readerLineHeightMultiplier,
                onValueChange = { onLineHeightChange((Math.round(it * 10f) / 10f)) },
                valueRange = 1.2f..2.2f,
                colors = SliderDefaults.colors(thumbColor = NocturneColors.SecondaryAccent, activeTrackColor = NocturneColors.PrimaryAccent)
            )

            Text("Kenar Boşluğu: ${prefs.readerMarginDp} dp", style = NocturneTextStyles.CounterTabular)
            Slider(
                value = prefs.readerMarginDp.toFloat(),
                onValueChange = { onMarginChange(it.toInt()) },
                valueRange = 8f..36f,
                colors = SliderDefaults.colors(thumbColor = NocturneColors.SecondaryAccent, activeTrackColor = NocturneColors.PrimaryAccent)
            )

            Text(
                text = if (prefs.readerBrightness < 0f) "Parlaklık: Sistem" else "Parlaklık: %${(prefs.readerBrightness * 100).toInt()}",
                style = NocturneTextStyles.CounterTabular
            )
            Slider(
                value = if (prefs.readerBrightness < 0f) 0.5f else prefs.readerBrightness,
                onValueChange = { onBrightnessChange(it) },
                valueRange = 0.05f..1.0f,
                colors = SliderDefaults.colors(thumbColor = NocturneColors.SecondaryAccent, activeTrackColor = NocturneColors.PrimaryAccent)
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
            .border(1.dp, if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle, NocturneShapes.Pill)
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
            TabRow(selectedTabIndex = tab, containerColor = NocturneColors.Surface, contentColor = NocturneColors.SecondaryAccent) {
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
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, color = NocturneColors.TextPrimary)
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
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = NocturneColors.ErrorCoral)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
