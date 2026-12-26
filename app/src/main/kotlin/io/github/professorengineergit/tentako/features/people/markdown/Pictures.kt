package io.github.professorengineergit.tentako.features.people.markdown

import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.gif.repeatCount
import coil3.network.HttpException
import coil3.request.ImageRequest
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.features.people.PeopleIcons
import io.github.professorengineergit.tentako.features.repos.imagesAllowed
import io.github.professorengineergit.tentako.ui.ImageViewer
import io.github.professorengineergit.tentako.ui.LinkMenu
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** own sizes of pictures seen before, so texts do not jump when they come back into view */
object PictureSizes {
    private const val MAX = 400
    private val sizes = mutableStateMapOf<String, Pair<Float, Float>>()
    private val order = ArrayDeque<String>()

    operator fun get(src: String): Pair<Float, Float>? = sizes[src]

    fun put(src: String, size: Pair<Float, Float>) {
        if (sizes[src] == size) return
        if (src !in sizes) order.addLast(src)
        sizes[src] = size
        while (order.size > MAX) sizes.remove(order.removeFirst())
    }
}

/** asks only for as many pixels as [width] x [height] dp hold: a photo of 100 megapixels would end the app */
fun pictureRequest(context: Context, src: String, natural: Boolean, width: Float, height: Float, moves: Boolean = true): ImageRequest {
    val density = context.resources.displayMetrics.density
    return ImageRequest.Builder(context).data(src)
        .size((width * density).roundToInt().coerceIn(1, 4096), (height * density).roundToInt().coerceIn(1, 4096))
        .naturalSize(natural)
        .apply { if (!moves) repeatCount(0) }
        .build()
}

/** without the copy that was kept, it may be the broken part */
internal suspend fun AsyncImagePainter.again(context: Context, src: String) {
    withContext(Dispatchers.IO) { runCatching { SingletonImageLoader.get(context).diskCache?.remove(src) } }
    restart()
}

/** size in CSS pixels. A bitmap that was made smaller filled the room it got, and its pixels say so well enough */
internal fun ownSize(image: coil3.Image): Pair<Float, Float>? = when {
    image is SvgPicture -> image.cssWidth to image.cssHeight
    image.width > 0 && image.height > 0 -> image.width.toFloat() to image.height.toFloat()
    else -> null
}

/** pictures without text between them. Web sizes are CSS px, taken as dp or badges turn into specks */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkdownImages(block: MdBlock.Images) {
    // a tall screenshot would fill several screens in landscape. tapping shows it whole
    val tallest = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }.value * 0.8f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val full = maxWidth.value
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (block.center) Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            block.items.forEach { BlockPicture(it, full, tallest) }
        }
    }
}

