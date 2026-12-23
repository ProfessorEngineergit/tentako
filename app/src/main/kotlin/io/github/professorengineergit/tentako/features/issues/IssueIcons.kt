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
    val Triage = icon("triage", "M3.5,13 H8 L9.5,16 H14.5 L16,13 H20.5 V19.5 a1,1 0 0,1 -1,1 H4.5 a1,1 0 0,1 -1,-1 Z", "M12,3 V10.5 M8.8,7.5 L12,10.5 L15.2,7.5")
    val Bold = icon("bold", "M7,12 V5 H12.5 a3.5,3.5 0 0,1 0,7 H7 V19 H13.5 a3.5,3.5 0 0,0 0,-7")
    val Italic = icon("italic", "M10,5 H17 M7,19 H14 M14,5 L10,19")
    val Heading = icon("heading", "M6,5 V19 M18,5 V19 M6,12 H18")
    val Quote = icon("quote", "M4.5,5 V19", "M9.5,7 H20 M9.5,12 H20 M9.5,17 H16")
    val Bullets = icon("bullets", "M10,6.5 H20 M10,12 H20 M10,17.5 H20", fills = listOf(circle(5f, 6.5f, 1.5f), circle(5f, 12f, 1.5f), circle(5f, 17.5f, 1.5f)))
    val Tasks = icon("tasks", "M4,5 H9.5 V10.5 H4 Z", "M4,16.5 L6,18.5 L9.5,14.5", "M13.5,7.75 H20 M13.5,16.5 H20")
    val SubIssues = icon("subIssues", circle(6f, 5.5f, 2.5f), "M6,8 V16 a2,2 0 0,0 2,2 H13 M6,11 H13", circle(16f, 11f, 2.5f), circle(16f, 18f, 2.5f))
}
