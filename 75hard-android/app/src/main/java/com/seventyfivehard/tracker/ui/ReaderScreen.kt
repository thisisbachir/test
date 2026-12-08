package com.seventyfivehard.tracker.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.vector.ImageVector
import com.seventyfivehard.tracker.data.Bookmark
import kotlin.math.abs
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Book
import com.seventyfivehard.tracker.data.BookFormat
import com.seventyfivehard.tracker.data.Books
import com.seventyfivehard.tracker.data.PaperTheme
import com.seventyfivehard.tracker.domain.Life
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

private data class Paper(val background: Color, val text: Color, val link: Color, val button: Color)

private fun paperOf(theme: PaperTheme) = when (theme) {
    PaperTheme.LIGHT -> Paper(Color(0xFFFFFFFF), Color(0xFF1D1D20), Color(0xFFB8401F), Color(0xFFF0F0F3))
    PaperTheme.SEPIA -> Paper(Color(0xFFF5ECD7), Color(0xFF3D3122), Color(0xFF9A4B1C), Color(0xFFE8DCC0))
    PaperTheme.DARK -> Paper(Color(0xFF141416), Color(0xFFD9D9DE), Color(0xFFFF8A65), Color(0xFF26262B))
}

@Composable
fun ReaderScreen(vm: TrackerViewModel, data: AppData, bookId: Long, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val book = data.reading.books.firstOrNull { it.id == bookId }
    if (book == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val file = remember(book.id) { Books.file(context, book) }
    if (!file.exists()) {
        DetailScreen(book.title, modifier) {
            EmptyState(Icons.Filled.ErrorOutline, "This book's file is missing",
                "It may not have been included in a restored backup. Remove it and add the file again.",
                action = "Remove from library", onAction = { vm.removeBook(book.id); nav.pop() })
        }
        return
    }

    val reading = data.reading
    val paper = paperOf(reading.paper)
    var chrome by rememberSaveable { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var navSheet by remember { mutableStateOf<NavTab?>(null) }
    var showBrightness by rememberSaveable { mutableStateOf(false) }
    val pagesToday = Life.readingPages(data, today)
    val goalAtOpen = remember { pagesToday >= reading.dailyGoal }
    KeepScreenOn()

    LaunchedEffect(book.id) { vm.updateBook(book.id) { it.copy(lastOpened = today.toString()) } }
    LaunchedEffect(pagesToday >= reading.dailyGoal) {
        if (!goalAtOpen && pagesToday >= reading.dailyGoal) vm.showMessage("Daily reading goal reached: ${reading.dailyGoal} pages")
    }
    val countPage: (Int) -> Unit = { n -> vm.addReadingPages(today, n, book.title) }

    // Brightness: the window's own brightness while the reader is open; below 10% the page is dimmed further.
    var liveBrightness by remember { mutableStateOf<Float?>(null) }
    val brightness = liveBrightness ?: reading.brightness
    WindowBrightness(brightness)
    val commitBrightness: (Float) -> Unit = { b -> vm.updateReading { it.copy(brightness = b) }; liveBrightness = null }

    // EPUB chapter navigation lives here so the bottom bar, contents and bookmarks can drive it.
    var chapter by rememberSaveable(book.id) { mutableIntStateOf(book.position.coerceIn(0, (book.chapters.size - 1).coerceAtLeast(0))) }
    var chapterStart by rememberSaveable(book.id) { mutableFloatStateOf(book.offset) }
    var epubSeek by remember { mutableStateOf<Float?>(null) }
    var pdfJump by remember { mutableStateOf<Int?>(null) }
    var pdfPage by rememberSaveable(book.id) { mutableIntStateOf(book.position) }

    val here: Bookmark? = when (book.format) {
        BookFormat.PDF -> book.bookmarks.firstOrNull { it.position == pdfPage }
        BookFormat.EPUB -> book.bookmarks.firstOrNull { it.position == chapter && abs(it.offset - book.offset) < 0.04f }
    }
    fun toggleBookmark() {
        if (here != null) {
            vm.updateBook(book.id) { b -> b.copy(bookmarks = b.bookmarks - here) }
            vm.showMessage("Bookmark removed")
            return
        }
        val mark = when (book.format) {
            BookFormat.PDF -> Bookmark(pdfPage, 0f, "Page ${pdfPage + 1}", today.toString())
            BookFormat.EPUB -> {
                val title = book.toc.lastOrNull { it.chapter <= chapter }?.title ?: "Section ${chapter + 1}"
                Bookmark(chapter, book.offset, "$title · ${(Books.progress(book) * 100).roundToInt()}%", today.toString())
            }
        }
        vm.updateBook(book.id) { b -> b.copy(bookmarks = (b.bookmarks + mark).sortedWith(compareBy({ it.position }, { it.offset }))) }
        vm.showMessage("Bookmarked: ${mark.label}")
    }
    fun goTo(position: Int, offset: Float) {
        when (book.format) {
            BookFormat.PDF -> pdfJump = position
            BookFormat.EPUB -> if (position == chapter) epubSeek = offset else { chapter = position; chapterStart = offset }
        }
    }

    Box(modifier.fillMaxSize().background(paper.background)) {
        when (book.format) {
            BookFormat.PDF -> PdfReader(
                book = book,
                file = file,
                paper = reading.paper,
                jumpTo = pdfJump,
                onJumped = { pdfJump = null },
                onTap = { chrome = !chrome },
                onPage = { page ->
                    pdfPage = page
                    vm.updateBook(book.id) { it.copy(position = page, finished = it.finished || page >= it.pages - 1) }
                },
                onCountPage = { countPage(1) },
            )
            BookFormat.EPUB -> EpubReader(
                book = book,
                folder = file,
                chapter = chapter,
                startOffset = chapterStart,
                seekTo = epubSeek,
                onSeeked = { epubSeek = null },
                paper = paper,
                fontScale = reading.fontScale,
                onTap = { chrome = !chrome },
                onChapter = { c, offset -> chapter = c; chapterStart = offset },
                onPosition = { offset ->
                    vm.updateBook(book.id) {
                        it.copy(position = chapter, offset = offset,
                            finished = it.finished || (chapter == it.chapters.lastIndex && offset > 0.97f))
                    }
                },
                onCountPages = countPage,
            )
        }

        // Extra dimming below the screen's lowest brightness. Draws over the page; touches pass through.
        if (brightness in 0f..DIM_BELOW) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (DIM_BELOW - brightness) / DIM_BELOW * 0.6f)))
        }

        // Slide up and down along the left edge to change brightness, as in most e-readers.
        BrightnessEdge(
            value = brightness,
            onChange = { liveBrightness = it },
            onDone = { commitBrightness(it) },
            modifier = Modifier.align(Alignment.CenterStart),
        )

        if (here != null && !chrome) {
            Icon(Icons.Filled.Bookmark, "Bookmarked page", tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 20.dp).size(28.dp))
        }

        AnimatedVisibility(chrome, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = nav.pop) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Column(Modifier.weight(1f)) {
                        Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val met = pagesToday >= reading.dailyGoal
                        Text(
                            if (met) "Today: $pagesToday pages · goal reached" else "Today: $pagesToday of ${reading.dailyGoal} pages",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (met) MaterialTheme.tones.successText else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = ::toggleBookmark) {
                        Icon(
                            if (here != null) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            if (here != null) "Remove bookmark" else "Bookmark this page",
                            tint = if (here != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(chrome, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 4.dp)) {
                    when (book.format) {
                        BookFormat.PDF -> {
                            var slider by remember(pdfPage) { mutableFloatStateOf(pdfPage.toFloat()) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Page ${slider.roundToInt() + 1} of ${book.pages}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                Text("${((slider + 1) / book.pages.coerceAtLeast(1) * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (book.pages > 1) {
                                Slider(
                                    value = slider,
                                    onValueChange = { slider = it },
                                    onValueChangeFinished = { pdfJump = slider.roundToInt() },
                                    valueRange = 0f..(book.pages - 1).toFloat(),
                                )
                            }
                        }
                        BookFormat.EPUB -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { chapter -= 1; chapterStart = 0f }, enabled = chapter > 0) {
                                    Icon(Icons.Filled.SkipPrevious, "Previous chapter")
                                }
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    val title = book.toc.lastOrNull { it.chapter <= chapter }?.title
                                    Text(title ?: "Chapter ${chapter + 1}", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${(Books.progress(book) * 100).roundToInt()}% · page ${Books.currentPage(book)} of ${book.pages}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { chapter += 1; chapterStart = 0f }, enabled = chapter < book.chapters.lastIndex) {
                                    Icon(Icons.Filled.SkipNext, "Next chapter")
                                }
                            }
                            Bar(Books.progress(book), Modifier.padding(horizontal = 8.dp, vertical = 6.dp), height = 4.dp)
                        }
                    }

                    if (showBrightness) {
                        BrightnessRow(
                            value = brightness,
                            onChange = { liveBrightness = it },
                            onDone = { commitBrightness(it) },
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceAround) {
                        if (book.format == BookFormat.EPUB && book.toc.isNotEmpty()) {
                            ToolButton(Icons.AutoMirrored.Filled.List, "Contents") { navSheet = NavTab.CONTENTS }
                        }
                        ToolButton(Icons.Filled.Bookmarks, "Bookmarks", badge = book.bookmarks.size) { navSheet = NavTab.BOOKMARKS }
                        ToolButton(if (brightness < 0) Icons.Filled.BrightnessAuto else Icons.Filled.LightMode, "Brightness", selected = showBrightness) {
                            showBrightness = !showBrightness
                        }
                        ToolButton(Icons.Filled.TextFields, "Display") { showSettings = true }
                    }
                }
            }
        }

        if (liveBrightness != null) {
            BrightnessHud(brightness, Modifier.align(Alignment.Center))
        }
    }

    if (showSettings) ReaderSettingsSheet(vm, book, reading.paper, reading.fontScale) { showSettings = false }
    navSheet?.let { tab ->
        NavSheet(
            book = book,
            current = chapter,
            initial = tab,
            onPickChapter = { c -> chapter = c; chapterStart = 0f; navSheet = null },
            onPickBookmark = { b -> goTo(b.position, b.offset); navSheet = null },
            onDelete = { b -> vm.updateBook(book.id) { it.copy(bookmarks = it.bookmarks - b) } },
            onDismiss = { navSheet = null },
        )
    }
}

