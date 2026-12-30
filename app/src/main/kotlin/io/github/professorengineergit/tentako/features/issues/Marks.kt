package io.github.professorengineergit.tentako.features.issues

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow

enum class MarkKind { HIDE, BOX, PEN }

data class Spot(val x: Float, val y: Float)

/** All places go from 0 to 1, so they fit the picture in any size. [HIDE][MarkKind.HIDE] and [BOX][MarkKind.BOX] have two corners */
data class PictureMark(val kind: MarkKind, val points: List<Spot>)

/** pictures from another app that wait for the report they belong to */
object SharedPictures {
    val waiting = MutableStateFlow<List<Uri>>(emptyList())
}

/** the same drawing on the screen and in the file, so what is black here is black there */
internal object Marks {
    private const val RED = 0xFFFF3B30.toInt()
    private const val BLACK = 0xFF000000.toInt()

    fun add(marks: List<PictureMark>, kind: MarkKind, points: List<Spot>): List<PictureMark> {
        val inside = points.map { Spot(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
        if (kind == MarkKind.PEN) return if (inside.isEmpty()) marks else marks + PictureMark(kind, inside)
        val a = inside.firstOrNull() ?: return marks
        val b = inside.last()
        // a tap that slipped
        if (kotlin.math.abs(a.x - b.x) < 0.008f || kotlin.math.abs(a.y - b.y) < 0.003f) return marks
        return marks + PictureMark(kind, listOf(Spot(min(a.x, b.x), min(a.y, b.y)), Spot(max(a.x, b.x), max(a.y, b.y))))
    }

    /** whole pixels, a half covered one would still tell something */
    fun pixels(mark: PictureMark, width: Int, height: Int): IntArray {
        val (a, b) = mark.points
        return intArrayOf(floor(a.x * width).toInt(), floor(a.y * height).toInt(), ceil(b.x * width).toInt(), ceil(b.y * height).toInt())
    }

    fun draw(canvas: Canvas, marks: List<PictureMark>, width: Int, height: Int) {
        val line = max(3f, width / 130f)
        val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RED; style = Paint.Style.STROKE; strokeWidth = line; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val black = Paint().apply { color = BLACK; style = Paint.Style.FILL; isAntiAlias = false }
        // black comes last, nothing shines through it
        for (mark in marks.sortedBy { it.kind == MarkKind.HIDE }) when (mark.kind) {
            MarkKind.HIDE -> pixels(mark, width, height).let { (l, t, r, b) -> canvas.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), black) }
            MarkKind.BOX -> pixels(mark, width, height).let { (l, t, r, b) -> canvas.drawRoundRect(RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat()), line * 2, line * 2, red) }
            MarkKind.PEN -> {
                val path = Path()
                mark.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x * width, p.y * height) else path.lineTo(p.x * width, p.y * height) }
                if (mark.points.size == 1) mark.points[0].let { path.lineTo(it.x * width + 0.1f, it.y * height) }
                canvas.drawPath(path, red)
            }
        }
    }

    /** A new picture out of [from] and the marks. Nothing of the old file comes along, neither what is under the black nor where it was taken */
    fun burn(from: File, folder: File, marks: List<PictureMark>, png: Boolean, name: String): Attachments.Prepared {
        val bitmap = upright(from) ?: throw IllegalArgumentException("not a picture")
        draw(Canvas(bitmap), marks, bitmap.width, bitmap.height)
        val clear = png || bitmap.hasAlpha()
        var type = if (clear) "image/png" else "image/jpeg"
        val to = File(folder, "marked-" + from.name)
        to.outputStream().use { bitmap.compress(if (clear) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it) }
        if (to.length() > Attachments.MAX_IMAGE) {
            type = "image/jpeg"
            to.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }
        bitmap.recycle()
        return Attachments.Prepared(to, Attachments.fileName(name, type), type)
    }

    private fun upright(file: File): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), editable(Attachments.LONGEST_SIDE))
        return turned({ file.inputStream() }, Attachments.LONGEST_SIDE)
    }

    /** to draw on, in the size of a screen */
    fun preview(resolver: ContentResolver, uri: Uri, side: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), editable(side)) else turned({ resolver.openInputStream(uri) }, side)
    }.getOrNull()

    @androidx.annotation.RequiresApi(28)
    private fun editable(side: Int) = ImageDecoder.OnHeaderDecodedListener { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = true
        decoder.setTargetSampleSize(Attachments.sample(info.size.width, info.size.height, side))
    }

    private fun turned(open: () -> InputStream?, side: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = Attachments.sample(bounds.outWidth, bounds.outHeight, side); inMutable = true }
        val bitmap = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val degrees = when (runCatching { open()?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrNull()) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** into the photos, to pick it on the website. false: this phone needs a permission for that */
    fun keep(context: Context, picture: Attachments.Prepared): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, picture.name)
                put(MediaStore.Images.Media.MIME_TYPE, picture.type)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Tentako")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { out -> picture.file.inputStream().use { it.copyTo(out) } } != null
        }.getOrDefault(false)
    }
}
