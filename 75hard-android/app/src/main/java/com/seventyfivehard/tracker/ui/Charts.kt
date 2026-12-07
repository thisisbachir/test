package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shared sparkline: a single line with a dot on the latest value. [highlights] marks
 * points (e.g. personal records) with a filled accent dot.
 */
@Composable
fun Sparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 56.dp,
    highlights: Set<Int> = emptySet(),
    minLabel: String? = null,
    maxLabel: String? = null,
) {
    Column(modifier) {
        if (maxLabel != null) Text(maxLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(height)) {
            if (values.isEmpty()) return@Canvas
            val min = values.min()
            val max = values.max()
            val span = (max - min).takeIf { it > 0f } ?: 1f
            val pad = 6.dp.toPx()
            fun pt(i: Int): Offset {
                val x = if (values.size == 1) size.width / 2 else pad + (size.width - 2 * pad) * i / (values.size - 1)
                val y = pad + (size.height - 2 * pad) * (1f - (values[i] - min) / span)
                return Offset(x, y)
            }
            if (values.size > 1) {
                val path = Path().apply {
                    moveTo(pt(0).x, pt(0).y)
                    for (i in 1 until values.size) lineTo(pt(i).x, pt(i).y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            highlights.filter { it in values.indices }.forEach { drawCircle(Palette.Reading, 4.dp.toPx(), pt(it)) }
            drawCircle(color, 4.dp.toPx(), pt(values.lastIndex))
        }
        if (minLabel != null) Row { Text(minLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
