package io.github.professorengineergit.tentako.features.issues

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object IssueIcons {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

    private fun icon(name: String, vararg lines: String, fills: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            lines.forEach {
                addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
            fills.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    val AddReaction = icon(
        "addReaction", "M20.5,11.5 A8.5,8.5 0 1,1 12.5,3", "M8.5,14.5 C10,16.5 13,16.5 14.5,14.5", "M18,2.5 V8.5 M15,5.5 H21",
        fills = listOf(circle(8.5f, 10f, 1.2f), circle(14.5f, 10f, 1.2f)),
    )
    val Label = icon("label", "M3,12 V4.5 a1.5,1.5 0 0,1 1.5,-1.5 H12 L21,12 L12,21 Z", fills = listOf(circle(7.5f, 7.5f, 1.5f)))
    val Milestone = icon("milestone", "M4,6 H16 L20,10 L16,14 H4 Z", "M11,14 V21", "M11,3 V6")
    val Pin = icon("pin", "M15,3 L21,9 L17,11 L13,15 L12,20 L4,12 L9,11 L13,7 Z", "M8,16 L3,21")
    val Timeline = icon("timeline", "M6,3 V21", circle(6f, 8f, 2.5f), circle(6f, 16f, 2.5f), "M11,8 H20 M11,16 H20")
    val Project = icon("project", "M4,4 H20 V20 H4 Z", "M9,4 V20 M15,4 V20")
    val People = icon("people", circle(9f, 8f, 3.5f), "M3,20 a6,6 0 0,1 12,0", circle(17f, 9f, 2.5f), "M16,14 a5,5 0 0,1 5,5")
    val Bell = icon("bell", "M6,17 V11 a6,6 0 0,1 12,0 V17 L20,19 H4 Z", "M10,21 H14")
    val Lock = icon("lock", "M5,11 H19 V21 H5 Z", "M8,11 V8 a4,4 0 0,1 8,0 V11")
    val Link = icon("link", "M10,14 a4,4 0 0,0 5.6,0 L19,10.6 a4,4 0 0,0 -5.6,-5.6 L12,6.4", "M14,10 a4,4 0 0,0 -5.6,0 L5,13.4 a4,4 0 0,0 5.6,5.6 L12,17.6")
    val Type = icon("type", circle(12f, 12f, 8f), fills = listOf(circle(12f, 12f, 3f)))
    val Triage = icon("triage", "M4,5 H20 L14,12 V19 L10,21 V12 Z")
}
