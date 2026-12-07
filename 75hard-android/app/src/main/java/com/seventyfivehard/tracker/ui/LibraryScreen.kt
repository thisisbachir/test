package com.seventyfivehard.tracker.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Book
import com.seventyfivehard.tracker.data.BookFormat
import com.seventyfivehard.tracker.data.Books
import com.seventyfivehard.tracker.domain.Life
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

private val BOOK_TYPES = arrayOf("application/pdf", "application/epub+zip", "application/octet-stream")

@Composable
fun LibraryScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBook(uri) { id -> nav.push(Routes.reader(id)) }
    }
    val books = data.reading.books
    val current = books.filter { !it.finished }.maxByOrNull { it.lastOpened ?: it.addedOn }
    TabPage(
        "Reading",
        modifier,
        subtitle = "Your library",
        action = {
            FilledTonalButton(onClick = { picker.launch(BOOK_TYPES) }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add book")
            }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        ReadingGoalCard(vm, data, today)

        if (books.isEmpty()) {
            Panel {
                EmptyState(
                    Icons.AutoMirrored.Filled.MenuBook,
                    "No books yet",
                    "Add a PDF or EPUB from your phone. It's copied into the app, so it opens offline and stays private.",
                    action = "Add a book",
                    onAction = { picker.launch(BOOK_TYPES) },
                )
            }
            return@TabPage
        }

        if (current != null) {
            SectionLabel("Continue reading")
            Panel(onClick = { nav.push(Routes.reader(current.id)) }) {
                Row {
                    BookCover(current, Modifier.width(84.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(current.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (current.author.isNotBlank()) {
                            Text(current.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Spacer(Modifier.height(12.dp))
                        val progress = Books.progress(current)
                        Bar(progress, color = MaterialTheme.tones.warning, height = 6.dp)
                        Text(
                            "${positionLabel(current)} · ${(progress * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                BigButton("Continue reading", { nav.push(Routes.reader(current.id)) }, icon = Icons.AutoMirrored.Filled.MenuBook)
            }
        }

        val reading = books.filter { !it.finished }.sortedByDescending { it.lastOpened ?: it.addedOn }
        val finished = books.filter { it.finished }
        if (reading.isNotEmpty()) {
            SectionLabel("Library · ${reading.size}")
            BookGrid(vm, reading)
        }
        if (finished.isNotEmpty()) {
            SectionLabel("Finished · ${finished.size}")
            BookGrid(vm, finished)
        }
        Text(
            "Tip: press and hold a book to mark it finished or remove it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

fun positionLabel(book: Book): String = when (book.format) {
    BookFormat.PDF -> "Page ${book.position + 1} of ${book.pages}"
    BookFormat.EPUB -> "About page ${Books.currentPage(book)} of ${book.pages}"
}

@Composable
private fun ReadingGoalCard(vm: TrackerViewModel, data: AppData, today: LocalDate) {
    val goal = data.reading.dailyGoal
    val pages = Life.readingPages(data, today)
    val monday = Life.weekStart(today)
    val week = (0..6).sumOf { Life.readingPages(data, monday.plusDays(it.toLong())) }
    val met = pages >= goal
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(pages.toFloat() / goal.coerceAtLeast(1), size = 72.dp, stroke = 8.dp,
                color = if (met) MaterialTheme.tones.success else MaterialTheme.tones.warning) {
                Text("$pages", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(if (met) "Goal reached today" else "${goal - pages} pages to go today", style = MaterialTheme.typography.titleMedium)
                Text("$week pages this week · counted as you read", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Daily goal", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedIconButton(onClick = { vm.updateReading { it.copy(dailyGoal = (it.dailyGoal - 5).coerceAtLeast(5)) } }, Modifier.size(36.dp)) {
                Icon(Icons.Filled.Remove, "Lower goal", Modifier.size(18.dp))
            }
            Text("$goal pages", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp))
            OutlinedIconButton(onClick = { vm.updateReading { it.copy(dailyGoal = (it.dailyGoal + 5).coerceAtMost(200)) } }, Modifier.size(36.dp)) {
                Icon(Icons.Filled.Add, "Raise goal", Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookGrid(vm: TrackerViewModel, books: List<Book>) {
    val nav = LocalNav.current
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var confirmRemove by remember { mutableStateOf<Book?>(null) }
    books.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 16.dp)) {
            row.forEach { book ->
                Box(Modifier.weight(1f)) {
                    Column(
                        Modifier
                            .clip(MaterialTheme.shapes.small)
                            .combinedClickable(onClick = { nav.push(Routes.reader(book.id)) }, onLongClick = { menuFor = book.id }),
                    ) {
                        BookCover(book, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text(book.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (book.finished) "Finished" else "${(Books.progress(book) * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menuFor == book.id, onDismissRequest = { menuFor = null }) {
                        DropdownMenuItem(
                            text = { Text(if (book.finished) "Mark as not finished" else "Mark as finished") },
                            leadingIcon = { Icon(Icons.Filled.CheckCircle, null) },
                            onClick = { vm.updateBook(book.id) { it.copy(finished = !it.finished) }; menuFor = null },
                        )
                        DropdownMenuItem(
                            text = { Text("Remove from library") },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, null) },
                            onClick = { confirmRemove = book; menuFor = null },
                        )
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    confirmRemove?.let { book ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove “${book.title}”?") },
            text = { Text("The file is deleted from the app. Pages you've read stay in your history.") },
            confirmButton = { TextButton(onClick = { vm.removeBook(book.id); confirmRemove = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

/** The book's cover image, or a generated one with its title when there is none. */
@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cover by produceState<Bitmap?>(null, book.id) {
        value = withContext(Dispatchers.IO) {
            Books.coverFile(context, book).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        }
    }
    val shape = MaterialTheme.shapes.small
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        val bmp = cover
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = book.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            val hue = ((book.title.hashCode() and 0x7fffffff) % 360).toFloat()
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.hsv(hue, 0.45f, 0.55f), Color.hsv((hue + 30) % 360, 0.55f, 0.35f))))
                    .padding(10.dp),
            ) {
                Text(book.title, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 5, overflow = TextOverflow.Ellipsis)
                Text(
                    book.format.name,
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}
