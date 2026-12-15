package com.seventyfivehard.tracker.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.seventyfivehard.tracker.R
import java.io.File

/**
 * A picture of a finished workout for social media: a headline, the routine, the date and a few
 * general numbers. No body or health data. Drawn on the phone; nothing is uploaded.
 */
object ShareCard {
    val HEADLINES = listOf("Workout done", "Dues paid", "Showed up", "Earned it", "One more in the bank")

    data class Spec(
        val headline: String,
        val routine: String,
        val date: String,
        /** value to label, e.g. "52 min" to "time". At most three are drawn. */
        val stats: List<Pair<String, String>>,
        /** One line under the stats, e.g. "New record: Back squat 85 kg × 8". */
        val note: String? = null,
        val story: Boolean = false,
        /** Your own photo as the background (center-cropped, darkened at the top and bottom). */
        val photo: Bitmap? = null,
    )

    private const val W = 1080

    fun render(context: Context, spec: Spec): Bitmap {
        val h = if (spec.story) 1920 else 1350
        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bold = ResourcesCompat.getFont(context, R.font.space_grotesk_bold) ?: Typeface.DEFAULT_BOLD
        val medium = ResourcesCompat.getFont(context, R.font.space_grotesk_medium) ?: Typeface.DEFAULT

        // Night background with soft violet, cyan and pink glows: the app's holographic look.
        c.drawColor(0xFF0B0A1F.toInt())
        fun glow(x: Float, y: Float, r: Float, color: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(x, y, r, intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        val photo = spec.photo
        if (photo != null) {
            // Fill the card with the photo, cropped to the middle.
            val scale = maxOf(W.toFloat() / photo.width, h.toFloat() / photo.height)
            val dw = photo.width * scale
            val dh = photo.height * scale
            val dst = RectF((W - dw) / 2f, (h - dh) / 2f, (W + dw) / 2f, (h + dh) / 2f)
            c.drawBitmap(photo, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            c.drawColor(0x400B0A1F) // a light overall dim, so pale photos don't wash out the words
            // Dark at the top and bottom so the words stay readable; a hint of the app's colours.
            val shade = Paint()
            shade.shader = LinearGradient(0f, 0f, 0f, h * 0.5f, intArrayOf(0xCC0B0A1F.toInt(), 0x000B0A1F), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, W.toFloat(), h * 0.5f, shade)
            shade.shader = LinearGradient(0f, h * 0.45f, 0f, h.toFloat(), intArrayOf(0x000B0A1F, 0xE60B0A1F.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.45f, W.toFloat(), h.toFloat(), shade)
            glow(W * 0.1f, h * 0.05f, 600f, 0x557C3AED)
        } else {
            glow(W * 0.15f, h * 0.12f, 720f, 0x997C3AED.toInt())
            glow(W * 0.95f, h * 0.45f, 640f, 0x660E7FA8.toInt())
            glow(W * 0.30f, h * 0.95f, 700f, 0x55F472B6.toInt())
        }

        // Over a photo, every word gets a soft shadow.
        fun Paint.shadowIfPhoto(): Paint = apply { if (spec.photo != null) setShadowLayer(14f, 0f, 3f, 0x99000000.toInt()) }
        val pad = 88f
        val textW = W - 2 * pad
        val top = if (spec.story) 360f else 150f
        // Laid out from the bottom up so nothing can overlap: wordmark, record note, stats.
        val markY = h - (if (spec.story) 200f else 100f)
        val boxH = 230f
        val stats = spec.stats.take(3)
        val storyTop = spec.story && spec.photo == null
        val noteY0 = spec.note?.let { markY - 100f }
        val boxBottom = (noteY0?.let { it - 70f } ?: (markY - 90f))
        val boxTop = if (stats.isEmpty()) boxBottom else if (storyTop) minOf(h * 0.58f, boxBottom - boxH) else boxBottom - boxH
        val noteY = if (storyTop && stats.isNotEmpty()) spec.note?.let { boxTop + boxH + 80f } else noteY0

        // Thin holographic bar above the headline.
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(pad, 0f, pad + 220f, 0f, intArrayOf(0xFFA78BFA.toInt(), 0xFF22D3EE.toInt(), 0xFFF472B6.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(pad, top, pad + 220f, top + 12f), 6f, 6f, bar)

        // Headline: big, upper case, sized to fit, gradient fill, up to two lines.
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; letterSpacing = -0.02f }
        val words = spec.headline.trim().uppercase().ifEmpty { "WORKOUT DONE" }
        val lines = splitInTwo(words, head, textW)
        var size = 190f
        head.textSize = size
        // Headline block height for a size: bar gap, lines, then routine and date.
        fun headerBottom(sz: Float) = top + 70f + sz * 0.85f + lines.size * sz * 0.98f + 88f
        while (size > 70f && (lines.any { head.measureText(it) > textW } || headerBottom(size) > boxTop - 60f)) { size -= 4f; head.textSize = size }
        var y = top + 70f + size * 0.85f
        // Over a photo, a soft dark copy behind the headline (a shadow layer would take the gradient's colour).
        val headShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; letterSpacing = -0.02f; color = 0x8C000000.toInt()
            maskFilter = android.graphics.BlurMaskFilter(18f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        lines.forEach { line ->
            if (spec.photo != null) { headShadow.textSize = head.textSize; c.drawText(line, pad, y + 6f, headShadow) }
            head.shader = LinearGradient(pad, y - size, pad + textW, y, intArrayOf(0xFFFFFFFF.toInt(), 0xFFE9D5FF.toInt(), 0xFFA5F3FC.toInt()), null, Shader.TileMode.CLAMP)
            c.drawText(line, pad, y, head)
            y += size * 0.98f
        }

        // Routine and date.
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 46f; color = 0xCCFFFFFF.toInt() }.shadowIfPhoto()
        y += 30f
        c.drawText(ellipsize(spec.routine, sub, textW), pad, y, sub)
        sub.textSize = 38f; sub.color = if (spec.photo != null) 0xDDFFFFFF.toInt() else 0x99FFFFFF.toInt()
        y += 58f
        c.drawText(spec.date, pad, y, sub)

        // Stats in glass boxes.
        if (stats.isNotEmpty()) {
            val gap = 24f
            val boxW = (textW - gap * (stats.size - 1)) / stats.size
            val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1AFFFFFF }
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f; color = 0x40FFFFFF }
            val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; color = 0xFFFFFFFF.toInt() }
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 34f; color = 0xB3FFFFFF.toInt() }
            stats.forEachIndexed { i, (v, l) ->
                val x = pad + i * (boxW + gap)
                val r = RectF(x, boxTop, x + boxW, boxTop + boxH)
                c.drawRoundRect(r, 36f, 36f, glass)
                c.drawRoundRect(r, 36f, 36f, edge)
                value.textSize = 76f
                while (value.textSize > 36f && value.measureText(v) > boxW - 56f) value.textSize -= 2f
                c.drawText(v, x + 28f, boxTop + 112f, value)
                c.drawText(ellipsize(l, label, boxW - 56f), x + 28f, boxTop + 180f, label)
            }
        }
        if (spec.note != null && noteY != null) {
            val note = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 38f; color = 0xFFFDE68A.toInt() }.shadowIfPhoto()
            c.drawText(ellipsize(spec.note, note, textW), pad, noteY, note)
        }

