package com.seventyfivehard.tracker.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

/** Temporary meal photos for AI scans, kept in the cache and deleted after the scan. */
object MealPhotos {
    fun dir(context: Context): File = File(context.cacheDir, "meals").apply { mkdirs() }

    fun newFile(context: Context): File = File(dir(context), "meal-${System.currentTimeMillis()}.jpg")

    fun copyFrom(context: Context, source: Uri): File? {
        val target = newFile(context)
        return try {
            context.contentResolver.openInputStream(source)?.use { input -> target.outputStream().use { input.copyTo(it) } } ?: return null
            target
        } catch (e: Exception) {
            target.delete()
            null
        }
    }

    /** A 1024 px JPEG: plenty for the model and about 10x cheaper than a full-size photo. Call off the main thread. */
    fun jpegForScan(file: File): ByteArray? {
        val bitmap = Photos.loadBitmap(file, 1024) ?: return null
        val scale = 1024f / maxOf(bitmap.width, bitmap.height)
        val sized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        return ByteArrayOutputStream().use { out ->
            sized.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
    }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }
}

/** The OpenRouter key: app-private, outside tracker.json, so it's never in backups or exports. */
object AiKey {
    private fun prefs(context: Context) = context.getSharedPreferences("openrouter", Context.MODE_PRIVATE)

    fun get(context: Context): String = prefs(context).getString("key", "") ?: ""

    fun set(context: Context, key: String) = prefs(context).edit().putString("key", key.trim()).apply()
}
