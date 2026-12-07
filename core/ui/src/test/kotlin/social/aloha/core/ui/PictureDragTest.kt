// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import coil3.imageLoader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class PictureDragTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `a loaded picture is dragged out as a copy of what the cache holds, with its type`() {
        val url = "https://example.social/media/sunset"
        val png = java.io.ByteArrayOutputStream().also {
            createBitmap(4, 3).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val cache = checkNotNull(context.imageLoader.diskCache)
        checkNotNull(cache.openEditor(url)).run {
            cache.fileSystem.write(data) { write(png) }
            commit()
        }
        val (file, type) = checkNotNull(cachedCopy(context, url))
        assertEquals("image/png", type)
        assertEquals("png", file.extension)
        assertArrayEquals(png, file.readBytes())
    }

    @Test
    fun `a picture not loaded yet starts no drag`() {
        assertNull(cachedCopy(context, "https://example.social/media/elsewhere"))
    }
}
