package com.seventyfivehard.tracker.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** True when the phone's "Remove animations" setting is on. */
@Composable
fun reducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * The background behind every screen: the theme colour with three soft glows (violet, cyan, pink)
 * drifting on a slow loop. Updates about 15 times a second and stops while the app is hidden;
 * holds still when the phone asks for reduced motion.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.background
    val glows = MaterialTheme.tones.aurora
    val still = reducedMotion()
    var phase by remember { mutableFloatStateOf(0.15f) }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        while (true) {
            delay(66)
            // withFrameMillis suspends while no frames are drawn, so nothing runs in the background.
            withFrameMillis { ms -> phase = (ms % PERIOD_MS) / PERIOD_MS.toFloat() }
        }
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(base)
        val a = phase * 2 * PI.toFloat()
        val w = size.width
        val h = size.height
        fun glow(color: Color, cx: Float, cy: Float, radius: Float) {
            val center = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
        }
        glow(glows[0], w * (0.10f + 0.18f * cos(a)), h * (0.06f + 0.05f * sin(a)), w * 0.95f)
        glow(glows[1], w * (0.95f + 0.12f * sin(a * 2)), h * (0.30f + 0.08f * cos(a)), w * 0.80f)
        glow(glows[2], w * (0.35f + 0.20f * sin(a)), h * (0.88f + 0.05f * cos(a * 2)), w * 0.90f)
    }
}

private const val PERIOD_MS = 40_000L
