package com.leavesmoke.app.feature.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.max

/*
 * Small chart toolkit drawn with Compose Canvas (no chart library). Shared by Insights and the NRT tracker.
 * Each chart takes a plain-language [description] for screen readers.
 */

private fun DrawScope.gridLines(color: Color, lines: Int = 3) {
    for (i in 0..lines) {
        val y = size.height * i / lines
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    }
}

/** Vertical bars made of two stacked segments (bottom = [bottom], top = [top]). */
@Composable
fun StackedBarChart(
    bottom: List<Int>,
    top: List<Int>,
    bottomColor: Color,
    topColor: Color,
    description: String,
    modifier: Modifier = Modifier,
    height: Int = 140,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val maxV = max(1, bottom.indices.maxOfOrNull { bottom[it] + top.getOrElse(it) { 0 } } ?: 1)
    Canvas(
        modifier.fillMaxWidth().height(height.dp).semantics { contentDescription = description },
    ) {
        gridLines(grid)
        val n = bottom.size
        if (n == 0) return@Canvas
        val slot = size.width / n
        val barW = (slot * 0.7f).coerceAtLeast(1f)
        val radius = CornerRadius(minOf(barW / 3f, 6f))
        bottom.forEachIndexed { i, b ->
            val t = top.getOrElse(i) { 0 }
            val x = i * slot + (slot - barW) / 2
            val hb = size.height * b / maxV
            val ht = size.height * t / maxV
            if (b > 0) drawRoundRect(bottomColor, Offset(x, size.height - hb), Size(barW, hb), radius)
            if (t > 0) drawRoundRect(topColor, Offset(x, size.height - hb - ht), Size(barW, ht), radius)
        }
    }
}

/** Simple vertical bar chart; the bar at [highlightIndex] uses [highlightColor]. */
@Composable
fun BarChart(
    values: List<Float>,
    color: Color,
    description: String,
    modifier: Modifier = Modifier,
    highlightIndex: Int? = null,
    highlightColor: Color = color,
    height: Int = 120,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val maxV = max(1f, values.maxOrNull() ?: 1f)
    Canvas(modifier.fillMaxWidth().height(height.dp).semantics { contentDescription = description }) {
        gridLines(grid)
        val n = values.size
        if (n == 0) return@Canvas
        val slot = size.width / n
        val barW = (slot * 0.7f).coerceAtLeast(1f)
        val radius = CornerRadius(minOf(barW / 3f, 6f))
        values.forEachIndexed { i, v ->
            if (v <= 0f) return@forEachIndexed
            val h = size.height * v / maxV
            drawRoundRect(
                if (i == highlightIndex) highlightColor else color,
                Offset(i * slot + (slot - barW) / 2, size.height - h),
                Size(barW, h),
                radius,
            )
        }
    }
}

/** Line chart with dots, y axis fixed to [minY]..[maxY]. */
@Composable
fun LineChart(
    values: List<Float>,
    minY: Float,
    maxY: Float,
    color: Color,
    description: String,
    modifier: Modifier = Modifier,
    height: Int = 120,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(height.dp).semantics { contentDescription = description }) {
        gridLines(grid, lines = 4)
        if (values.isEmpty()) return@Canvas
        val pad = 6.dp.toPx()
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        fun pt(i: Int, v: Float): Offset {
            val x = if (values.size == 1) size.width / 2 else pad + w * i / (values.size - 1)
            val y = pad + h * (1f - ((v - minY) / (maxY - minY)).coerceIn(0f, 1f))
            return Offset(x, y)
        }
        val path = Path()
        values.forEachIndexed { i, v -> val p = pt(i, v); if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        if (values.size > 1) drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val r = if (values.size > 40) 2.dp.toPx() else 4.dp.toPx()
        values.forEachIndexed { i, v -> drawCircle(color, r, pt(i, v)) }
    }
}

/** Evenly spaced axis labels under a chart. Empty strings leave a gap. */
@Composable
fun AxisLabels(labels: List<String>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 4.dp)) {
        labels.forEach {
            Text(
                it,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/** A labelled horizontal bar showing [fraction] of the width. */
@Composable
fun HorizontalBarRow(label: String, valueText: String, fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(color))
        }
    }
}

@Composable
fun LegendDot(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

/** A few labels spread from the left edge to the right edge, for charts with many bars. */
@Composable
fun EdgeLabels(labels: List<String>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
        labels.forEach {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
