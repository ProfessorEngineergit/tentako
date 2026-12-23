package io.github.professorengineergit.tentako.features.people

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** same line weight as the other icons of the app */
object PeopleIcons {
    private fun icon(name: String, vararg lines: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        lines.forEach {
            addPath(
                addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    val Company = icon("company", "M4,21 V4.5 a1.5,1.5 0 0,1 1.5,-1.5 H12.5 a1.5,1.5 0 0,1 1.5,1.5 V21", "M14,10 H18.5 a1.5,1.5 0 0,1 1.5,1.5 V21 M2.5,21 H21.5", "M8,7.5 H10 M8,11.5 H10 M8,15.5 H10")
    val Picture = icon("picture", "M5.5,4 H18.5 a2,2 0 0,1 2,2 V18 a2,2 0 0,1 -2,2 H5.5 a2,2 0 0,1 -2,-2 V6 a2,2 0 0,1 2,-2 Z", "M4,17 L9,12 L13,16 L15.5,13.5 L20,18", "M15.5,8.5 h0.01")
    val Trophy = icon("trophy", "M7,4 H17 V10 a5,5 0 0,1 -10,0 Z", "M7,6 H3.5 a3.5,3.5 0 0,0 3.8,4.5 M17,6 H20.5 a3.5,3.5 0 0,1 -3.8,4.5", "M12,15 V20 M8,20 H16")
}