@Composable
private fun BlockPicture(image: MdImage, maxWidth: Float, maxHeight: Float) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val haptics = LocalHapticFeedback.current
    val moves = LocalSettings.current.motion != MotionLevel.OFF
    var asked by rememberSaveable(image.src) { mutableStateOf(false) }
    val load = imagesAllowed() || asked
    val wish = remember(image) { InlineSize(image.width, image.height, image.widthShare) }
    val known = remember(image) { wish.on(image.src) }
    val target = pictureSize(PictureSizes[known], wish, maxWidth, maxHeight)
    // the request must not depend on what it finds out, or everything loads twice
    val request = remember(image, maxWidth, maxHeight, moves, context) {
        val asWide = wish.share?.let { it * maxWidth } ?: wish.width?.toFloat()
        pictureRequest(
            context, image.src, natural = wish.none, width = (asWide ?: maxWidth).coerceAtMost(maxWidth),
            height = (wish.height?.toFloat() ?: maxHeight).coerceAtMost(maxHeight), moves = moves,
        )
    }
    val painter = rememberAsyncImagePainter(if (load) request else null)
    val state by painter.state.collectAsState()
    val done = state as? AsyncImagePainter.State.Success
    LaunchedEffect(done) { done?.result?.image?.let(::ownSize)?.let { PictureSizes.put(known, it) } }
    val failed = state is AsyncImagePainter.State.Error
    // one that failed says what it does until it is there
    var broken by remember(image.src) { mutableStateOf(false) }
    var trying by remember(image.src) { mutableStateOf(false) }
    LaunchedEffect(state) {
        when (val now = state) {
            is AsyncImagePainter.State.Success -> { broken = false; trying = false }
            is AsyncImagePainter.State.Error -> {
                broken = true
                if (trying) {
                    // an answer within a blink looks like none
                    delay(700)
                    trying = false
                    // 504 is also what the picture library says when there is no connection
                    val code = (now.result.throwable as? HttpException)?.response?.code?.takeIf { it != 504 }
                    Snacks.show(if (code == null) Snack(R.string.md_picture_unreachable) else Snack(R.string.md_picture_refused, listOf(code)))
                }
            }
            else -> Unit
        }
    }
    val online by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    LaunchedEffect(online.online) { if (online.online && painter.state.value is AsyncImagePainter.State.Error) painter.again(context, image.src) }
    val scope = rememberCoroutineScope()

    val open = {
        when {
            image.link != null -> runCatching { uri.openUri(image.link) }
            !load -> asked = true
            broken -> if (!trying) {
                trying = true
                scope.launch { painter.again(context, image.src) }
            }
            else -> ImageViewer.show(image.src, image.alt)
        }
    }
    val host = image.link?.let { runCatching { java.net.URI(it).host }.getOrNull() }
    val name = image.alt.ifEmpty { if (host != null) stringResource(R.string.md_picture_link, host) else stringResource(R.string.md_picture) }
    val touch = Modifier
        .pointerInput(image, load, broken, trying) {
            detectTapGestures(
                onTap = { open() },
                onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); LinkMenu.show(image.link ?: image.src) },
            )
        }
        .semantics { contentDescription = name; role = if (image.link != null) Role.Button else Role.Image; onClick { open(); true } }
    if (!load || failed || broken) {
        val action = when {
            !load -> R.string.md_picture_load
            trying || !failed -> R.string.md_picture_loading
            else -> R.string.md_picture_failed
        }
        // the text around can be selected, a button can't
        DisableSelection { PictureNote(name, stringResource(action).takeIf { image.link == null }, touch, maxWidth.dp) }
        return
    }
    val size = target ?: guess(wish, maxWidth, maxHeight)
    Box(Modifier.size(size.first.dp, size.second.dp).then(touch)) {
        val picture = done?.result?.image as? SvgPicture
        when {
            done == null -> Waiting()
            picture?.text != null -> WebPicture(picture, painter, Modifier.fillMaxSize()) { Waiting() }
            else -> Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** room for a picture nobody has seen yet: most without a size are badges */
private fun guess(wish: InlineSize, maxWidth: Float, maxHeight: Float): Pair<Float, Float> {
    val width = wish.share?.let { it * maxWidth } ?: wish.width?.toFloat()
    return when {
        width != null -> minOf(width, maxWidth).let { it to minOf(it / if (it > 200) 3f else 1f, maxHeight) }
        wish.height != null -> minOf(wish.height * 3f, maxWidth) to minOf(wish.height.toFloat(), maxHeight)
        else -> minOf(88f, maxWidth) to 20f
    }
}

@Composable
private fun Waiting() {
    // most are back within a frame or two, a grey flash would only draw the eye
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(120); late = true }
    if (late) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

/** in place of a picture that is not there: what it shows, and what a tap does */
@Composable
private fun PictureNote(name: String, action: String?, modifier: Modifier, maxWidth: Dp) {
    Row(
        modifier.widthIn(max = maxWidth).heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(PeopleIcons.Picture, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        if (action != null) Text(action, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
    }
}

/** draws [inner] but claims [size], given in pixels */
internal class SizedPainter(private val inner: Painter, private val size: Size) : Painter() {
    override val intrinsicSize: Size get() = size
    override fun DrawScope.onDraw() { with(inner) { draw(this@onDraw.size) } }
    override fun equals(other: Any?) = other is SizedPainter && other.inner == inner && other.size == size
    override fun hashCode() = inner.hashCode() * 31 + size.hashCode()
}
