// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.designsystem.ThemeMode
import social.aloha.core.designsystem.ThemeSettings
import social.aloha.core.testing.checkAccessibility
import social.aloha.feature.timeline.TimelineFeed

/** The empty shell on a phone (navigation bar) and a tablet (navigation rail), and the accounts sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class AppShellScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun shellOnPhone() = capture("shell-phone")

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
    fun shellOnTablet() = capture("shell-tablet")

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun shellOnPhoneDark() = capture("shell-phone-dark", ThemeMode.Dark)

    /** At 200 % font the bar's labels shrink to fit their items, none cut off. */
    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7, fontScale = 2f)
    fun shellOnPhoneLargeFont() = capture("shell-phone-large-font")

    /** Below 100 % font the labels keep the size the reader chose. */
    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7, fontScale = 0.85f)
    fun shellOnPhoneSmallFont() = capture("shell-phone-small-font")

    /** Every destination's selected icon differs in shape, not only colour; Shorts is the one that did not. */
    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun shellOnPhoneShortsSelected() = capture("shell-phone-shorts", select = "Shorts")

    /** The sheet is a window of its own, which only a capture of the whole screen includes. */
    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun accounts() = captureAccounts("shell-accounts", ThemeMode.Light)

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun accountsDark() = captureAccounts("shell-accounts-dark", ThemeMode.Dark)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureAccounts(name: String, mode: ThemeMode) {
        val accounts = listOf(
            SwitcherAccount(
                "a",
                "Alice Example",
                "@alice@cloud.example",
                null,
                active = true,
                needsReauth = false,
                nextcloudSocial = true,
                collections = true,
            ),
            SwitcherAccount("b", "Alice at work", "@alice@mastodon.example", null, active = false, needsReauth = true),
        )
        compose.enableAccessibilityChecks()
        compose.setContent {
            AlohaTheme(ThemeSettings(mode = mode)) {
                AccountSheet(accounts, {}, AccountLinks(), {}, {}, {}, focus = false, onFocus = {})
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun locked() {
        var asked = 0
        compose.enableAccessibilityChecks()
        compose.setContent { AlohaTheme(ThemeSettings(mode = ThemeMode.Light)) { LockScreen(onUnlock = { asked++ }) } }
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/locked.png")
        // the prompt comes at once, and again from the button
        compose.onNodeWithText("Unlock").performClick()
        org.junit.Assert.assertEquals(2, asked)
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
    fun `Activities and Direct messages say how much is unread, from each feed of a phone`() {
        shell()
        compose.onNodeWithContentDescription("Activities, 3 unread").assertExists()
        compose.onNodeWithContentDescription("Direct messages, 1 unread").assertExists()
        compose.onNodeWithText("Videos").performClick()
        compose.onNodeWithContentDescription("Activities, 3 unread").assertExists()
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
    fun `a rail has them itself, so the feeds do not repeat them`() {
        shell()
        compose.onNodeWithText("Activities").assertExists()
        compose.onNodeWithText("Direct messages").assertExists()
        compose.onNodeWithContentDescription("Activities, 3 unread").assertDoesNotExist()
    }

    private fun shell(mode: ThemeMode = ThemeMode.Light) = compose.setContent {
        AlohaTheme(ThemeSettings(mode = mode)) {
            AlohaApp(
                "a",
                "1",
                unread = Unread(notifications = 3, messages = 1),
                accountButton = { Icon(AlohaIcons.Profile, contentDescription = null) },
                timeline = { feed, _, links, button -> Feed(feed.label(), button, links.inbox) },
                nowPlaying = {},
            )
        }
    }

    private fun capture(name: String, mode: ThemeMode = ThemeMode.Light, select: String? = null) {
        compose.enableAccessibilityChecks()
        shell(mode)
        select?.let { compose.onNodeWithText(it).performClick() }
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }
}

/** The stand-in for a timeline: its bar with the account button and what the shell puts at the top right. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Feed(name: String, accountButton: @Composable () -> Unit, inbox: @Composable () -> Unit) {
    Column {
        TopAppBar(title = {}, navigationIcon = accountButton, actions = { inbox() })
        Placeholder(name)
    }
}

/** What the stand-in for a timeline says: which of them it stands for. */
@Composable
private fun TimelineFeed.label(): String = when (this) {
    is TimelineFeed.Mode -> mode.name
    else -> stringResource(R.string.destination_home)
}
