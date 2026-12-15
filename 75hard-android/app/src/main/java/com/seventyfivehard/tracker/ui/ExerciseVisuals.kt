package com.seventyfivehard.tracker.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.ExerciseMedia
import com.seventyfivehard.tracker.program.FigureKind
import com.seventyfivehard.tracker.program.Media
import com.seventyfivehard.tracker.program.mediaMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val FRAME_MS = 800L

/**
 * The start and end frames crossfading every 0.8 s, which reads as a looped rep.
 * Tap to pause or resume.
 */
@Composable
fun ExerciseAnimation(exerciseId: String, modifier: Modifier = Modifier) {
    var paused by remember { mutableStateOf(false) }
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(paused) {
        while (!paused) {
            delay(FRAME_MS)
            frame = 1 - frame
        }
    }
    val second by animateFloatAsState(if (frame == 1) 1f else 0f, tween(350), label = "frame")
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(3f / 2f)
            .clip(MaterialTheme.shapes.large)
            .background(Color.White)
            .clickable { paused = !paused },
    ) {
        when (val media = com.seventyfivehard.tracker.program.Library.media(exerciseId)) {
            is Media.Dataset -> DatasetFrames(media.id, second)
            is Media.Figure -> FigureFrames(media.kind, second)
            null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.FitnessCenter, null, tint = Color(0xFF8E8BA8), modifier = Modifier.size(40.dp))
                Text("No demo for this one", color = Color(0xFF6B6890), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (paused) {
            Icon(
                Icons.Filled.Pause, "Paused", tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), MaterialTheme.shapes.small).padding(4.dp),
            )
        }
    }
}

/** A small still picture of an exercise for lists: its start frame, a drawn figure, or an icon. */
@Composable
fun ExerciseThumb(exerciseId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(Color.White), contentAlignment = Alignment.Center) {
        when (val media = com.seventyfivehard.tracker.program.Library.media(exerciseId)) {
            is Media.Dataset -> {
                val bmp by produceState<Bitmap?>(null, media.id) { value = withContext(Dispatchers.IO) { ExerciseMedia.thumb(context, media.id) } }
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            is Media.Figure -> FigureFrames(media.kind, 0f)
            null -> Icon(Icons.Filled.FitnessCenter, null, tint = Color(0xFF8E8BA8), modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun DatasetFrames(id: String, second: Float) {
    val context = LocalContext.current
    val frames by produceState<Pair<Bitmap?, Bitmap?>>(null to null, id) {
        value = withContext(Dispatchers.IO) { ExerciseMedia.frame(context, id, 0) to ExerciseMedia.frame(context, id, 1) }
    }
    val (a, b) = frames
    Box(Modifier.fillMaxSize()) {
        a?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().alpha(1f - second), contentScale = ContentScale.Fit) }
        b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().alpha(second), contentScale = ContentScale.Fit) }
    }
}

// ------------------------------------------------------------------ drawn fallbacks

/** A stick-figure pose on a 100 x 66 canvas: joints joined by limbs, plus props (floor, wall, bar…). */
private class Pose(
    val head: Offset,
    val limbs: List<Pair<Offset, Offset>>,
    val props: List<Pair<Offset, Offset>> = emptyList(),
    val roller: Offset? = null,
)

private fun o(x: Float, y: Float) = Offset(x, y)
private infix fun Offset.to2(other: Offset) = Pair(this, other)

