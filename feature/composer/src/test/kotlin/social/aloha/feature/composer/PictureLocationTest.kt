// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureLocationTest {
    private fun jpeg(): File {
        val file = Files.createTempFile("picture", ".jpg").toFile().apply { deleteOnExit() }
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "21/1,18/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_MAKE, "Camera")
            saveAttributes()
        }
        return file
    }

    @Test
    fun `a JPEG loses its position in place and keeps the rest of its metadata`() {
        val file = jpeg()
        assertTrue(PictureLocation.removed(file, "image/jpeg"))
        val exif = ExifInterface(file)
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertEquals("Camera", exif.getAttribute(ExifInterface.TAG_MAKE))
    }

    @Test
    fun `a type that cannot be written to and holds a position has to be drawn again`() {
        assertFalse(PictureLocation.removed(jpeg(), "image/heic"))
    }

    @Test
    fun `a picture whose metadata cannot be read has to be drawn again`() {
        assertFalse(PictureLocation.removed(File("missing.jpg"), "image/jpeg"))
    }

    @Test
    fun `a position kept in XMP has to be drawn again`() {
        val file = Files.createTempFile("picture", ".jpg").toFile().apply { deleteOnExit() }
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_XMP, "<x:xmpmeta><exif:GPSLatitude>21,18N</exif:GPSLatitude></x:xmpmeta>")
            saveAttributes()
        }
        assertFalse(PictureLocation.removed(file, "image/jpeg"))
    }

    @Test
    fun `a video is left alone`() {
        assertTrue(PictureLocation.removed(jpeg(), "video/mp4"))
    }
}
