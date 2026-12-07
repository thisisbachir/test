package com.seventyfivehard.tracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipInputStream

/** Books live in app-private storage: files/books/<id>.pdf, or files/books/<id>/ for an unpacked EPUB. */
object Books {
    const val CHARS_PER_PAGE = 1500

    fun dir(context: Context): File = File(context.filesDir, "books").apply { mkdirs() }

    fun file(context: Context, book: Book): File = File(dir(context), book.file)

    fun exists(context: Context, book: Book): Boolean = file(context, book).exists()

    fun coverFile(context: Context, book: Book): File = File(dir(context), "${book.id}-cover.png")

    fun delete(context: Context, book: Book) {
        file(context, book).deleteRecursively()
        coverFile(context, book).delete()
    }

    /** Copies a picked file into the app and reads its metadata. Throws with a readable message on failure. */
    fun import(context: Context, source: Uri, today: LocalDate): Book {
        val name = displayName(context, source) ?: "Book"
        val mime = context.contentResolver.getType(source) ?: ""
        val isEpub = name.endsWith(".epub", true) || mime == "application/epub+zip"
        val isPdf = name.endsWith(".pdf", true) || mime == "application/pdf"
        val id = System.currentTimeMillis()
        val fallbackTitle = name.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Untitled" }
        return when {
            isPdf -> importPdf(context, source, id, fallbackTitle, today)
            isEpub -> importEpub(context, source, id, fallbackTitle, today)
            else -> error("Only PDF and EPUB files can be opened")
        }
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    // ------------------------------------------------------------------ PDF

    private fun importPdf(context: Context, source: Uri, id: Long, title: String, today: LocalDate): Book {
        val target = File(dir(context), "$id.pdf")
        val input = context.contentResolver.openInputStream(source) ?: error("Can't read that file")
        input.use { i -> target.outputStream().use { i.copyTo(it) } }
        val pages = try {
            ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { r ->
                    if (r.pageCount > 0) r.openPage(0).use { page ->
                        val w = 360
                        val h = (w.toFloat() * page.height / page.width).toInt().coerceIn(1, 1200)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        File(dir(context), "$id-cover.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
                        bmp.recycle()
                    }
                    r.pageCount
                }
            }
        } catch (e: Exception) {
            target.delete()
            error("This PDF can't be opened (it may be password protected)")
        }
        return Book(id = id, title = title, format = BookFormat.PDF, file = target.name, pages = pages, addedOn = today.toString())
    }

    // ------------------------------------------------------------------ EPUB

    private fun importEpub(context: Context, source: Uri, id: Long, fallbackTitle: String, today: LocalDate): Book {
        val folder = File(dir(context), "$id")
        folder.mkdirs()
        try {
            val input = context.contentResolver.openInputStream(source) ?: error("Can't read that file")
            unzip(input, folder)
            val (book, coverPath) = readEpub(folder, id, fallbackTitle, today)
            coverPath?.let { makeEpubCover(context, it, id) }
            return book
        } catch (e: Exception) {
            folder.deleteRecursively()
            throw IllegalStateException(e.message ?: "This EPUB can't be opened")
        }
    }

    private fun unzip(input: java.io.InputStream, folder: File) {
        val root = folder.canonicalPath + File.separator
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(folder, entry.name)
                // Refuse entries that would land outside the book's folder.
                if (!out.canonicalPath.startsWith(root)) continue
                if (entry.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    private class Item(val href: String, val mediaType: String, val properties: String)

    /** The book plus the path of its cover image, if it has one. */
    private fun readEpub(folder: File, id: Long, fallbackTitle: String, today: LocalDate): Pair<Book, String?> {
        val container = File(folder, "META-INF/container.xml")
        if (!container.exists()) error("This file isn't a valid EPUB")
        var opfPath: String? = null
        parse(container) { p -> if (p.name == "rootfile") opfPath = opfPath ?: p.getAttributeValue(null, "full-path") }
        val opf = File(folder, opfPath ?: error("This EPUB has no package file"))
        val base = opf.parentFile ?: folder
        val items = mutableMapOf<String, Item>()
        val spine = mutableListOf<String>()
        var title: String? = null
        var author: String? = null
        var coverId: String? = null
        var tocId: String? = null
        parse(opf) { p ->
            when (p.name) {
                "title" -> if (title == null) title = p.nextText().trim().ifBlank { null }
                "creator" -> if (author == null) author = p.nextText().trim().ifBlank { null }
                "meta" -> if (p.getAttributeValue(null, "name") == "cover") coverId = p.getAttributeValue(null, "content")
                "item" -> {
                    val itemId = p.getAttributeValue(null, "id") ?: return@parse
                    items[itemId] = Item(
                        p.getAttributeValue(null, "href") ?: return@parse,
                        p.getAttributeValue(null, "media-type") ?: "",
                        p.getAttributeValue(null, "properties") ?: "",
                    )
                }
                "spine" -> tocId = p.getAttributeValue(null, "toc")
                "itemref" -> p.getAttributeValue(null, "idref")?.let { spine += it }
            }
        }
        fun rel(href: String): String = File(base, Uri.decode(href.substringBefore('#'))).relativeTo(folder).path
        val chapters = spine.mapNotNull { items[it] }.filter { it.mediaType.contains("html") }.map { rel(it.href) }
            .filter { File(folder, it).exists() }
        if (chapters.isEmpty()) error("This EPUB has no readable chapters")
        val chars = chapters.map { textLength(File(folder, it)) }

        // Cover: EPUB 3 "cover-image" property, or the EPUB 2 <meta name="cover">.
        val cover = items.values.firstOrNull { "cover-image" in it.properties } ?: coverId?.let { items[it] }
        val coverPath = cover?.takeIf { it.mediaType.startsWith("image") }?.let { File(folder, rel(it.href)).path }

        // Table of contents: EPUB 3 nav document, else the EPUB 2 NCX.
        val navItem = items.values.firstOrNull { "nav" in it.properties.split(' ') }
        val ncxItem = tocId?.let { items[it] } ?: items.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
        val rawToc: List<Pair<String, String>> = try {
            when {
                navItem != null -> readNav(File(folder, rel(navItem.href)))
                ncxItem != null -> readNcx(File(folder, rel(ncxItem.href)))
                else -> emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
        val toc = rawToc.mapNotNull { (label, file) ->
            val path = if (file.isEmpty()) null else file
            val index = chapters.indexOf(path)
            if (index >= 0 && label.isNotBlank()) TocEntry(label, index) else null
        }

        return Book(
            id = id,
            title = title ?: fallbackTitle,
            author = author ?: "",
            format = BookFormat.EPUB,
            file = folder.name,
            pages = (chars.sum() / CHARS_PER_PAGE).coerceAtLeast(1),
            chapterChars = chars,
            chapters = chapters,
            toc = toc,
            addedOn = today.toString(),
        ) to coverPath
    }

    private fun makeEpubCover(context: Context, path: String, id: Long) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= 360) sample *= 2
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return
        File(dir(context), "$id-cover.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        bmp.recycle()
    }

    /** Visible text length of an (X)HTML file. */
    private fun textLength(file: File): Int {
        val html = try { file.readText() } catch (e: Exception) { return 0 }
        val body = html.substringAfter("<body", html)
        return body.replace(Regex("<[^>]*>"), " ").replace(Regex("&[a-zA-Z#0-9]+;"), "x").replace(Regex("\\s+"), " ").trim().length
    }

    /** Returns (label, chapter path relative to the book folder). */
    private fun readNcx(file: File): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var label: String? = null
        parse(file) { p ->
            when (p.name) {
                "text" -> label = p.nextText().trim()
                "content" -> {
                    val src = p.getAttributeValue(null, "src") ?: return@parse
                    out += (label ?: "") to resolve(file, src)
                    label = null
                }
            }
        }
        return out
    }

    private fun readNav(file: File): List<Pair<String, String>> {
        val html = file.readText()
        // Only the <nav epub:type="toc"> block, if there are several navs.
        val tocBlock = Regex("<nav[^>]*toc[^>]*>([\\s\\S]*?)</nav>").find(html)?.groupValues?.get(1) ?: html
        return Regex("<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>").findAll(tocBlock).map { m ->
            m.groupValues[2].replace(Regex("<[^>]*>"), "").replace(Regex("\\s+"), " ").trim() to resolve(file, m.groupValues[1])
        }.toList()
    }

    private fun resolve(from: File, href: String): String {
        val book = generateSequence(from.parentFile) { it.parentFile }.firstOrNull { File(it, "META-INF").exists() } ?: from.parentFile!!
        val target = File(from.parentFile, Uri.decode(href.substringBefore('#'))).canonicalFile
        return target.relativeTo(book.canonicalFile).path
    }

    private fun parse(file: File, onStart: (XmlPullParser) -> Unit) {
        file.inputStream().use { input ->
            val p = Xml.newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            p.setInput(input, null)
            while (true) {
                val event = try { p.next() } catch (e: Exception) { break }
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event == XmlPullParser.START_TAG) {
                    try { onStart(p) } catch (e: Exception) { /* skip a malformed element */ }
                }
            }
        }
    }

    // ------------------------------------------------------------------ positions and pages

    /** Characters before the reading position in an EPUB. */
    fun epubChars(book: Book, chapter: Int, offset: Float): Int =
        book.chapterChars.take(chapter.coerceAtLeast(0)).sum() + ((book.chapterChars.getOrNull(chapter) ?: 0) * offset).toInt()

    /** 0..1 progress through the book. */
    fun progress(book: Book): Float = when (book.format) {
        BookFormat.PDF -> if (book.pages <= 1) 0f else book.position.toFloat() / (book.pages - 1)
        BookFormat.EPUB -> book.chapterChars.sum().takeIf { it > 0 }?.let { epubChars(book, book.position, book.offset).toFloat() / it } ?: 0f
    }.coerceIn(0f, 1f)

    /** Current page, 1-based. */
    fun currentPage(book: Book): Int = when (book.format) {
        BookFormat.PDF -> book.position + 1
        BookFormat.EPUB -> epubChars(book, book.position, book.offset) / CHARS_PER_PAGE + 1
    }.coerceAtMost(book.pages.coerceAtLeast(1))
}
