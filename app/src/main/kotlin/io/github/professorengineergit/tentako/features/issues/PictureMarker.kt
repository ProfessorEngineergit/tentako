package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.Surface
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.Segments
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW = 2048

/** Black out, frame or draw on pictures before they go up. Without a mark a picture goes as it is */
@Composable
internal fun PictureMarker(pictures: List<Uri>, marks: Map<Uri, List<PictureMark>>, onMarks: (Uri, List<PictureMark>) -> Unit, onSend: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)) {
        var at by rememberSaveable { mutableIntStateOf(0) }
        val uri = pictures[at.coerceAtMost(pictures.lastIndex)]
        // null while it loads, a video has none
        val loaded by produceState<Result<Bitmap?>?>(null, uri) {
            value = null
            value = Result.success(withContext(Dispatchers.IO) {
                val type = context.contentResolver.getType(uri).orEmpty()
                if (type.startsWith("video/") || type == "image/gif") null else Marks.preview(context.contentResolver, uri, PREVIEW)
            })
        }
        MarkerPage(at, pictures.size, loaded?.getOrNull(), loaded != null, marks[uri].orEmpty(), { onMarks(uri, it) }, { at = it }, onSend, onCancel)
    }
}

@Composable
internal fun MarkerPage(
    at: Int, count: Int, picture: Bitmap?, ready: Boolean, marks: List<PictureMark>, onMarks: (List<PictureMark>) -> Unit,
    onPage: (Int) -> Unit, onSend: () -> Unit, onCancel: () -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(MarkKind.HIDE) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
            Text(stringResource(R.string.marks_title), Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1)
            TextButton(onClick = { onMarks(marks.dropLast(1)) }, enabled = marks.isNotEmpty()) { Text(stringResource(R.string.undo)) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            if (picture != null) MarkerCanvas(picture, marks, kind, onMarks)
            else if (ready) Text(stringResource(R.string.marks_video), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
            if (picture != null) Segments(kind, MarkKind.entries, { stringResource(markText(it)) }) { kind = it }
            val large = LocalDensity.current.fontScale > 1.3f
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                if (count > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onPage(at - 1) }, enabled = at > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.marks_previous)) }
                    Text(stringResource(R.string.marks_of, at + 1, count), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { onPage(at + 1) }, enabled = at < count - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.marks_next)) }
                }
                Button(onClick = onSend, modifier = (if (large) Modifier.fillMaxWidth() else Modifier.weight(1f)).heightIn(min = 52.dp)) { Text(pluralStringResource(R.plurals.marks_add, count, count)) }
            }
        }
    } }
}

private fun markText(kind: MarkKind) = when (kind) {
    MarkKind.HIDE -> R.string.marks_hide
    MarkKind.BOX -> R.string.marks_box
    MarkKind.PEN -> R.string.marks_pen
}

/** one finger marks, two move and enlarge */
@Composable
private fun MarkerCanvas(picture: Bitmap, marks: List<PictureMark>, kind: MarkKind, onMarks: (List<PictureMark>) -> Unit) {
    val image = remember(picture) { picture.asImageBitmap() }
    var room by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(picture) { mutableStateOf(1f) }
    var shift by remember(picture) { mutableStateOf(Offset.Zero) }
    var drawing by remember(picture) { mutableStateOf<List<Spot>>(emptyList()) }
    val all by rememberUpdatedState(marks)
    val tool by rememberUpdatedState(kind)
    val change by rememberUpdatedState(onMarks)
    val fit = if (room == IntSize.Zero) 0f else min(room.width / picture.width.toFloat(), room.height / picture.height.toFloat())
    val size = IntSize((picture.width * fit).toInt(), (picture.height * fit).toInt())
    val corner = Offset((room.width - size.width) / 2f, (room.height - size.height) / 2f)
    val place by rememberUpdatedState { at: Offset -> ((at - shift) / zoom - corner).let { Spot(it.x / size.width, it.y / size.height) } }
    val bounds by rememberUpdatedState { offset: Offset, scale: Float ->
        Offset(offset.x.coerceIn(room.width * (1 - scale), 0f), offset.y.coerceIn(room.height * (1 - scale), 0f))
    }
    val description = stringResource(R.string.marks_picture)
    Canvas(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { room = it }.semantics { contentDescription = description }.pointerInput(picture) {
            markOrMove(
                onDraw = { drawing = drawing + place(it) },
                onDrawn = { done -> if (done) change(Marks.add(all, tool, drawing)); drawing = emptyList() },
                onMove = { center, pan, by ->
                    val next = (zoom * by).coerceIn(1f, 6f)
                    shift = bounds(center - (center - shift) * (next / zoom) + pan, next)
                    zoom = next
                },
            )
        },
    ) {
        if (fit == 0f) return@Canvas
        withTransform({ translate(shift.x, shift.y); scale(zoom, zoom, Offset.Zero); translate(corner.x, corner.y) }) {
            drawImage(image, dstOffset = IntOffset.Zero, dstSize = size)
            val shown = if (drawing.isEmpty()) marks else Marks.add(marks, kind, drawing)
            drawIntoCanvas { Marks.draw(it.nativeCanvas, shown, size.width, size.height) }
        }
    }
}

private suspend fun PointerInputScope.markOrMove(onDraw: (Offset) -> Unit, onDrawn: (Boolean) -> Unit, onMove: (Offset, Offset, Float) -> Unit) = awaitEachGesture {
    onDraw(awaitFirstDown().also { it.consume() }.position)
    var moving = false
    while (true) {
        val event = awaitPointerEvent()
        val down = event.changes.count { it.pressed }
        if (down == 0) break
        if (down > 1 && !moving) {
            moving = true
            // the first finger was not meant to draw
            onDrawn(false)
        }
        if (moving) { if (down > 1) onMove(event.calculateCentroid(), event.calculatePan(), event.calculateZoom()) }
        else onDraw(event.changes.first { it.pressed }.position)
        event.changes.forEach { it.consume() }
    }
    if (!moving) onDrawn(true)
}
