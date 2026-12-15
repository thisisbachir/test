package com.seventyfivehard.tracker.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NoDrinks
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.Photos
import com.seventyfivehard.tracker.domain.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

val Task.icon: ImageVector
    get() = when (this) {
        Task.WORKOUT_1 -> Icons.Filled.FitnessCenter
        Task.WORKOUT_2_OUTDOOR -> Icons.Filled.Park
        Task.DIET -> Icons.Filled.Restaurant
        Task.NO_ALCOHOL -> Icons.Filled.NoDrinks
        Task.WATER -> Icons.Filled.WaterDrop
        Task.READING -> Icons.Filled.MenuBook
        Task.PHOTO -> Icons.Filled.PhotoCamera
    }

val Task.accent: Color
    get() = when (this) {
        Task.WORKOUT_1 -> Palette.Fire
        Task.WORKOUT_2_OUTDOOR -> Palette.Outdoor
        Task.DIET -> Color(0xFFFF8A3D)
        Task.NO_ALCOHOL -> Color(0xFFFF5C8A)
        Task.WATER -> Palette.Water
        Task.READING -> Palette.Reading
        Task.PHOTO -> Palette.Photo
    }

/** Section title above a group of cards. Sentence case, clearly readable. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null, info: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (info != null) TermInfo(info)
        Spacer(Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.onSurface) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.large)
            .glassCard()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = accent, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/** Icon in a softly tinted circle: the leading visual of most rows. */
@Composable
fun IconBubble(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(tint.copy(alpha = if (MaterialTheme.tones.dark) 0.20f else 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

/**
 * A tappable list row: icon bubble, title, optional subtitle and trailing content.
 * Minimum height 64 dp so it's an easy target.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = { if (onClick != null) Chevron() },
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(MaterialTheme.shapes.medium)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IconBubble(icon, tint)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun Chevron() {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Thin divider between rows inside a card, inset past the icon. */
@Composable
fun RowDivider(inset: Dp = 54.dp) {
    HorizontalDivider(Modifier.padding(start = inset), color = MaterialTheme.colorScheme.outlineVariant)
}

/** Large round check target for habits and tasks. */
@Composable
fun CheckDot(done: Boolean, modifier: Modifier = Modifier, color: Color = MaterialTheme.tones.success) {
    Box(
        modifier
            .size(30.dp)
            .clip(CircleShape)
            .then(
                if (done) Modifier.background(color)
                else Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Icon(Icons.Filled.Check, contentDescription = "Done", tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** Circular progress with content in the middle. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    stroke: Dp = 7.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    content: @Composable () -> Unit = {},
) {
    val p = progress.coerceIn(0f, 1f)
    val holo = color == MaterialTheme.colorScheme.primary
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
            if (p > 0f) {
                if (holo) {
                    // Sweep starts at 3 o'clock; turn the canvas so the gradient follows the arc from 12.
                    rotate(-90f) {
                        drawArc(Brush.sweepGradient(Holo.bright + Holo.bright.first()), 0f, 360f * p, false, topLeft, arcSize,
                            style = Stroke(w, cap = StrokeCap.Round))
                    }
                } else {
                    drawArc(color, -90f, 360f * p, false, topLeft, arcSize, style = Stroke(w, cap = StrokeCap.Round))
                }
            }
        }
        content()
    }
}

/** Rounded progress bar. */
@Composable
fun Bar(progress: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, height: Dp = 8.dp) {
    val p = progress.coerceIn(0f, 1f)
    val fill = if (color == MaterialTheme.colorScheme.primary) Brush.horizontalGradient(Holo.bright) else SolidColor(color)
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (p > 0f) Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(CircleShape).background(fill))
    }
}

/** Friendly placeholder for empty lists. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconBubble(icon, MaterialTheme.colorScheme.primary, size = 64.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction, modifier = Modifier.height(48.dp)) { Text(action) }
        }
    }
}

/** Full-width primary call to action. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(54.dp),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .then(if (enabled) Modifier.background(Holo.fill) else Modifier)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Loads a private photo off the main thread at roughly [maxSide] pixels. */
@Composable
fun PhotoImage(file: File, maxSide: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val bitmap by produceState<Bitmap?>(null, file.path, maxSide) {
        value = withContext(Dispatchers.IO) { Photos.loadBitmap(file, maxSide) }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bmp.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (!file.exists()) Icon(Icons.Filled.BrokenImage, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The standard card. White with a hairline border in light mode, raised grey in dark mode. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    padding: Dp = 16.dp,
    /** Outline colour to mark the card as the current one. */
    highlight: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(MaterialTheme.shapes.large)
            .glassCard(color, highlight)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/**
 * Card surface: the default colour becomes frosted glass with a holographic hairline,
 * any other colour is drawn solid. [highlight] draws a thicker gradient outline.
 */
@Composable
fun Modifier.glassCard(color: Color = MaterialTheme.colorScheme.surfaceContainer, highlight: Color? = null): Modifier {
    val glass = color == MaterialTheme.colorScheme.surfaceContainer
    val shape = MaterialTheme.shapes.large
    val fill = if (glass) MaterialTheme.tones.glass else color
    return this
        .background(fill, shape)
        .then(
            when {
                highlight != null -> Modifier.border(2.dp, Brush.linearGradient(listOf(highlight) + Holo.bright.drop(1)), shape)
                glass -> Modifier.border(1.dp, MaterialTheme.tones.glassBorder, shape)
                else -> Modifier
            },
        )
}

/** The hero card: deep holographic gradient with white text. */
@Composable
fun HoloPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(Holo.deep))
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.05f))), MaterialTheme.shapes.large)
            .padding(16.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) { content() }
    }
}

/** Small rounded label, e.g. "Week 1 of 12" or "Deload". */
@Composable
fun Badge(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = if (MaterialTheme.tones.dark) 0.20f else 0.12f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