private fun poses(kind: FigureKind): Pair<Pose, Pose> = when (kind) {
    FigureKind.DEAD_HANG -> {
        val bar = listOf(o(25f, 6f) to2 o(75f, 6f))
        fun hang(drop: Float) = Pose(
            head = o(50f, 20f + drop),
            limbs = listOf(
                o(42f, 6f) to2 o(44f, 27f + drop), o(58f, 6f) to2 o(56f, 27f + drop),
                o(50f, 25f + drop) to2 o(50f, 46f + drop),
                o(50f, 46f + drop) to2 o(46f, 62f), o(50f, 46f + drop) to2 o(54f, 62f),
            ),
            props = bar,
        )
        hang(0f) to hang(2f)
    }
    FigureKind.HOLLOW_HOLD -> {
        val floor = listOf(o(5f, 58f) to2 o(95f, 58f))
        Pose(o(18f, 53f), listOf(o(23f, 55f) to2 o(55f, 55f), o(55f, 55f) to2 o(88f, 55f), o(23f, 55f) to2 o(8f, 55f)), floor) to
            Pose(o(22f, 44f), listOf(o(26f, 47f) to2 o(55f, 55f), o(55f, 55f) to2 o(85f, 44f), o(26f, 47f) to2 o(12f, 38f)), floor)
    }
    FigureKind.CHIN_TUCK -> {
        fun neck(dx: Float) = Pose(
            head = o(52f + dx, 18f),
            limbs = listOf(o(48f, 30f) to2 o(50f + dx, 25f), o(48f, 30f) to2 o(48f, 62f), o(48f, 34f) to2 o(44f, 52f)),
        )
        neck(8f) to neck(0f)
    }
    FigureKind.WALL_SLIDE -> {
        val wall = listOf(o(15f, 2f) to2 o(15f, 64f), o(85f, 2f) to2 o(85f, 64f))
        val body = listOf(o(50f, 22f) to2 o(50f, 46f), o(50f, 46f) to2 o(44f, 64f), o(50f, 46f) to2 o(56f, 64f))
        Pose(o(50f, 14f), body + listOf(o(50f, 25f) to2 o(36f, 27f), o(36f, 27f) to2 o(36f, 14f), o(50f, 25f) to2 o(64f, 27f), o(64f, 27f) to2 o(64f, 14f)), wall) to
            Pose(o(50f, 14f), body + listOf(o(50f, 25f) to2 o(38f, 14f), o(38f, 14f) to2 o(32f, 2f), o(50f, 25f) to2 o(62f, 14f), o(62f, 14f) to2 o(68f, 2f)), wall)
    }
    FigureKind.OPEN_BOOK -> {
        val floor = listOf(o(5f, 60f) to2 o(95f, 60f))
        val base = listOf(o(30f, 50f) to2 o(60f, 52f), o(60f, 52f) to2 o(70f, 40f), o(70f, 40f) to2 o(82f, 52f))
        Pose(o(22f, 46f), base + listOf(o(32f, 50f) to2 o(48f, 40f), o(32f, 50f) to2 o(48f, 42f)), floor) to
            Pose(o(22f, 46f), base + listOf(o(32f, 50f) to2 o(48f, 42f), o(32f, 50f) to2 o(18f, 30f)), floor)
    }
    FigureKind.THORACIC_EXTENSION -> {
        val floor = listOf(o(5f, 60f) to2 o(95f, 60f))
        val legs = listOf(o(50f, 52f) to2 o(68f, 38f), o(68f, 38f) to2 o(80f, 58f))
        Pose(o(22f, 40f), legs + listOf(o(28f, 44f) to2 o(50f, 52f), o(26f, 40f) to2 o(20f, 32f)), floor, roller = o(36f, 53f)) to
            Pose(o(19f, 50f), legs + listOf(o(26f, 50f) to2 o(50f, 52f), o(24f, 48f) to2 o(16f, 42f)), floor, roller = o(36f, 53f))
    }
    FigureKind.PELVIC -> Pose(o(50f, 33f), emptyList()) to Pose(o(50f, 33f), emptyList())
}

@Composable
private fun FigureFrames(kind: FigureKind, second: Float) {
    val ink = Color(0xFF26262B)
    val accent = Palette.Fire
    val (a, b) = remember(kind) { poses(kind) }
    Canvas(Modifier.fillMaxSize().padding(12.dp)) {
        if (kind == FigureKind.PELVIC) {
            // Squeeze and release: a ring that tightens and opens.
            val r = size.minDimension * (0.18f + 0.14f * (1f - second))
            drawCircle(accent.copy(alpha = 0.25f), r * 1.5f, center)
            drawCircle(accent, r, center, style = Stroke(width = size.minDimension * 0.05f))
            return@Canvas
        }
        drawPose(a, ink, 1f - second)
        drawPose(b, ink, second)
    }
}

private fun DrawScope.drawPose(p: Pose, ink: Color, alpha: Float) {
    if (alpha <= 0.01f) return
    val sx = size.width / 100f
    val sy = size.height / 66f
    val s = minOf(sx, sy)
    val ox = (size.width - 100f * s) / 2f
    val oy = (size.height - 66f * s) / 2f
    fun map(pt: Offset) = Offset(ox + pt.x * s, oy + pt.y * s)
    p.props.forEach { (from, to) -> drawLine(Color(0xFFB0B0B8).copy(alpha = alpha), map(from), map(to), 2.5f * s, StrokeCap.Round) }
    p.roller?.let { drawCircle(Palette.Water.copy(alpha = alpha), 6f * s, map(it)) }
    p.limbs.forEach { (from, to) -> drawLine(ink.copy(alpha = alpha), map(from), map(to), 3.2f * s, StrokeCap.Round) }
    drawCircle(ink.copy(alpha = alpha), 5f * s, map(p.head))
}
