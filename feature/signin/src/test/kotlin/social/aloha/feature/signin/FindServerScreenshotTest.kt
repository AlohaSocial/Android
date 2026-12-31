// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import social.aloha.core.model.DirectoryServer
import social.aloha.core.testing.checkAccessibility

/** The servers with free accounts and one of them opened, also dark and at 200 % font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class FindServerScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val cloud = DirectoryServer(
        domain = "cloud.example",
        name = "Example Social",
        summary = "A friendly server for everyone.",
        description = "A friendly server for everyone, run by a small association since 2024.",
        languages = listOf("en", "de"),
        hostingCountry = "DE",
        operatorCountry = "NL",
        operatorName = "Example e.V.",
        operatorWebsite = "https://example.org/",
        moderators = 4,
        responseHours = 24,
        termsUrl = "https://cloud.example/terms",
        privacyUrl = "https://cloud.example/privacy",
        rules = listOf("Be kind.", "No spam, no scams."),
        minimumAge = 16,
        storageMegabytes = 2_000,
        needsApproval = true,
        needsEmail = true,
        signUpOpen = true,
        places = DirectoryServer.Places.Plenty,
        bluesky = true,
    )
    private val quiet = DirectoryServer(
        domain = "quiet.example",
        name = "Quiet Corner",
        summary = "Photos, books and long walks.",
        languages = listOf("fr"),
        hostingCountry = "FR",
        signUpOpen = true,
        places = DirectoryServer.Places.Few,
    )
    private val answered = ServerAnswer.Answered("help@cloud.example", listOf("Be kind.", "No spam."), open = true)

    @Test
    fun list() = capture("signin-find", FindServerUiState(ServerList.Loaded(listOf(cloud, quiet))))

    @Test
    @Config(qualifiers = "+de")
    fun listGerman() = capture("signin-find-de", FindServerUiState(ServerList.Loaded(listOf(cloud, quiet))))

    @Test
    fun loading() = capture("signin-find-loading", FindServerUiState())

    @Test
    fun empty() = capture("signin-find-empty", FindServerUiState(ServerList.Loaded(emptyList())))

    @Test
    fun failed() = capture("signin-find-failed", FindServerUiState(ServerList.Failed))

    @Test
    fun server() = capture("signin-find-server", FindServerUiState(opened = OpenedServer(cloud, answered)))

    @Test
    fun serverDark() = capture(
        "signin-find-server-dark",
        FindServerUiState(opened = OpenedServer(cloud, answered)),
        ThemeMode.Dark,
    )

    @Test
    @Config(fontScale = 2f)
    fun serverLargeFont() =
        capture("signin-find-server-font200", FindServerUiState(opened = OpenedServer(cloud, answered)))

    @Test
    @Config(qualifiers = "+de")
    fun serverGerman() = capture("signin-find-server-de", FindServerUiState(opened = OpenedServer(cloud, answered)))

    @Test
    fun closedServer() = capture(
        "signin-find-server-closed",
        FindServerUiState(opened = OpenedServer(quiet, answered.copy(open = false))),
    )

    @Test
    fun `the list says of every server whether it works with Bluesky, a server's own page too`() {
        var state by mutableStateOf(FindServerUiState(ServerList.Loaded(listOf(cloud, quiet))))
        compose.setContent { AlohaTheme { FindServerScreen(state, actions(mutableListOf())) } }
        compose.onNode(hasText("Example Social") and hasText("Works with Bluesky", substring = true)).assertExists()
        compose.onNode(hasText("Quiet Corner") and hasText("No Bluesky", substring = true)).assertExists()
        state = FindServerUiState(opened = OpenedServer(cloud, answered))
        compose.onNode(hasText("Bluesky") and hasText("Works with Bluesky")).assertExists()
        state = FindServerUiState(opened = OpenedServer(quiet))
        compose.onNode(hasText("Bluesky") and hasText("No Bluesky")).assertExists()
    }

    @Test
    fun `an opened server leads to its sign-up and to its pages`() {
        val done = mutableListOf<String>()
        show(FindServerUiState(opened = OpenedServer(cloud, answered)), done)
        for (label in listOf("Website", "Create an account here")) {
            compose.onNode(hasText(label)).performScrollTo().performClick()
        }
        assertEquals(listOf("page https://example.org/", "create cloud.example"), done)
    }

    private fun capture(name: String, state: FindServerUiState, mode: ThemeMode = ThemeMode.Light) {
        compose.enableAccessibilityChecks()
        show(state, mutableListOf(), mode)
        compose.onRoot().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private fun show(state: FindServerUiState, done: MutableList<String>, mode: ThemeMode = ThemeMode.Light) {
        compose.setContent { AlohaTheme(ThemeSettings(mode = mode)) { FindServerScreen(state, actions(done)) } }
    }

    private fun actions(done: MutableList<String>) = object : FindServerActions {
        override fun onTryAgain() = Unit

        override fun onOpen(server: DirectoryServer) = Unit

        override fun onCreateAccount(server: DirectoryServer) {
            done += "create ${server.domain}"
        }

        override fun onOpenPage(url: String) {
            done += "page $url"
        }

        override fun onOpenDirectory() = Unit

        override fun onOpenMastodonServers() = Unit

        override fun onBack() = Unit
    }
}
