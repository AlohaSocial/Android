// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import social.aloha.core.designsystem.ThemeMode
import social.aloha.core.designsystem.ThemeSettings
import social.aloha.core.testing.checkAccessibility

/** The break reminder: its words, its heading, its one button and the back gesture, at 100 % and 200 % font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class BreakReminderScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private var dismissed = 0
    private var back: OnBackPressedDispatcher? = null

    private fun show(minutes: Int, mode: ThemeMode = ThemeMode.Light) {
        compose.enableAccessibilityChecks()
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            AlohaTheme(ThemeSettings(mode = mode)) { BreakReminderScreen(minutes, onDismiss = { dismissed++ }) }
        }
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun reminder() {
        show(30)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/break-reminder.png")
        compose.onNodeWithText("Time for a break?").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText(
            "You have been scrolling for 30 minutes. Maybe stretch, look away from the screen for a moment, " +
                "or come back later.",
        ).assertExists()
        compose.onNodeWithText("Keep scrolling").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7, fontScale = 2f)
    fun reminderLargeFont() {
        show(30, ThemeMode.Dark)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/break-reminder-large-font-dark.png")
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun oneMinuteIsSingular() {
        show(1)
        compose.onNodeWithText("You have been scrolling for 1 minute.", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun backDismisses() {
        show(30)
        compose.runOnIdle { checkNotNull(back).onBackPressed() }
        assertEquals(1, dismissed)
    }
}
