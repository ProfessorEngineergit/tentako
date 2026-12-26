package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.people.markdown.again
import kotlin.math.roundToInt
import kotlin.math.min
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImagePainter
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.people.markdown.SvgPicture
import io.github.professorengineergit.tentako.features.people.markdown.WebPicture
import io.github.professorengineergit.tentako.features.people.markdown.pictureRequest
import kotlin.math.abs
import kotlinx.coroutines.launch

// pinch or double tap to zoom, drag down to close
object ImageViewer {
    var src by mutableStateOf<String?>(null)
        private set
    var alt by mutableStateOf("")
        private set

    /** something drawn by the app instead of a loaded picture */
    var drawing by mutableStateOf<(@Composable () -> Unit)?>(null)
        private set

    fun show(url: String, description: String = "") { drawing = null; src = url; alt = description }
    fun show(description: String, content: @Composable () -> Unit) { drawing = content; src = DRAWN; alt = description }
    fun dismiss() { src = null; drawing = null }

    private const val DRAWN = "drawing:"
}

@Composable
fun ImageViewerOverlay() {
    val src = ImageViewer.src ?: return
    Dialog(onDismissRequest = ImageViewer::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val scope = rememberCoroutineScope()
        val haptics = LocalHapticFeedback.current
        // where one was looking stays when the phone is turned: as a share of the picture, the pixels change
        var savedZoom by rememberSaveable(src) { mutableFloatStateOf(1f) }
        var savedX by rememberSaveable(src) { mutableFloatStateOf(0f) }
        var savedY by rememberSaveable(src) { mutableFloatStateOf(0f) }
        val window = LocalWindowInfo.current.containerSize
        val zoom = remember(src) { Animatable(savedZoom) }
        val pan = remember(src) { Animatable(Offset(savedX * window.width, savedY * window.height), Offset.VectorConverter) }
        LaunchedEffect(src, window) {
            snapshotFlow { zoom.value to pan.value }.collect { (z, p) ->
                savedZoom = z
                savedX = p.x / window.width.coerceAtLeast(1)
                savedY = p.y / window.height.coerceAtLeast(1)
            }
        }
        val drop = remember { Animatable(0f) }
        val fade = (1f - abs(drop.value) / 900f).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f * fade))
                .pointerInput(src) {
                    detectTapGestures(
                        onDoubleTap = { at ->
                            scope.launch {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                if (zoom.value > 1.05f) {
                                    launch { zoom.animateTo(1f, spring(0.8f, 400f)) }
                                    pan.animateTo(Offset.Zero, spring(0.8f, 400f))
                                } else {
                                    val target = 2.5f
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    launch { zoom.animateTo(target, spring(0.8f, 400f)) }
                                    pan.animateTo((center - at) * (target - 1f), spring(0.8f, 400f))
                                }
                            }
                        },
                        onTap = { if (zoom.value <= 1.05f) ImageViewer.dismiss() },
                    )
                }
                .pointerInput(src) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var dragging = false
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            val z = event.calculateZoom()
                            val p = event.calculatePan()
                            if (fingers >= 2 || zoom.value > 1.05f) {
                                scope.launch {
                                    val next = (zoom.value * z).coerceIn(1f, 6f)
                                    zoom.snapTo(next)
                                    val limit = Offset(size.width * (next - 1f) / 2f, size.height * (next - 1f) / 2f)
                                    val moved = pan.value + p
                                    pan.snapTo(Offset(moved.x.coerceIn(-limit.x, limit.x), moved.y.coerceIn(-limit.y, limit.y)))
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (fingers == 1 && (dragging || abs(p.y) > abs(p.x))) {
                                dragging = true
                                scope.launch { drop.snapTo(drop.value + p.y) }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (dragging) scope.launch {
                            if (abs(drop.value) > 220f) {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                ImageViewer.dismiss()
                            } else drop.animateTo(0f, spring(0.7f, 500f))
                        }
                        if (zoom.value < 1.05f) scope.launch { zoom.animateTo(1f); pan.animateTo(Offset.Zero) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val moved = Modifier.graphicsLayer {
                scaleX = zoom.value; scaleY = zoom.value
                translationX = pan.value.x; translationY = pan.value.y + drop.value
                val shrink = 1f - (abs(drop.value) / 3000f).coerceAtMost(0.15f)
                scaleX *= shrink; scaleY *= shrink
            }
            val drawing = ImageViewer.drawing
            if (drawing != null) Surface(moved, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Box(Modifier.fitted(window.width * 0.94f, window.height * 0.8f)) { drawing() }
            } else Loaded(src, window, moved)
            IconButton(onClick = ImageViewer::dismiss, modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp).graphicsLayer { alpha = fade }) {
                Icon(Icons.Filled.Close, stringResource(R.string.image_close), tint = Color.White)
            }
        }
    }
}

/** the content at its own size, drawn as large as fits into [width] x [height] */
private fun Modifier.fitted(width: Float, height: Float) = layout { measurable, _ ->
    val p = measurable.measure(Constraints())
    val scale = min(width / p.width.coerceAtLeast(1), height / p.height.coerceAtLeast(1))
    layout((p.width * scale).roundToInt(), (p.height * scale).roundToInt()) {
        p.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
    }
}

@Composable
private fun BoxScope.Loaded(src: String, window: IntSize, moved: Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // twice the screen, so zooming in shows more than the page did
    val request = remember(src, window) {
        with(density) { pictureRequest(context, src, natural = false, width = window.width.toDp().value * 2, height = window.height.toDp().value * 2) }
    }
    val painter = coil3.compose.rememberAsyncImagePainter(request)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val state by painter.state.collectAsState()
    val picture = (state as? AsyncImagePainter.State.Success)?.result?.image as? SvgPicture
    if (picture?.text != null) {
        Box(Modifier.fillMaxSize().padding(8.dp).then(moved), contentAlignment = Alignment.Center) {
            WebPicture(picture, painter, Modifier.aspectRatio(picture.cssWidth / picture.cssHeight, matchHeightConstraintsFirst = picture.cssWidth / picture.cssHeight < window.width.toFloat() / window.height.coerceAtLeast(1)))
        }
    } else {
        androidx.compose.foundation.Image(painter, ImageViewer.alt.ifEmpty { null }, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp).then(moved))
    }
    when (state) {
        is AsyncImagePainter.State.Loading -> CircularProgressIndicator(color = Color.White)
        is AsyncImagePainter.State.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text(stringResource(R.string.md_picture_error), color = Color.White, textAlign = TextAlign.Center)
            TextButton(onClick = { scope.launch { painter.again(context, src) } }) { Text(stringResource(R.string.md_picture_failed), color = Color.White) }
        }
        else -> Unit
    }
}
