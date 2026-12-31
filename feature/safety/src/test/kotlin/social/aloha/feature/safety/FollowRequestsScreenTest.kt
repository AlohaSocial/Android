// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.safety

import android.app.Application
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.testing.checkAccessibility

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class FollowRequestsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val asked = mutableListOf<String>()

    private val actions = FollowRequestsActions(
        onAnswer = { id, accept -> asked += "$id:$accept" },
        onProfile = { asked += "profile:$it" },
        onRetry = { asked += "retry" },
    )

    private val two = FollowRequestsState(
        waiting = listOf(
            Kept("7", "Kai", "@kai@waves.example", null),
            Kept("8", "Lani Kealoha of the North Shore", "@lani@a-server-with-a-long-name.example", null),
        ),
        loading = false,
    )

    private fun show(state: FollowRequestsState) = compose.setContent {
        AlohaTheme { FollowRequestsScreen(state, actions, {}, { asked += "back" }) }
    }

    private fun capture(state: FollowRequestsState, name: String) {
        compose.enableAccessibilityChecks()
        show(state)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun requests() = capture(two, "follow-requests")

    @Test
    @Config(qualifiers = "+night")
    fun requestsDark() = capture(two, "follow-requests-dark")

    @Test
    @Config(fontScale = 2f)
    fun requestsLargeFont() = capture(two, "follow-requests-font200")

    @Test
    fun none() = capture(FollowRequestsState(emptyList(), loading = false), "follow-requests-none")

    @Test
    fun `each request is accepted or declined, its button naming whose it is, and opens a profile`() {
        show(two)
        compose.onNode(hasText("Follow requests") and isHeading()).assertExists()
        compose.onNodeWithContentDescription("Accept Kai").performClick()
        compose.onNodeWithContentDescription("Decline Lani Kealoha of the North Shore").performClick()
        compose.onNodeWithText("@kai@waves.example", useUnmergedTree = true).performClick()
        assertEquals(listOf("7:true", "8:false", "profile:7"), asked)
    }

    @Test
    fun `a list that could not be read offers to try again`() {
        show(FollowRequestsState(loading = false, failed = true))
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), asked)
    }
}
