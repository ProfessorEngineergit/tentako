package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object ProjectIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    val Table = icon("table", "M4,5 H20 V19 H4 Z M4,10 H20 M4,14.5 H20 M10,5 V19")
    val Board = icon("board", "M4,4 H8.5 V20 H4 Z M10.5,4 H15 V14 H10.5 Z M17,4 H20.5 V17 H17 Z")
}
