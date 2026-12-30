package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// GitHub-ish line icons, drawn for Tentako
object TentakoIcons {
    private sealed interface Part
    private class Line(val d: String) : Part
    private class Fill(val d: String) : Part

    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

    private fun icon(name: String, vararg parts: Part): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        parts.forEach { part ->
            when (part) {
                is Line -> addPath(
                    addPathNodes(part.d), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
                is Fill -> addPath(addPathNodes(part.d), fill = SolidColor(Color.Black))
            }
        }
    }.build()

    val IssueOpen = icon("issue", Line(circle(12f, 12f, 9f)), Fill(circle(12f, 12f, 2f)))
    val IssueClosed = icon("issueClosed", Line(circle(12f, 12f, 9f)), Line("M8,12.5 L11,15.5 L16,9.5"))
    val NotPlanned = icon("notPlanned", Line(circle(12f, 12f, 9f)), Line("M6.5,17.5 L17.5,6.5"))
    val PullRequest = icon(
        "pull", Line(circle(6f, 5.5f, 2.5f)), Line(circle(6f, 18.5f, 2.5f)), Line("M6,8 V16"),
        Line(circle(18f, 18.5f, 2.5f)), Line("M18,16 V9 a3,3 0 0,0 -3,-3 H10"), Line("M12.5,3.5 L10,6 L12.5,8.5"),
    )
    val Merged = icon(
        "merged", Line(circle(6f, 5f, 2.5f)), Line(circle(6f, 19f, 2.5f)), Line(circle(18f, 14f, 2.5f)),
        Line("M6,7.5 V16.5"), Line("M6,7.5 C6,12 10,14 15.5,14"),
    )
    val Draft = icon(
        "draft", Line(circle(6f, 5.5f, 2.5f)), Line(circle(6f, 18.5f, 2.5f)), Line("M6,8 V16"),
        Line(circle(18f, 18.5f, 2.5f)), Fill(circle(18f, 7f, 1.2f)), Fill(circle(18f, 12f, 1.2f)),
    )
    val PullClosed = icon(
        "pullClosed", Line(circle(6f, 5.5f, 2.5f)), Line(circle(6f, 18.5f, 2.5f)), Line("M6,8 V16"),
        Line(circle(18f, 18.5f, 2.5f)), Line("M18,11 V16"), Line("M15.5,4 L20.5,9 M20.5,4 L15.5,9"),
    )
    // a parcel; the tag belongs to tags and labels
    val Release = icon("release", Line("M12,3 L20,7 V17 L12,21 L4,17 V7 Z"), Line("M4,7 L12,11 L20,7 M12,11 V21 M8,5 L16,9"))
    val Discussion = icon("discussion", Line("M4,4 H16 a2,2 0 0,1 2,2 V13 a2,2 0 0,1 -2,2 H9 L5,19 V15 H4 a2,2 0 0,1 -2,-2 V6 a2,2 0 0,1 2,-2 Z"))
    val Commit = icon("commit", Line(circle(12f, 12f, 3.5f)), Line("M2,12 H8.5 M15.5,12 H22"))
    val Snowflake = icon(
        "snowflake", Line("M12,2.5 V21.5 M3.8,7.25 L20.2,16.75 M20.2,7.25 L3.8,16.75"),
        Line("M9.5,4.5 L12,7 L14.5,4.5 M9.5,19.5 L12,17 L14.5,19.5 M4.2,10.6 L7.6,9.5 L6.8,6 M19.8,13.4 L16.4,14.5 L17.2,18 M17.2,6 L16.4,9.5 L19.8,10.6 M6.8,18 L7.6,14.5 L4.2,13.4"),
    )
    val Checks = icon("checks", Line(circle(12f, 12f, 9f)), Fill("M10,8.5 L15.5,12 L10,15.5 Z"))
    val Inbox = icon(
        "inbox", Line("M3,13 L5.6,5 a1.5,1.5 0 0,1 1.4,-1 H17 a1.5,1.5 0 0,1 1.4,1 L21,13 V19 a2,2 0 0,1 -2,2 H5 a2,2 0 0,1 -2,-2 Z"),
        Line("M3,13 H8 L9.5,15.5 H14.5 L16,13 H21"),
    )
    val Work = icon(
        "work", Line("M10,6 H20 M10,12 H20 M10,18 H20"),
        Line("M3.5,6 L4.8,7.3 L7,4.8 M3.5,12 L4.8,13.3 L7,10.8 M3.5,18 L4.8,19.3 L7,16.8"),
    )
    val CloudOff = icon(
        "cloudOff", Line("M7,18 H17.5 a4,4 0 0,0 0.5,-7.97 A6,6 0 0,0 6.2,10.1 A4,4 0 0,0 7,18 Z"), Line("M3,3 L21,21"),
    )
    val Snooze = icon("snooze", Line(circle(12f, 13f, 8f)), Line("M12,9 V13 L14.5,15"), Line("M4,4 L7,2 M20,4 L17,2"))
    val OpenInNew = icon(
        "openInNew", Line("M14,4 H20 V10 M20,4 L11,13"),
        Line("M18,14 V19 a1,1 0 0,1 -1,1 H5 a1,1 0 0,1 -1,-1 V7 a1,1 0 0,1 1,-1 H10"),
    )
    val MarkRead = icon("read", Line("M3,10 L12,4 L21,10 V19 a1,1 0 0,1 -1,1 H4 a1,1 0 0,1 -1,-1 Z"), Line("M3,10 L12,15 L21,10"))
    val Done = icon("done", Line("M4.5,12.5 L9.5,17.5 L19.5,7"))
    val Translate = icon("translate", Line("M3,5.5 H13 M8,3 V5.5 M11,5.5 C10,10 7,13 3.5,14.5 M5.5,8.5 C6.8,11.5 9,13.3 11.5,14.5"), Line("M11.5,21 L16,10.5 L20.5,21 M13,17.5 H19"))
    val Palette = icon(
        "palette", Line("M12,3 a9,9 0 1,0 0,18 c1.5,0 2,-1 2,-2 c0,-1.5 -1,-2 0,-3 c0.8,-0.8 2,-0.5 3,-0.5 c2.5,0 4,-1.5 4,-4 C21,6.5 17,3 12,3 Z"),
        Fill(circle(7.5f, 11f, 1.3f)), Fill(circle(10f, 7f, 1.3f)), Fill(circle(14.5f, 7f, 1.3f)),
    )
    val Attach = icon("attach", Line("M20,11.5 L12,19.5 a5,5 0 0,1 -7,-7 L13.5,4 a3.3,3.3 0 0,1 4.7,4.7 L10,17 a1.7,1.7 0 0,1 -2.4,-2.4 L15,7.2"))
    val Storage = icon(
        "storage", Line("M4,6 a8,3 0 1,0 16,0 a8,3 0 1,0 -16,0"), Line("M4,6 V18 a8,3 0 0,0 16,0 V6"), Line("M4,12 a8,3 0 0,0 16,0"),
    )
    val SelectAll = icon(
        "selectAll", Line("M6,3 H18 a3,3 0 0,1 3,3 V18 a3,3 0 0,1 -3,3 H6 a3,3 0 0,1 -3,-3 V6 a3,3 0 0,1 3,-3 Z"), Line("M7.5,12 L10.5,15 L16.5,9"),
    )
    val Mute = icon(
        "mute", Line("M6,16 V11 a6,6 0 0,1 9.5,-4.9 M18,10.5 V16 L19.5,18 H6.5"), Line("M10,21 H14"), Line("M3,3 L21,21"),
    )
    val SavedReply = icon(
        "savedReply", Line("M4,5 a2,2 0 0,1 2,-2 H18 a2,2 0 0,1 2,2 V15 a2,2 0 0,1 -2,2 H9 L4,21 Z"), Line("M10,7 V13 L12,11.5 L14,13 V7"),
    )
    val Close = icon("close", Line("M6,6 L18,18"), Line("M18,6 L6,18"))
    val Widgets = icon("widgets", Line("M5.5,4 H9.5 A1.5,1.5 0 0 1 11,5.5 V11.5 A1.5,1.5 0 0 1 9.5,13 H5.5 A1.5,1.5 0 0 1 4,11.5 V5.5 A1.5,1.5 0 0 1 5.5,4 Z M14.5,4 H18.5 A1.5,1.5 0 0 1 20,5.5 V7.5 A1.5,1.5 0 0 1 18.5,9 H14.5 A1.5,1.5 0 0 1 13,7.5 V5.5 A1.5,1.5 0 0 1 14.5,4 Z M14.5,11 H18.5 A1.5,1.5 0 0 1 20,12.5 V18.5 A1.5,1.5 0 0 1 18.5,20 H14.5 A1.5,1.5 0 0 1 13,18.5 V12.5 A1.5,1.5 0 0 1 14.5,11 Z M5.5,15 H9.5 A1.5,1.5 0 0 1 11,16.5 V18.5 A1.5,1.5 0 0 1 9.5,20 H5.5 A1.5,1.5 0 0 1 4,18.5 V16.5 A1.5,1.5 0 0 1 5.5,15 Z"))
    val Feed = icon("feed", Line("M3,12 H7 L9.5,5 L14.5,19 L17,12 H21"))
    val Robot = icon(
        "robot", Line("M7,8 H17 a3,3 0 0,1 3,3 V17 a3,3 0 0,1 -3,3 H7 a3,3 0 0,1 -3,-3 V11 a3,3 0 0,1 3,-3 Z"), Line("M12,8 V4.5 M1.5,12.5 V15.5 M22.5,12.5 V15.5 M9.5,16.5 H14.5"),
        Fill(circle(12f, 3.5f, 1.5f)), Fill(circle(9f, 12.5f, 1.4f)), Fill(circle(15f, 12.5f, 1.4f)),
    )
    val Selected = icon("selected", Fill(circle(12f, 12f, 10f)))
    val Copy = icon(
        "copy", Line("M9,9 H19 a1,1 0 0,1 1,1 V20 a1,1 0 0,1 -1,1 H9 a1,1 0 0,1 -1,-1 V10 a1,1 0 0,1 1,-1 Z"), Line("M5,15 H4.5 a0.5,0.5 0 0,1 -0.5,-0.5 V4.5 a0.5,0.5 0 0,1 0.5,-0.5 H14.5 a0.5,0.5 0 0,1 0.5,0.5 V5"),
    )
    val Accounts = icon("accounts", Line(circle(9f, 8f, 3.5f)), Line("M2.5,20 a6.5,6.5 0 0,1 13,0"), Line("M15.5,4.6 a3.5,3.5 0 0,1 0,6.8 M18,13.8 a6.5,6.5 0 0,1 3.5,6.2"))
    val SignOut = icon("signOut", Line("M10,4 H6 a2,2 0 0,0 -2,2 V18 a2,2 0 0,0 2,2 H10"), Line("M10,12 H20 M16,8 L20,12 L16,16"))
    val Unfold = icon("unfold", Line("M8,9 L12,5 L16,9 M8,15 L12,19 L16,15"))
    val Switch = icon("switch", Line("M4,8 H19 M15,4 L19,8 L15,12"), Line("M20,16 H5 M9,12 L5,16 L9,20"))
    val Apps = icon(
        "apps",
        Line("M5.5,4 H9 a1.5,1.5 0 0,1 1.5,1.5 V9 a1.5,1.5 0 0,1 -1.5,1.5 H5.5 a1.5,1.5 0 0,1 -1.5,-1.5 V5.5 a1.5,1.5 0 0,1 1.5,-1.5 Z"),
        Line("M15,4 H18.5 a1.5,1.5 0 0,1 1.5,1.5 V9 a1.5,1.5 0 0,1 -1.5,1.5 H15 a1.5,1.5 0 0,1 -1.5,-1.5 V5.5 a1.5,1.5 0 0,1 1.5,-1.5 Z"),
        Line("M5.5,13.5 H9 a1.5,1.5 0 0,1 1.5,1.5 V18.5 a1.5,1.5 0 0,1 -1.5,1.5 H5.5 a1.5,1.5 0 0,1 -1.5,-1.5 V15 a1.5,1.5 0 0,1 1.5,-1.5 Z"),
        Line("M15,13.5 H18.5 a1.5,1.5 0 0,1 1.5,1.5 V18.5 a1.5,1.5 0 0,1 -1.5,1.5 H15 a1.5,1.5 0 0,1 -1.5,-1.5 V15 a1.5,1.5 0 0,1 1.5,-1.5 Z"),
    )
    val Report = icon("report", Line("M5,4 H19 a2,2 0 0,1 2,2 V14 a2,2 0 0,1 -2,2 H11 L6,20 V16 H5 a2,2 0 0,1 -2,-2 V6 a2,2 0 0,1 2,-2 Z"), Line("M12,7 V10.5"), Fill(circle(12f, 13f, 1.1f)))
    val Share = icon("share", Line(circle(18f, 5f, 2.5f)), Line(circle(6f, 12f, 2.5f)), Line(circle(18f, 19f, 2.5f)), Line("M8.2,10.8 L15.8,6.2 M8.2,13.2 L15.8,17.8"))
}
