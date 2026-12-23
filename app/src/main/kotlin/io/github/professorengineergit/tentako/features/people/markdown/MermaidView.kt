package io.github.professorengineergit.tentako.features.people.markdown

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private data class DiagramColors(val fill: Color, val stroke: Color, val text: Color, val line: Color, val label: Color)

@Composable
private fun diagramColors(): DiagramColors {
    val c = MaterialTheme.colorScheme
    return DiagramColors(c.surfaceContainerHigh, c.outline, c.onSurface, c.onSurfaceVariant, c.surface)
}

/** a canvas can't be larger, whatever the screen */
private const val MAX_PIXELS = 30_000f

/** draws the diagram at its own size, the caller lets it scroll or zoom. too large ones are left to [tooLarge] */
@Composable
fun MermaidView(diagram: Diagram, description: String, modifier: Modifier = Modifier, tooLarge: @Composable () -> Unit = {}) {
    Box(modifier.semantics { contentDescription = description }) {
        when (diagram) {
            is Diagram.Flowchart -> Flowchart(diagram, tooLarge)
            is Diagram.Sequence -> Sequence(diagram)
            is Diagram.Pie -> Pie(diagram)
            is Diagram.Unsupported -> Unit
        }
    }
}

private class Placed(val node: Diagram.Node, val text: TextLayoutResult, var rect: Rect)

@Composable
private fun Flowchart(chart: Diagram.Flowchart, tooLarge: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val colors = diagramColors()
    val density = LocalDensity.current
    val layout = remember(chart, style, density) {
        with(density) {
            val maxText = 170.dp.roundToPx()
            val padH = 14.dp.toPx()
            val padV = 9.dp.toPx()
            val gapInLayer = 24.dp.toPx()
            val gapLayers = 52.dp.toPx()
            val positions = Mermaid.layers(chart)
            val placed = chart.nodes.associate { node ->
                val text = measurer.measure(node.label, style.copy(textAlign = TextAlign.Center), constraints = Constraints(maxWidth = maxText))
                var w = text.size.width + 2 * padH
                var h = text.size.height + 2 * padV
                when (node.shape) {
                    Diagram.Shape.DIAMOND -> { w *= 1.5f; h *= 1.6f }
                    Diagram.Shape.CIRCLE -> { val d = max(w, h); w = d; h = d }
                    Diagram.Shape.HEXAGON -> w += 2 * padH
                    else -> Unit
                }
                node.id to Placed(node, text, Rect(0f, 0f, w, h))
            }
            val layers = positions.entries.groupBy({ it.value.first }, { it.key }).toSortedMap()
            val ordered = layers.values.map { ids -> ids.sortedBy { positions[it]!!.second }.map { placed[it]!! } }
            // widths for vertical charts, heights for horizontal
            fun along(p: Placed) = if (chart.horizontal) p.rect.height else p.rect.width
            fun across(p: Placed) = if (chart.horizontal) p.rect.width else p.rect.height
            val lengths = ordered.map { l -> l.sumOf { along(it).toDouble() }.toFloat() + gapInLayer * (l.size - 1) }
            val longest = lengths.maxOrNull() ?: 0f
            var depth = 0f
            val layerList = if (chart.reversed) ordered.reversed() else ordered
            val layerLengths = if (chart.reversed) lengths.reversed() else lengths
            layerList.forEachIndexed { index, l ->
                val thickness = l.maxOf { across(it) }
                var pos = (longest - layerLengths[index]) / 2
                for (p in l) {
                    val a = pos
                    val c = depth + (thickness - across(p)) / 2
                    p.rect = if (chart.horizontal) Rect(Offset(c, a), p.rect.size) else Rect(Offset(a, c), p.rect.size)
                    pos += along(p) + gapInLayer
                }
                depth += thickness + gapLayers
            }
            val total = if (chart.horizontal) Size(depth - gapLayers, longest) else Size(longest, depth - gapLayers)
            placed to total
        }
    }
    val (placed, total) = layout
    if (total.width > MAX_PIXELS || total.height > MAX_PIXELS) return tooLarge()
    val pad = with(density) { 4.dp.toPx() }
    Canvas(Modifier.padding(4.dp).size(with(density) { (total.width + 2 * pad).toDp() }, with(density) { (total.height + 2 * pad).toDp() })) {
        shift(pad, pad)
        for (edge in chart.edges) {
            val a = placed[edge.from] ?: continue
            val b = placed[edge.to] ?: continue
            drawEdge(a.rect, b.rect, edge, colors, measurer, style)
        }
        for (p in placed.values) drawNode(p, colors)
    }
}

private fun DrawScope.shift(x: Float, y: Float) = drawContext.transform.translate(x, y)

