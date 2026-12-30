package io.github.professorengineergit.tentako.features.issues

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [27, 36], application = Application::class)
class MarksTest {
    @get:Rule val folder = TemporaryFolder()

    private val hide = PictureMark(MarkKind.HIDE, listOf(Spot(0.25f, 0.25f), Spot(0.5f, 0.5f)))

    private fun picture(name: String, format: Bitmap.CompressFormat): File {
        val bitmap = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        // a different color everywhere, so anything left of it would show
        for (y in 0 until 800) for (x in 0 until 400) bitmap.setPixel(x, y, Color.rgb(100 + x % 150, 80 + y % 170, 200))
        return folder.newFile(name).also { file -> file.outputStream().use { bitmap.compress(format, 100, it) } }
    }

    @Test fun blackLeavesNothingBelow() {
        for ((name, format) in listOf("a.png" to Bitmap.CompressFormat.PNG, "a.jpg" to Bitmap.CompressFormat.JPEG)) {
            val png = format == Bitmap.CompressFormat.PNG
            val result = Marks.burn(picture(name, format), folder.root, listOf(hide), png, name)
            val after = BitmapFactory.decodeFile(result.file.path)
            assertEquals(400, after.width)
            // away from the edge, jpeg mixes neighbours in blocks of 16
            for (y in 210 until 384) for (x in 112 until 190) after.getPixel(x, y).let { assertTrue("$name $x,$y", Color.red(it) < 6 && Color.green(it) < 6 && Color.blue(it) < 6) }
            if (png) assertEquals(Color.BLACK, after.getPixel(100, 200))
            assertNotEquals(Color.BLACK, after.getPixel(20, 20))
        }
    }

    @Test fun placeAndCameraStayAtHome() {
        val file = picture("b.jpg", Bitmap.CompressFormat.JPEG)
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_MAKE, "Phone")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "52/1,31/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            saveAttributes()
        }
        val after = ExifInterface(Marks.burn(file, folder.root, listOf(hide), false, "b.jpg").file.path)
        assertNull(after.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(after.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
    }

    @Test fun aSlippedTapMarksNothing() {
        assertEquals(emptyList<PictureMark>(), Marks.add(emptyList(), MarkKind.HIDE, listOf(Spot(0.5f, 0.5f), Spot(0.501f, 0.5f))))
        assertEquals(1, Marks.add(emptyList(), MarkKind.PEN, listOf(Spot(0.5f, 0.5f))).size)
    }

    @Test fun anyDirectionAndPastTheEdge() {
        val mark = Marks.add(emptyList(), MarkKind.HIDE, listOf(Spot(0.8f, 1.4f), Spot(-0.2f, 0.5f))).single()
        assertEquals(listOf(Spot(0f, 0.5f), Spot(0.8f, 1f)), mark.points)
        assertEquals(listOf(0, 50, 81, 100), Marks.pixels(mark, 101, 100).toList())
    }
}
