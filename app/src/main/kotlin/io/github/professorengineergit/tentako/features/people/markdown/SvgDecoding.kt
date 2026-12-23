package io.github.professorengineergit.tentako.features.people.markdown

import android.graphics.Canvas
import coil3.ImageLoader
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.getExtra
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.size.Dimension
import coil3.svg.Svg
import coil3.svg.isSvg
import coil3.toBitmap
import coil3.asImage
import kotlinx.coroutines.runInterruptible
import okio.Buffer
import kotlin.math.roundToInt

/** an SVG drawn to pixels. [text] is there when only a browser engine draws it right, see [WebPicture] */
class SvgPicture(private val still: coil3.Image, val cssWidth: Float, val cssHeight: Float, val text: String?, val moves: Boolean) : coil3.Image {
    override val size: Long get() = still.size + (text?.length ?: 0) * 2L
    override val width: Int get() = still.width
    override val height: Int get() = still.height
    override val shareable: Boolean get() = true
    override fun draw(canvas: Canvas) = still.draw(canvas)
}

private val naturalKey = coil3.Extras.Key(default = false)

/** draw it at its own size within the requested one, instead of filling that */
fun ImageRequest.Builder.naturalSize(natural: Boolean) = apply {
    extras[naturalKey] = natural
    memoryCacheKeyExtra("natural", natural.toString())
}

/** draws SVGs with as many pixels as they get on the screen: badges stay sharp */
class SvgPictures(private val parser: Svg.Parser = Svg.Parser.DEFAULT) : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
        if (result.mimeType != "image/svg+xml" && !DecodeUtils.isSvg(result.source.source())) return null
        return Decoder {
            runInterruptible {
                val source = result.source.source()
                require(!source.request(SvgText.MAX_LENGTH + 1L)) { "SVG too large" }
                decode(source.readUtf8(), options)
            }
        }
    }

    private fun decode(raw: String, options: Options): DecodeResult {
        require(!SvgText.hostile(raw)) { "SVG refused" }
        val browser = SvgText.needsBrowser(raw)
        val (w, h) = SvgText.size(raw)
        val natural = options.getExtra(naturalKey)
        val maxW = (options.size.width as? Dimension.Pixels)?.px?.toFloat() ?: Float.MAX_VALUE
        val maxH = (options.size.height as? Dimension.Pixels)?.px?.toFloat() ?: Float.MAX_VALUE
        val density = options.context.resources.displayMetrics.density
        val fit = minOf(maxW / w, maxH / h)
        val scale = minOf(if (natural || fit > 1e6f) minOf(density, fit) else fit, MAX_SIDE / w, MAX_SIDE / h)
        val width = (w * scale).roundToInt().coerceAtLeast(1)
        val height = (h * scale).roundToInt().coerceAtLeast(1)
        val still = try {
            draw(SvgText.flatten(raw), w, h, width, height, options)
        } catch (e: Exception) {
            // the browser may still manage
            if (!browser) throw e
            null
        }
        val image = still ?: android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).asImage()
        return DecodeResult(SvgPicture(image, w, h, raw.takeIf { browser }, browser && SvgText.moves(raw)), isSampled = !natural)
    }

    private fun draw(text: String, w: Float, h: Float, width: Int, height: Int, options: Options): coil3.Image {
        val svg = parser.parse(Buffer().writeUtf8(text))
        if (svg.viewBox == null) svg.viewBox = Svg.ViewBox(0f, 0f, w, h)
        svg.width("100%")
        svg.height("100%")
        svg.options(options)
        return svg.asImage(width, height).toBitmap(width, height).asImage()
    }

    private companion object {
        const val MAX_SIDE = 4096f
    }
}
