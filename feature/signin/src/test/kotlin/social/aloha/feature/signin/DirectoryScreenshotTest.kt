// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.data.directory.DirectoryServer
import social.aloha.core.data.directory.Joining
import social.aloha.core.data.directory.Places
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.designsystem.ThemeMode
import social.aloha.core.designsystem.ThemeSettings
import social.aloha.core.testing.checkAccessibility

/** The Aloha Directory's list in each of its states, also in German, dark, on a tablet, at 200 % font and mirrored. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class DirectoryScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val called = mutableListOf<String>()

    private val hamburg = DirectoryServer(
        domain = "hallo.example.org",
        name = "Hallo Hamburg",
        joining = Joining.Approval,
        places = Places.Plenty,
        bluesky = true,
        description = "A friendly server for people in Hamburg and everybody who likes the sea.",
        languages = listOf("de", "en"),
        country = "DE",
        operator = "Example e.V.",
        termsUrl = "https://hallo.example.org/terms",
        privacyUrl = "https://hallo.example.org/privacy",
    )
    private val reef = DirectoryServer(
        domain = "reef.example.net",
        name = "The Reef",
        joining = Joining.Open,
        places = Places.Few,
        description = "Photos and slow talk.",
        languages = listOf("en"),
        country = "NL",
        operator = "The Reef Foundation",
    )
    private val full = reef.copy(domain = "full.example.org", name = "Full House", places = Places.Full, country = "US")
    private val listed = DirectoryContent.Listed(listOf(hamburg, reef, full))
    private val chosen = DirectoryUiState(
        listed,
        open = hamburg.domain,
        check = ServerCheck.Open(SignUp("https://hallo.example.org/signup", true, approvalRequired = true)),
    )

    @Before
    fun zone() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @Test
    fun list() = capture("directory-list", DirectoryUiState(listed))

    @Test
    fun listDark() = capture("directory-list-dark", DirectoryUiState(listed), ThemeMode.Dark)

    @Test
    @Config(qualifiers = "+de-rDE")
    fun listGerman() = capture("directory-list-de", DirectoryUiState(listed))

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
    fun listTablet() = capture("directory-list-tablet", DirectoryUiState(listed))

    @Test
    @Config(fontScale = 2f)
    fun listLargeFont() = capture("directory-list-font200", DirectoryUiState(listed))

    @Test
    @Config(qualifiers = "+ar-rXB-ldrtl")
    fun listRightToLeft() = capture("directory-list-rtl", DirectoryUiState(listed), direction = LayoutDirection.Rtl)

    @Test
    fun outOfDate() = capture(
        "directory-out-of-date",
        DirectoryUiState(listed.copy(asOf = Instant.parse("2026-11-14T02:02:04Z")), blueskyOnly = true),
    )

    @Test
    fun details() = capture("directory-details", DirectoryUiState(listed, open = hamburg.domain))

    @Test
    fun stillOpen() = capture("directory-chosen", chosen)

    @Test
    fun closedByNow() = capture("directory-closed-now", chosen.copy(check = ServerCheck.Closed))

    @Test
    fun fullDetails() = capture("directory-full", DirectoryUiState(listed.copy(listOf(full)), open = full.domain))

    @Test
    fun empty() = capture("directory-empty", DirectoryUiState(DirectoryContent.Listed(emptyList())))

    @Test
    @Config(qualifiers = "+de-rDE")
    fun emptyGerman() = capture("directory-empty-de", DirectoryUiState(DirectoryContent.Listed(emptyList())))

    @Test
    fun offline() = capture("directory-offline", DirectoryUiState(DirectoryContent.Failed(offline = true)))

    @Test
    fun loading() = capture("directory-loading", DirectoryUiState())

    @Test
    fun `only the first server that can be joined is suggested`() {
        show(DirectoryUiState(listed.copy(listOf(full))))
        compose.onNodeWithText("Suggested", substring = true).assertDoesNotExist()
    }

    @Test
    fun `without a server that works with Bluesky the filter says so`() {
        show(DirectoryUiState(listed.copy(listOf(reef)), blueskyOnly = true))
        compose.onNodeWithText("None of the servers listed works with Bluesky right now.").assertIsDisplayed()
        compose.onNodeWithText("Works with Bluesky").performClick()
        assertEquals(listOf("bluesky false"), called)
    }

    @Test
    fun `a chosen server leads to its sign-up or to signing in, and the website and the address stay`() {
        show(chosen)
        listOf("Create an account", "I already have an account", "Terms").forEach {
            compose.onNodeWithText(it).performClick()
        }
        assertEquals(listOf("create", "sign in hallo.example.org", "https://hallo.example.org/terms"), called)
    }

    @Test
    fun `a list that failed still leads to the website and the address`() {
        show(DirectoryUiState(DirectoryContent.Failed(offline = false)))
        listOf("Try again", "Enter a server’s address", "Open directory.aloha.social").forEach {
            compose.onNodeWithText(it).performClick()
        }
        assertEquals(listOf("again", "address", "https://directory.aloha.social"), called)
    }

    private fun show(
        state: DirectoryUiState,
        mode: ThemeMode = ThemeMode.Light,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.enableAccessibilityChecks()
        compose.setContent {
            // Robolectric does not apply the locale's direction to Compose by itself
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                AlohaTheme(ThemeSettings(mode = mode)) { DirectoryScreen(state, actions, exits) }
            }
        }
    }

    private fun capture(
        name: String,
        state: DirectoryUiState,
        mode: ThemeMode = ThemeMode.Light,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        show(state, mode, direction)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val exits = DirectoryExits(
        onBack = { called += "back" },
        onPage = { called += it },
        onEnterAddress = { called += "address" },
        onSignIn = { called += "sign in $it" },
        onCreateAccount = { called += "create" },
    )

    private val actions = object : DirectoryActions {
        override fun onTryAgain() {
            called += "again"
        }

        override fun onBlueskyOnly(only: Boolean) {
            called += "bluesky $only"
        }

        override fun onToggle(domain: String) {
            called += "toggle $domain"
        }

        override fun onChoose(domain: String) {
            called += "choose $domain"
        }
    }
}