private const val DIM_BELOW = 0.1f

private enum class NavTab { CONTENTS, BOOKMARKS }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Sets this window's brightness while on screen and hands control back to the system when leaving. */
@Composable
private fun WindowBrightness(value: Float) {
    val activity = LocalContext.current.findActivity() ?: return
    LaunchedEffect(value) {
        val window = activity.window
        window.attributes = window.attributes.apply {
            screenBrightness = if (value < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else value.coerceIn(0.01f, 1f)
        }
    }
    DisposableEffect(activity) {
        onDispose {
            val window = activity.window
            window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
}

/** A narrow strip on the left edge: drag up for brighter, down for dimmer. */
@Composable
private fun BrightnessEdge(value: Float, onChange: (Float) -> Unit, onDone: (Float) -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(value)
    var dragging by remember { mutableFloatStateOf(-1f) }
    Box(
        modifier
            .width(28.dp)
            .fillMaxHeight(0.6f)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = if (latest < 0) 0.5f else latest },
                    onDragEnd = { onDone(dragging); dragging = -1f },
                    onDragCancel = { onDone(dragging); dragging = -1f },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        dragging = (dragging - amount / (size.height * 0.9f)).coerceIn(0f, 1f)
                        onChange(dragging)
                    },
                )
            },
    )
}