        // Wordmark.
        val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = 40f; color = 0xE6FFFFFF.toInt(); letterSpacing = 0.18f }.shadowIfPhoto()
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(pad, 0f, pad + 26f, 0f, intArrayOf(0xFFA78BFA.toInt(), 0xFF22D3EE.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawCircle(pad + 13f, markY - 14f, 13f, dot)
        c.drawText("BAXMAX", pad + 44f, markY, mark)
        return bmp
    }

    /** One line if it fits at a large size, else two balanced lines. */
    private fun splitInTwo(text: String, p: Paint, width: Float): List<String> {
        p.textSize = 150f
        if (p.measureText(text) <= width || !text.contains(' ')) return listOf(text)
        val words = text.split(' ')
        var best = listOf(text)
        var bestDiff = Float.MAX_VALUE
        for (i in 1 until words.size) {
            val a = words.take(i).joinToString(" ")
            val b = words.drop(i).joinToString(" ")
            val diff = kotlin.math.abs(p.measureText(a) - p.measureText(b))
            if (diff < bestDiff) { bestDiff = diff; best = listOf(a, b) }
        }
        return best
    }

    private fun ellipsize(text: String, p: Paint, width: Float): String {
        if (p.measureText(text) <= width) return text
        var t = text
        while (t.isNotEmpty() && p.measureText("$t…") > width) t = t.dropLast(1)
        return "$t…"
    }

    private fun file(context: Context, bmp: Bitmap): File {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return File(dir, "baxmax-workout-${System.currentTimeMillis()}.png").also { f ->
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Opens the share sheet (Instagram, WeChat, WhatsApp…) with the picture. */
    fun share(context: Context, bmp: Bitmap) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file(context, bmp))
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share workout").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Saves to Pictures/BaxMax. Returns false on Android 9 and older, where sharing is the way. */
    fun saveToGallery(context: Context, bmp: Bitmap): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "baxmax-workout-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BaxMax")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: return false
        return true
    }
}