private fun DrawScope.drawNode(p: Placed, colors: DiagramColors) {
    val r = p.rect
    val stroke = Stroke(1.5.dp.toPx())
    when (p.node.shape) {
        Diagram.Shape.DIAMOND -> {
            val path = Path().apply {
                moveTo(r.center.x, r.top); lineTo(r.right, r.center.y); lineTo(r.center.x, r.bottom); lineTo(r.left, r.center.y); close()
            }
            drawPath(path, colors.fill); drawPath(path, colors.stroke, style = stroke)
        }
        Diagram.Shape.CIRCLE -> {
            drawCircle(colors.fill, r.width / 2, r.center); drawCircle(colors.stroke, r.width / 2, r.center, style = stroke)
        }
        Diagram.Shape.HEXAGON -> {
            val k = r.height / 2
            val path = Path().apply {
                moveTo(r.left + k, r.top); lineTo(r.right - k, r.top); lineTo(r.right, r.center.y)
                lineTo(r.right - k, r.bottom); lineTo(r.left + k, r.bottom); lineTo(r.left, r.center.y); close()
            }
            drawPath(path, colors.fill); drawPath(path, colors.stroke, style = stroke)
        }
        else -> {
            val corner = when (p.node.shape) {
                Diagram.Shape.STADIUM, Diagram.Shape.DATABASE -> r.height / 2
                Diagram.Shape.ROUND -> 10.dp.toPx()
                else -> 3.dp.toPx()
            }
            drawRoundRect(colors.fill, r.topLeft, r.size, CornerRadius(corner))
            drawRoundRect(colors.stroke, r.topLeft, r.size, CornerRadius(corner), style = stroke)
        }
    }
    drawText(p.text, colors.text, Offset(r.center.x - p.text.size.width / 2f, r.center.y - p.text.size.height / 2f))
}

/** where the line from [r]'s centre towards [toward] leaves the box */
private fun border(r: Rect, toward: Offset): Offset {
    val dx = toward.x - r.center.x
    val dy = toward.y - r.center.y
    if (dx == 0f && dy == 0f) return r.center
    val sx = if (dx != 0f) (r.width / 2) / abs(dx) else Float.MAX_VALUE
    val sy = if (dy != 0f) (r.height / 2) / abs(dy) else Float.MAX_VALUE
    val s = minOf(sx, sy)
    return Offset(r.center.x + dx * s, r.center.y + dy * s)
}

private fun DrawScope.drawEdge(a: Rect, b: Rect, edge: Diagram.Edge, colors: DiagramColors, measurer: TextMeasurer, style: androidx.compose.ui.text.TextStyle) {
    if (edge.line == Diagram.Line.NONE) return
    val start = border(a, b.center)
    val end = border(b, a.center)
    val width = (if (edge.line == Diagram.Line.THICK) 3.dp else 1.5.dp).toPx()
    val effect = if (edge.line == Diagram.Line.DOTTED) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())) else null
    drawLine(colors.line, start, end, width, pathEffect = effect)
    if (edge.arrow) arrowHead(end, start, colors.line)
    if (edge.back) arrowHead(start, end, colors.line)
    edge.label?.takeIf { it.isNotBlank() }?.let { label ->
        val text = measurer.measure(label, style, constraints = Constraints(maxWidth = 140.dp.roundToPx()))
        val mid = Offset((start.x + end.x) / 2, (start.y + end.y) / 2)
        val box = Rect(Offset(mid.x - text.size.width / 2f - 3.dp.toPx(), mid.y - text.size.height / 2f - 1.dp.toPx()),
            Size(text.size.width + 6.dp.toPx(), text.size.height + 2.dp.toPx()))
        drawRoundRect(colors.label, box.topLeft, box.size, CornerRadius(3.dp.toPx()))
        drawText(text, colors.line, Offset(mid.x - text.size.width / 2f, mid.y - text.size.height / 2f))
    }
}

private fun DrawScope.arrowHead(tip: Offset, from: Offset, color: Color) {
    val angle = atan2(tip.y - from.y, tip.x - from.x)
    val size = 8.dp.toPx()
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(tip.x - size * cos(angle - 0.45f), tip.y - size * sin(angle - 0.45f))
        lineTo(tip.x - size * cos(angle + 0.45f), tip.y - size * sin(angle + 0.45f))
        close()
    }
    drawPath(path, color)
}