@Composable
private fun BrightnessHud(value: Float, modifier: Modifier) {
    Row(
        modifier.clip(MaterialTheme.shapes.large).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.LightMode, null, tint = Color.White)
        Spacer(Modifier.width(10.dp))
        Text(if (value < 0) "Auto" else "${(value * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge, color = Color.White)
    }
}

@Composable
private fun BrightnessRow(value: Float, onChange: (Float) -> Unit, onDone: (Float) -> Unit) {
    var local by remember { mutableFloatStateOf(if (value < 0) 0.5f else value) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.BrightnessLow, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Slider(
            value = if (value < 0) local else value,
            onValueChange = { local = it; onChange(it) },
            onValueChangeFinished = { onDone(local) },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Icon(Icons.Filled.BrightnessHigh, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        FilterChip(
            selected = value < 0,
            onClick = { if (value < 0) onDone(local) else onDone(-1f) },
            label = { Text("Auto") },
        )
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, selected: Boolean = false, badge: Int = 0, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).widthIn(min = 72.dp).padding(vertical = 6.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BadgedBox(badge = { if (badge > 0) androidx.compose.material3.Badge { Text("$badge") } }) { Icon(icon, null, tint = color) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(vm: TrackerViewModel, book: Book, theme: PaperTheme, fontScale: Float, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text("Page colour", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperTheme.entries.forEach { t ->
                    val p = paperOf(t)
                    val selected = t == theme
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(p.background)
                            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                            .clickable { vm.updateReading { it.copy(paper = t) } }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Aa", style = MaterialTheme.typography.titleLarge, color = p.text)
                        Text(t.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = p.text)
                    }
                }
            }
            if (book.format == BookFormat.EPUB) {
                Spacer(Modifier.height(24.dp))
                Text("Text size", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = fontScale,
                        onValueChange = { v -> vm.updateReading { it.copy(fontScale = (v * 20).roundToInt() / 20f) } },
                        valueRange = 0.8f..1.6f,
                        steps = 15,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    Text("A", style = MaterialTheme.typography.headlineSmall)
                }
            } else {
                Spacer(Modifier.height(16.dp))
                Text("Pinch with two fingers or double-tap to zoom.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            Text("Tip: slide up or down along the left edge of the page to change brightness.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NavSheet(
    book: Book,
    current: Int,
    initial: NavTab,
    onPickChapter: (Int) -> Unit,
    onPickBookmark: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onDismiss: () -> Unit,
) {
    val tabs = if (book.format == BookFormat.EPUB && book.toc.isNotEmpty()) NavTab.entries else listOf(NavTab.BOOKMARKS)
    var tab by remember { mutableStateOf(if (initial in tabs) initial else tabs.first()) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (tabs.size > 1) {
            TabRow(selectedTabIndex = tabs.indexOf(tab), containerColor = Color.Transparent) {
                tabs.forEach { t ->
                    androidx.compose.material3.Tab(selected = t == tab, onClick = { tab = t }, text = {
                        Text(if (t == NavTab.CONTENTS) "Contents" else "Bookmarks (${book.bookmarks.size})")
                    })
                }
            }
        } else {
            Text("Bookmarks", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        when (tab) {
            NavTab.CONTENTS -> LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                itemsIndexed(book.toc) { _, entry ->
                    val isHere = book.toc.lastOrNull { it.chapter <= current } == entry
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isHere) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickChapter(entry.chapter) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                    )
                }
            }
            NavTab.BOOKMARKS -> if (book.bookmarks.isEmpty()) {
                EmptyState(Icons.Filled.BookmarkBorder, "No bookmarks yet",
                    "Tap the bookmark icon at the top while reading to save your place.", Modifier.padding(bottom = 32.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                    itemsIndexed(book.bookmarks) { _, b ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPickBookmark(b) }.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Bookmark, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(b.label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("Added ${LocalDate.parse(b.createdOn).format(shortDay)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDelete(b) }) { Icon(Icons.Filled.DeleteOutline, "Delete bookmark") }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ PDF

/** Thread-safe wrapper: PdfRenderer allows one open page at a time. */
private class PdfDoc(file: File) : Closeable {
    private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(fd)
    private val ratios = HashMap<Int, Float>()
    private var closed = false
    val pageCount: Int = renderer.pageCount

    fun ratio(index: Int): Float? = synchronized(this) { ratios[index] }

    fun render(index: Int, width: Int): Bitmap? = synchronized(this) {
        if (closed) return null
        try {
            renderer.openPage(index).use { page ->
                val ratio = page.height.toFloat() / page.width
                ratios[index] = ratio
                val bmp = Bitmap.createBitmap(width, (width * ratio).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun close() = synchronized(this) {
        if (!closed) {
            closed = true
            renderer.close()
            fd.close()
        }
    }
}

private val INVERT = ColorMatrix(
    floatArrayOf(
        -0.92f, 0f, 0f, 0f, 240f,
        0f, -0.92f, 0f, 0f, 240f,
        0f, 0f, -0.92f, 0f, 240f,
        0f, 0f, 0f, 1f, 0f,
    ),
)

@Composable
private fun PdfReader(
    book: Book,
    file: File,
    paper: PaperTheme,
    jumpTo: Int?,
    onJumped: () -> Unit,
    onTap: () -> Unit,
    onPage: (Int) -> Unit,
    onCountPage: () -> Unit,
) {
    val doc = remember(file) { runCatching { PdfDoc(file) }.getOrNull() }
    DisposableEffect(doc) { onDispose { doc?.close() } }
    if (doc == null) {
        EmptyState(Icons.Filled.ErrorOutline, "Can't open this PDF", "The file may be damaged or password protected.")
        return
    }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = book.position.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0)))
    var scale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    val filter = when (paper) {
        PaperTheme.LIGHT -> null
        PaperTheme.SEPIA -> ColorFilter.tint(Color(0xFFF5ECD7), BlendMode.Multiply)
        PaperTheme.DARK -> ColorFilter.colorMatrix(INVERT)
    }

    val current by remember { derivedStateOf { mostVisible(state) } }
    val counted = remember { mutableSetOf<Int>() }
    LaunchedEffect(current) {
        onPage(current)
        // A page counts toward today's reading after it has been on screen for a few seconds.
        delay(4000)
        if (counted.add(current)) onCountPage()
    }
    LaunchedEffect(jumpTo) {
        jumpTo?.let { state.scrollToItem(it.coerceIn(0, doc.pageCount - 1)); onJumped() }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Two fingers zoom and pan; one finger is left to the list for scrolling.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                            val maxPan = (scale - 1f) * size.width / 2f
                            panX = (panX + event.calculatePan().x).coerceIn(-maxPan, maxPan)
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1f) {
                            val maxPan = (scale - 1f) * size.width / 2f
                            panX = (panX + event.calculatePan().x).coerceIn(-maxPan, maxPan)
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale < 1.02f) { scale = 1f; panX = 0f }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { if (scale > 1f) { scale = 1f; panX = 0f } else scale = 2f },
                )
            },
    ) {
        val widthPx = (constraints.maxWidth * 1.25f).toInt().coerceIn(400, 1800)
        LazyColumn(
            state = state,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 72.dp, bottom = 120.dp, start = 8.dp, end = 8.dp),
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = panX },
        ) {
            items(doc.pageCount) { index ->
                val bitmap by produceState<Bitmap?>(null, index, widthPx) {
                    value = withContext(Dispatchers.IO) { doc.render(index, widthPx) }
                }
                val ratio = bitmap?.let { it.height.toFloat() / it.width } ?: doc.ratio(index) ?: 1.414f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f / ratio)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(if (paper == PaperTheme.DARK) Color(0xFF1E1E22) else Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = bitmap
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), "Page ${index + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = filter)
                    } else {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    }
                }
            }
        }
        if (scale > 1f) {
            Text(
                "${(scale * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 4.dp).clickable { scale = 1f; panX = 0f },
            )
        }
    }
}

/** The page taking up most of the screen. */
private fun mostVisible(state: LazyListState): Int {
    val info = state.layoutInfo
    val start = info.viewportStartOffset
    val end = info.viewportEndOffset
    return info.visibleItemsInfo.maxByOrNull { item ->
        (minOf(item.offset + item.size, end) - maxOf(item.offset, start))
    }?.index ?: state.firstVisibleItemIndex
}

// ------------------------------------------------------------------ EPUB

private const val HOST = "book.baxmax"

/** Receives calls from the page's script. Runs on a WebView thread, so it hops to the main thread. */
private class ReaderBridge(
    private val onProgress: (Float) -> Unit,
    private val onTap: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun progress(value: String) {
        val f = value.toFloatOrNull() ?: return
        main.post { onProgress(f.coerceIn(0f, 1f)) }
    }

    @JavascriptInterface
    fun tap() {
        main.post { onTap() }
    }
}

private fun css(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

private fun injectedHead(paper: Paper, fontScale: Float): String = """
<style>/*<![CDATA[*/
html{background:${css(paper.background)} !important;}
body{background:${css(paper.background)} !important;color:${css(paper.text)} !important;font-size:${(fontScale * 108).roundToInt()}% !important;line-height:1.65 !important;margin:0 auto !important;padding:84px 22px 140px !important;max-width:40em;font-family:Georgia,'Noto Serif',serif;overflow-wrap:break-word;-webkit-text-size-adjust:100%;}
p,li,span,div,h1,h2,h3,h4,h5,h6,blockquote,td,th,em,strong,i,b{color:${css(paper.text)} !important;background-color:transparent !important;}
a{color:${css(paper.link)} !important;}
img,svg,video,table{max-width:100% !important;height:auto !important;}
.bxm-next{margin:56px 0 24px;text-align:center;}
.bxm-next a{display:inline-block;padding:14px 26px;border-radius:14px;background:${css(paper.button)} !important;color:${css(paper.text)} !important;text-decoration:none;font-family:sans-serif;font-weight:600;}
/*]]>*/</style>
<script>//<![CDATA[
(function(){
var t=null;
function rep(){var h=document.documentElement.scrollHeight-window.innerHeight;Reader.progress(String(h>0?Math.min(1,window.scrollY/h):1));}
window.addEventListener('scroll',function(){if(t!==null)return;t=setTimeout(function(){t=null;rep();},300);});
document.addEventListener('click',function(e){var n=e.target;while(n){if(n.tagName&&n.tagName.toLowerCase()==='a')return;n=n.parentNode;}Reader.tap();});
window.__bxmRestore=function(f){var h=document.documentElement.scrollHeight-window.innerHeight;window.scrollTo(0,Math.round(f*h));rep();};
})();
//]]></script>
"""

private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "xhtml", "xht" -> "application/xhtml+xml"
    "html", "htm" -> "text/html"
    "css" -> "text/css"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "svg" -> "image/svg+xml"
    "webp" -> "image/webp"
    "ttf" -> "font/ttf"
    "otf" -> "font/otf"
    "woff" -> "font/woff"
    "woff2" -> "font/woff2"
    "js" -> "text/javascript"
    else -> "application/octet-stream"
}

private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EpubReader(
    book: Book,
    folder: File,
    chapter: Int,
    startOffset: Float,
    seekTo: Float?,
    onSeeked: () -> Unit,
    paper: Paper,
    fontScale: Float,
    onTap: () -> Unit,
    onChapter: (Int, Float) -> Unit,
    onPosition: (Float) -> Unit,
    onCountPages: (Int) -> Unit,
) {
    val context = LocalContext.current
    val latestTap by rememberUpdatedState(onTap)
    val latestChapter by rememberUpdatedState(onChapter)
    val latestPosition by rememberUpdatedState(onPosition)
    val latestCount by rememberUpdatedState(onCountPages)
    val currentChapter by rememberUpdatedState(chapter)

    // Pages read: forward scrolling at reading pace adds up; jumps (chapter skips, flings) don't count.
    var offset by remember { mutableFloatStateOf(startOffset) }
    LaunchedEffect(Unit) {
        var last = Books.epubChars(book, book.position, book.offset)
        var pending = 0
        snapshotFlow { offset to currentChapter }.collect { (o, c) ->
            val now = Books.epubChars(book, c, o)
            val delta = now - last
            if (delta in 1 until 3 * Books.CHARS_PER_PAGE) {
                pending += delta
                if (pending >= Books.CHARS_PER_PAGE) {
                    latestCount(pending / Books.CHARS_PER_PAGE)
                    pending %= Books.CHARS_PER_PAGE
                }
            }
            last = now
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { offset }.collectLatest { o ->
            delay(700)
            latestPosition(o)
        }
    }

    val root = remember(folder) { folder.canonicalFile }
    val head = injectedHead(paper, fontScale)
    val latestHead by rememberUpdatedState(head)
    val restoreTo = remember { mutableFloatStateOf(startOffset) }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.textZoom = 100
            isVerticalScrollBarEnabled = false
            addJavascriptInterface(ReaderBridge(onProgress = { f -> offset = f }, onTap = { latestTap() }), "Reader")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url
                    if (url.host != HOST) return notFound()
                    val path = Uri.decode(url.path ?: "").trimStart('/')
                    val target = File(root, path).canonicalFile
                    if (!target.path.startsWith(root.path + File.separator) || !target.isFile) return notFound()
                    val mime = mimeFor(target.name)
                    if (!mime.contains("html")) return WebResourceResponse(mime, null, target.inputStream())
                    val html = target.readText()
                    val isLast = book.chapters.indexOf(target.relativeTo(root).path) == book.chapters.lastIndex
                    val next = if (isLast) "" else "<div class=\"bxm-next\"><a href=\"baxmax://next\">Next chapter →</a></div>"
                    var out = Regex("</head>", RegexOption.IGNORE_CASE).replaceFirst(html, Regex.escapeReplacement(latestHead + "</head>"))
                    out = Regex("</body>", RegexOption.IGNORE_CASE).replaceFirst(out, Regex.escapeReplacement("$next</body>"))
                    return WebResourceResponse(mime, "utf-8", ByteArrayInputStream(out.toByteArray()))
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url
                    if (url.scheme == "baxmax") {
                        if (currentChapter < book.chapters.lastIndex) latestChapter(currentChapter + 1, 0f)
                        return true
                    }
                    if (url.host == HOST) {
                        val path = File(root, Uri.decode(url.path ?: "").trimStart('/')).canonicalFile.relativeTo(root).path
                        val index = book.chapters.indexOf(path)
                        if (index >= 0) latestChapter(index, 0f)
                        return true
                    }
                    // Links to the web open in the browser, if there is one.
                    try {
                        view.context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: ActivityNotFoundException) {
                        // Nothing to open it with.
                    }
                    return true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    val f = restoreTo.floatValue
                    view.evaluateJavascript("window.__bxmRestore && window.__bxmRestore($f)", null)
                    // Images can change the height after load; settle once more.
                    view.postDelayed({ view.evaluateJavascript("window.__bxmRestore && window.__bxmRestore($f)", null) }, 350)
                }
            }
        }
    }
    DisposableEffect(webView) { onDispose { webView.destroy() } }

    // Reload when the chapter or the look changes, keeping the reading position.
    val loadKey = Triple(chapter, paper, fontScale)
    var loaded by remember { mutableStateOf<Triple<Int, Paper, Float>?>(null) }
    LaunchedEffect(loadKey) {
        if (loaded == loadKey) return@LaunchedEffect
        val sameChapter = loaded?.first == chapter
        restoreTo.floatValue = if (sameChapter) offset else startOffset
        offset = restoreTo.floatValue
        loaded = loadKey
        webView.setBackgroundColor(paper.background.toArgb())
        val path = book.chapters.getOrNull(chapter) ?: return@LaunchedEffect
        webView.loadUrl("https://$HOST/" + path.split('/').joinToString("/") { Uri.encode(it) })
    }

    // Jump inside the current chapter (bookmarks).
    LaunchedEffect(seekTo) {
        val f = seekTo ?: return@LaunchedEffect
        restoreTo.floatValue = f
        webView.evaluateJavascript("window.__bxmRestore && window.__bxmRestore($f)", null)
        onSeeked()
    }

    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
}
