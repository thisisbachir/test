package com.seventyfivehard.tracker.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A .zip with tracker.json plus every progress photo and book, for moving to a new phone. */
object Backup {
    private const val DATA_ENTRY = "tracker.json"
    private const val PHOTO_PREFIX = "photos/"
    private const val BOOK_PREFIX = "books/"

    fun export(context: Context, repo: TrackerRepository, target: Uri) {
        val out = context.contentResolver.openOutputStream(target) ?: error("Can't write to that location")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            val data = repo.encode(pretty = true)
            // Retention stays on this phone unless the user opted in.
            val text = if (repo.data.value.settings.backupIncludesRetention) data else Migration.withoutKey(data, "retention")
            zip.write(text.encodeToByteArray())
            zip.closeEntry()
            Photos.dir(context).listFiles()?.filter { it.isFile }?.forEach { photo ->
                zip.putNextEntry(ZipEntry(PHOTO_PREFIX + photo.name))
                photo.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            val books = Books.dir(context)
            books.walkTopDown().filter { it.isFile }.forEach { file ->
                zip.putNextEntry(ZipEntry(BOOK_PREFIX + file.relativeTo(books).invariantSeparatorsPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun import(context: Context, repo: TrackerRepository, source: Uri): AppData {
        val input = context.contentResolver.openInputStream(source) ?: error("Can't read that file")
        var data: AppData? = null
        val photosDir = Photos.dir(context)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.isDirectory -> Unit
                    entry.name == DATA_ENTRY -> {
                        val text = zip.readBytes().decodeToString()
                        val decoded = repo.decode(text)
                        // A backup without retention keeps what this phone already has.
                        data = if (Migration.hasKey(text, "retention")) decoded
                        else decoded.copy(retention = repo.data.value.retention)
                    }
                    entry.name.startsWith(BOOK_PREFIX) -> {
                        val books = Books.dir(context)
                        val out = File(books, entry.name.removePrefix(BOOK_PREFIX))
                        // Only accept entries that stay inside the books folder.
                        if (out.canonicalPath.startsWith(books.canonicalPath + File.separator)) {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    }
                    entry.name.startsWith(PHOTO_PREFIX) -> {
                        // Only take the bare file name so entries can't escape the photos folder.
                        val name = File(entry.name).name
                        if (name.isNotBlank() && !name.startsWith(".")) {
                            File(photosDir, name).outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        val restored = data ?: error("This isn't a 75 Hard backup (no $DATA_ENTRY inside)")
        repo.replaceAll(restored)
        return restored
    }
}