@Composable
private fun Sequence(chart: Diagram.Sequence) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val colors = diagramColors()
    val density = LocalDensity.current
    with(density) {
        val column = 120.dp.toPx()
        val boxHeight = 34.dp.toPx()
        val row = 42.dp.toPx()
        val index = chart.participants.mapIndexed { i, p -> p.first to i }.toMap()
        val width = column * chart.participants.size
        val height = boxHeight * 2 + row * (chart.steps.size + 1)
        Canvas(Modifier.padding(4.dp).size(width.toDp(), height.toDp())) {
            fun x(id: String) = column * (index[id] ?: 0) + column / 2
            chart.participants.forEachIndexed { i, (_, name) ->
                val cx = column * i + column / 2
                drawLine(colors.stroke, Offset(cx, boxHeight), Offset(cx, size.height - boxHeight), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                for (top in listOf(0f, size.height - boxHeight)) {
                    val r = Rect(Offset(cx - column / 2 + 6.dp.toPx(), top), Size(column - 12.dp.toPx(), boxHeight))
                    drawRoundRect(colors.fill, r.topLeft, r.size, CornerRadius(4.dp.toPx()))
                    drawRoundRect(colors.stroke, r.topLeft, r.size, CornerRadius(4.dp.toPx()), style = Stroke(1.dp.toPx()))
                    val t = measurer.measure(name, style, constraints = Constraints(maxWidth = r.width.toInt()), maxLines = 1)
                    drawText(t, colors.text, Offset(cx - t.size.width / 2f, top + (boxHeight - t.size.height) / 2))
                }
            }
            chart.steps.forEachIndexed { i, step ->
                val y = boxHeight + row * (i + 1)
                when (step) {
                    is Diagram.Message -> {
                        val x1 = x(step.from)
                        val x2 = x(step.to)
                        val effect = if (step.dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null
                        if (step.from == step.to) {
                            val loop = 24.dp.toPx()
                            drawLine(colors.line, Offset(x1, y - 8.dp.toPx()), Offset(x1 + loop, y - 8.dp.toPx()), 1.5.dp.toPx(), pathEffect = effect)
                            drawLine(colors.line, Offset(x1 + loop, y - 8.dp.toPx()), Offset(x1 + loop, y + 6.dp.toPx()), 1.5.dp.toPx(), pathEffect = effect)
                            drawLine(colors.line, Offset(x1 + loop, y + 6.dp.toPx()), Offset(x1, y + 6.dp.toPx()), 1.5.dp.toPx(), pathEffect = effect)
                            if (step.arrow) arrowHead(Offset(x1, y + 6.dp.toPx()), Offset(x1 + loop, y + 6.dp.toPx()), colors.line)
                        } else {
                            drawLine(colors.line, Offset(x1, y), Offset(x2, y), 1.5.dp.toPx(), pathEffect = effect)
                            if (step.arrow) arrowHead(Offset(x2, y), Offset(x1, y), colors.line)
                        }
                        val maxW = max(abs(x2 - x1), column).toInt()
                        val t = measurer.measure(step.text, style, constraints = Constraints(maxWidth = maxW), maxLines = 1)
                        val cx = if (step.from == step.to) x1 + t.size.width / 2f + 30.dp.toPx() else (x1 + x2) / 2
                        drawText(t, colors.text, Offset(cx - t.size.width / 2f, y - t.size.height - 2.dp.toPx()))
                    }
                    is Diagram.Note -> {
                        val xs = step.over.map { x(it) }
                        val left = (xs.minOrNull() ?: 0f) - column / 2 + 10.dp.toPx()
                        val right = (xs.maxOrNull() ?: 0f) + column / 2 - 10.dp.toPx()
                        val t = measurer.measure(step.text, style, constraints = Constraints(maxWidth = (right - left).toInt().coerceAtLeast(1)), maxLines = 2)
                        val r = Rect(Offset(left, y - t.size.height / 2f - 4.dp.toPx()), Size(right - left, t.size.height + 8.dp.toPx()))
                        drawRect(colors.label, r.topLeft, r.size)
                        drawRect(colors.stroke, r.topLeft, r.size, style = Stroke(1.dp.toPx()))
                        drawText(t, colors.text, Offset(r.center.x - t.size.width / 2f, r.top + 4.dp.toPx()))
                    }
                }
            }
        }
    }
}

private val pieColors = listOf(
    Color(0xFF0969DA), Color(0xFF1A7F37), Color(0xFF8250DF), Color(0xFFBF8700), Color(0xFFCF222E),
    Color(0xFF1B7C83), Color(0xFFBC4C00), Color(0xFFBF3989), Color(0xFF59636E),
)

@Composable
private fun Pie(chart: Diagram.Pie) {
    val total = chart.slices.sumOf { it.second }
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chart.title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Canvas(Modifier.size(140.dp)) {
                var startAngle = -90f
                chart.slices.forEachIndexed { i, (_, value) ->
                    val sweep = (value / total * 360).toFloat()
                    drawArc(pieColors[i % pieColors.size], startAngle, sweep, useCenter = true)
                    startAngle += sweep
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                chart.slices.forEachIndexed { i, (name, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(pieColors[i % pieColors.size], CircleShape))
                        Text(
                            "$name · ${kotlin.math.round(value / total * 1000) / 10} %", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
