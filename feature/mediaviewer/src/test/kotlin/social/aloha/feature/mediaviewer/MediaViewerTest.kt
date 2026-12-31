// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.mediaviewer

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.data.timeline.Toggle
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.designsystem.ThemeMode
import social.aloha.core.designsystem.ThemeSettings
import social.aloha.core.model.MediaAttachment
import social.aloha.core.testing.StatusSamples
import social.aloha.core.testing.checkAccessibility

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class MediaViewerTest {
    @get:Rule
    val compose = createComposeRule()

    private val asked = mutableListOf<String>()

    private val actions = object : MediaViewerActions {
        override fun onClose() {
            asked += "close"
        }

        override fun onSave(attachment: MediaAttachment) {
            asked += "save"
        }

        override fun onShare(attachment: MediaAttachment) {
            asked += "share"
        }

        override fun onCopy(attachment: MediaAttachment) {
            asked += "copy"
        }

        override fun onOpenInBrowser(attachment: MediaAttachment) {
            asked += "browser"
        }

        override fun onReport() {
            asked += "report"
        }

        override fun onReply() {
            asked += "reply"
        }

        override fun onToggle(toggle: Toggle) {
            asked += toggle.name
        }

        override var readsText: Boolean = false

        override fun onReadText(attachment: MediaAttachment) {
            asked += "text ${attachment.id}"
        }
    }

    private val pictures =
        listOf(StatusSamples.image("a"), StatusSamples.image("b", alt = null), StatusSamples.image("c"))

    private fun show(start: Int) {
        compose.setContent {
            AlohaTheme(ThemeSettings(mode = ThemeMode.Dark)) { MediaViewer(pictures, start, { emptyList() }, actions) }
        }
    }

    @Test
    fun `zooming and closing are buttons too, for whoever cannot pinch or drag`() {
        show(start = 0)
        compose.onNodeWithContentDescription("Zoom out").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Zoom in").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Zoom out").assertIsEnabled()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        assertEquals(listOf("close"), asked)
    }

    @Test
    fun `a pinch zooms the picture by as much as the fingers spread, however many moves come between frames`() {
        show(start = 0)
        compose.onRoot().performTouchInput {
            pinch(
                center - Offset(0f, 50f),
                center - Offset(0f, 400f),
                center + Offset(0f, 50f),
                center + Offset(0f, 400f),
                durationMillis = 400,
            )
        }
        compose.onNodeWithContentDescription("Zoom out").assertIsEnabled()
        compose.onNodeWithContentDescription("Zoom in").assertIsNotEnabled()
    }

    @Test
    fun `the author's description reads under the picture`() {
        show(start = 0)
        compose.onNodeWithText("A sunny beach").assertExists()
    }

    @Test
    fun `a picture without a description shows none`() {
        show(start = 1)
        compose.onNodeWithText("A sunny beach").assertDoesNotExist()
    }

    @Test
    fun `the post's own actions are in the viewer`() {
        compose.setContent {
            AlohaTheme(ThemeSettings(mode = ThemeMode.Dark)) {
                MediaViewer(pictures, 0, { emptyList() }, actions, status = StatusSamples.post())
            }
        }
        compose.onNodeWithContentDescription("Favorite").performClick()
        compose.onNodeWithContentDescription("Reply").performClick()
        assertEquals(listOf("Favourite", "reply"), asked)
    }

    @Test
    fun `a picture's text is offered only once the reader turned it on`() {
        show(start = 0)
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Text in photo").assertDoesNotExist()
        compose.onNodeWithText("Report").performClick()

        actions.readsText = true
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Text in photo").performClick()
        assertEquals(listOf("report", "text a"), asked)
    }

    @Test
    fun pictureText() {
        compose.enableAccessibilityChecks()
        compose.setContent {
            AlohaTheme(ThemeSettings(mode = ThemeMode.Light)) {
                PictureTextContent(PictureText.Read("SURF REPORT\nWaves 2 m, wind offshore"), onDismiss = {})
            }
        }
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/media-viewer-text.png")
    }

    @Test
    fun viewer() {
        compose.enableAccessibilityChecks()
        show(start = 0)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/media-viewer.png")
    }

    @Test
    @Config(fontScale = 2f)
    fun viewerLargeFont() {
        compose.enableAccessibilityChecks()
        show(start = 0)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/media-viewer-font200.png")
    }
}
