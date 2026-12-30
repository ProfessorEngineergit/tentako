package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object RepoIcons {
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

    private const val STAR = "M12,3 L14.7,8.6 L20.8,9.4 L16.4,13.6 L17.5,19.7 L12,16.8 L6.5,19.7 L7.6,13.6 L3.2,9.4 L9.3,8.6 Z"

    val Star = icon("star", Line(STAR))
    val StarFilled = icon("starFilled", Fill(STAR), Line(STAR))
    val Repo = icon("repo", Line("M5,4.5 a1.5,1.5 0 0,1 1.5,-1.5 H19 V17 H6.5 a1.5,1.5 0 0,0 -1.5,1.5 Z"), Line("M5,18.5 a1.5,1.5 0 0,0 1.5,1.5 H19 V17"), Line("M9,3 V12"))
    val Fork = icon("fork", Line(circle(6f, 5f, 2f)), Line(circle(18f, 5f, 2f)), Line(circle(12f, 19f, 2f)), Line("M6,7 V9 a2,2 0 0,0 2,2 H16 a2,2 0 0,0 2,-2 V7 M12,11 V17"))
    val Eye = icon("eye", Line("M2,12 C5,6.5 19,6.5 22,12 C19,17.5 5,17.5 2,12 Z"), Line(circle(12f, 12f, 3f)))
    val Code = icon("code", Line("M8,7 L3,12 L8,17 M16,7 L21,12 L16,17"))
    val Folder = icon("folder", Fill("M3,6 a1.5,1.5 0 0,1 1.5,-1.5 H9.5 L11.5,7 H19.5 a1.5,1.5 0 0,1 1.5,1.5 V18 a1.5,1.5 0 0,1 -1.5,1.5 H4.5 a1.5,1.5 0 0,1 -1.5,-1.5 Z"))
    val File = icon("file", Line("M6,3 H14 L19,8 V21 H6 Z"), Line("M14,3 V8 H19"))
    val Submodule = icon("submodule", Line("M3,6 H9.5 L11.5,8 H21 V19 H3 Z"), Line("M12,11 L15,13.5 L12,16"))
    val Branch = icon("branch", Line(circle(6f, 5f, 2f)), Line(circle(6f, 19f, 2f)), Line(circle(18f, 7f, 2f)), Line("M6,7 V17 M18,9 a6,6 0 0,1 -6,6 H8"))
    val Tag = icon("tag", Line("M9,6 H19.5 a1.5,1.5 0 0,1 1.5,1.5 V16.5 a1.5,1.5 0 0,1 -1.5,1.5 H9 L3,12 Z"), Fill(circle(9.5f, 12f, 1.5f)))
    val EyeOff = icon("eyeOff", Line("M2,12 C5,6.5 19,6.5 22,12 C19,17.5 5,17.5 2,12 Z"), Line(circle(12f, 12f, 3f)), Line("M4,3.5 L20,20.5"))
    val Question = icon("question", Line(circle(12f, 12f, 9f)), Line("M9.3,9.5 a2.7,2.7 0 1,1 3.9,2.4 C12.3,12.4 12,12.8 12,13.8"), Fill(circle(12f, 16.8f, 1.1f)))
    val Alert = icon("alert", Line(circle(12f, 12f, 9f)), Line("M12,7.5 V13"), Fill(circle(12f, 16.5f, 1.1f)))
    val Sort = icon("sort", Line("M4,6 H20 M4,12 H15 M4,18 H10"))
    val Sliders = icon("sliders", Line("M4,8 H12 M18,8 H20 M4,16 H6 M12,16 H20"), Line(circle(15f, 8f, 2.5f)), Line(circle(9f, 16f, 2.5f)))
    val Book = icon("book", Line("M3,5 C6,3.5 9,3.5 12,5.5 C15,3.5 18,3.5 21,5 V19 C18,17.5 15,17.5 12,19.5 C9,17.5 6,17.5 3,19 Z"), Line("M12,5.5 V19.5"))
    val People = icon("people", Line(circle(9f, 8f, 3.5f)), Line("M2.5,20 a6.5,6.5 0 0,1 13,0"), Line("M16,4.8 a3.5,3.5 0 0,1 0,6.4 M18,14.5 a6.5,6.5 0 0,1 3.5,5.5"))
    val Link = icon("link", Line("M10,14 a4,4 0 0,0 5.7,0 L19,10.7 a4,4 0 0,0 -5.7,-5.7 L12,6.3"), Line("M14,10 a4,4 0 0,0 -5.7,0 L5,13.3 a4,4 0 0,0 5.7,5.7 L12,17.7"))
    val Law = icon("law", Line("M12,3 V21 M7,21 H17 M4,7 H20"), Line("M4,7 L1.5,13 a2.5,2.5 0 0,0 5,0 Z M20,7 L17.5,13 a2.5,2.5 0 0,0 5,0 Z"))
    val Lock = icon("lock", Line("M5,11 H19 V21 H5 Z"), Line("M8,11 V7.5 a4,4 0 0,1 8,0 V11"))
    val History = icon("history", Line("M3.5,12 a8.5,8.5 0 1,0 2.5,-6"), Line("M3,3.5 V8 H7.5"), Line("M12,8 V12 L15,14"))
    val Pin = icon("pin", Line("M9,3 H15 L14,9 L18,13 H6 L10,9 Z"), Line("M12,13 V21"))
    val PinFilled = icon("pinFilled", Fill("M9,3 H15 L14,9 L18,13 H6 L10,9 Z"), Line("M9,3 H15 L14,9 L18,13 H6 L10,9 Z"), Line("M12,13 V21"))
    val Bookmark = icon("bookmark", Fill("M7,3 H17 V21 L12,17 L7,21 Z"))
    val Archive = icon("archive", Line("M3,4 H21 V8 H3 Z"), Line("M5,8 V20 H19 V8"), Line("M10,12 H14"))
    val Shield = icon("shield", Line("M12,3 L20,6 V12 C20,16.5 16.5,19.8 12,21 C7.5,19.8 4,16.5 4,12 V6 Z"))
    val Verified = icon("verified", Line("M12,3 L20,6 V12 C20,16.5 16.5,19.8 12,21 C7.5,19.8 4,16.5 4,12 V6 Z"), Line("M8.5,12 L11,14.5 L15.5,10"))
    val Download = icon("download", Line("M12,3 V15 M7,10 L12,15 L17,10"), Line("M4,19 H20"))
    val Graph = icon("graph", Line("M4,20 V4 M4,20 H20"), Line("M8,16 L11,11 L14,13 L19,7"))
    val Wiki = icon("wiki", Line("M5,3 H17 a2,2 0 0,1 2,2 V21 H7 a2,2 0 0,1 -2,-2 Z"), Line("M9,8 H15 M9,12 H15"))
    val Wrap = icon("wrap", Line("M4,6 H20 M4,12 H17 a3,3 0 0,1 0,6 H12 M4,18 H8"), Line("M14,16 L12,18 L14,20"))
    val Numbers = icon("numbers", Line("M10,4 L8,20 M16,4 L14,20 M4,9 H20 M4,15 H20"))
    val Raw = icon("raw", Line("M5,4 H19 M5,9 H19 M5,14 H14 M5,19 H11"))
    val Contents = icon("contents", Line("M9,6 H20 M9,12 H20 M9,18 H20"), Fill(circle(4.5f, 6f, 1.3f)), Fill(circle(4.5f, 12f, 1.3f)), Fill(circle(4.5f, 18f, 1.3f)))
    val SelectText = icon("selectText", Line("M12,5 V19"), Line("M8,3 a4,2 0 0,1 4,2 a4,2 0 0,1 4,-2 M8,21 a4,2 0 0,0 4,-2 a4,2 0 0,0 4,2"))
    val Up = icon("up", Line("M6,15 L12,9 L18,15"))
    val Down = icon("down", Line("M6,9 L12,15 L18,9"))
    val Undo = icon("undo", Line("M9,14 L4,9 L9,4"), Line("M4,9 H15 a5,5 0 0,1 0,10 H11"))
    val Redo = icon("redo", Line("M15,14 L20,9 L15,4"), Line("M20,9 H9 a5,5 0 0,0 0,10 H13"))
    val Indent = icon("indent", Line("M4,5 H20 M11,10 H20 M11,14 H20 M4,19 H20 M4,9 L7,12 L4,15"))
    val Outdent = icon("outdent", Line("M4,5 H20 M11,10 H20 M11,14 H20 M4,19 H20 M7,9 L4,12 L7,15"))
    val Comment = icon("comment", Line("M8,19 L12,5 M13,19 L17,5"))
    val Upload = icon("upload", Line("M12,15 V3 M7,8 L12,3 L17,8"), Line("M4,19 H20"))
    val Plus = icon("plus", Line("M12,5 V19 M5,12 H19"))
    val Filter = icon("filter", Line("M3,5 H21 L14,13 V20 L10,18 V13 Z"))
}
