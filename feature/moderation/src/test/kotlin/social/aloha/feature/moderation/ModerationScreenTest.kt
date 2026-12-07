// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.moderation

import android.app.Application
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.model.Account
import social.aloha.core.model.AdminAccount
import social.aloha.core.model.AdminAccountAction
import social.aloha.core.model.AdminCohort
import social.aloha.core.model.AdminDimension
import social.aloha.core.model.AdminDimensionEntry
import social.aloha.core.model.AdminLink
import social.aloha.core.model.AdminMeasure
import social.aloha.core.model.AdminReport
import social.aloha.core.model.AdminTag
import social.aloha.core.model.ModeratorRole
import social.aloha.core.model.ReportCategory
import social.aloha.core.model.ServerActivity
import social.aloha.core.network.endpoints.AdminAccountEndpoints.Standing
import social.aloha.core.testing.StatusSamples

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ModerationScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val spammer = Account(id = "9", username = "spam", acct = "spam@bad.example", displayName = "Cheap Pills")

    private val state = ModerationState(
        role = ModeratorRole(ModeratorRole.ADMINISTRATOR),
        reports = listOf(
            AdminReport(
                id = "1",
                category = "spam",
                comment = "Posts the same link to everyone who mentions a pharmacy.",
                account = Account(id = "2", username = "bob", acct = "bob"),
                targetAccount = spammer,
                statuses = listOf(StatusSamples.post("<p>Cheap pills, today only: example.test</p>")),
            ),
        ),
        accounts = listOf(AdminAccount(id = "9", username = "spam", domain = "bad.example", account = spammer)),
        tags = listOf(AdminTag(id = "37", name = "aloha", uses = 12, accounts = 5, requiresReview = true)),
        posts = emptyList(),
        links = listOf(AdminLink("12", "https://news.example/aloha", "Aloha Social ships", "News Example")),
        hiddenTags = listOf("casino"),
    )

    @Test
    fun `a report is taken, resolved or acted on, and acting asks first`() {
        val acted = mutableListOf<AdminAccountAction>()
        compose.enableAccessibilityChecks()
        compose.setContent {
            AlohaTheme {
                ModerationScreen(state, ModerationActions(onActOnReport = { _, action -> acted += action }), {}, {})
            }
        }
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-reports.png")
        compose.onNodeWithText("Suspend").performClick()
        compose.onNodeWithText("Suspend @spam@bad.example?").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-suspend.png")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<AdminAccountAction>(), acted)
    }

    @Test
    @Config(fontScale = 2f)
    fun `a report is taken, resolved or acted on, at twice the font size`() {
        compose.enableAccessibilityChecks()
        compose.setContent { AlohaTheme { ModerationScreen(state, ModerationActions(), {}, {}) } }
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-reports-font200.png")
    }

    @Test
    fun `accounts and trends each have their tab`() {
        compose.enableAccessibilityChecks()
        compose.setContent {
            AlohaTheme { ModerationScreen(state, ModerationActions(), {}, {}, initialTab = ModerationTab.Accounts) }
        }
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-accounts.png")
        compose.onNodeWithText("Trends").performClick()
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-trends.png")
    }

    @Test
    fun `a report is filed under another category from its menu`() {
        val filed = mutableListOf<ReportCategory>()
        compose.setContent {
            AlohaTheme {
                ModerationScreen(state, ModerationActions(onRecategorise = { _, picked -> filed += picked }), {}, {})
            }
        }
        compose.onNodeWithText("Filed under: Spam").performClick()
        compose.onNodeWithText("Illegal").performClick()
        assertEquals(listOf(ReportCategory.Legal), filed)
    }

    @Test
    fun `a suspended account's posts are deleted only after a yes`() {
        val deleted = mutableListOf<String>()
        val suspended = state.copy(
            standing = Standing.Suspended,
            accounts = state.accounts?.map { it.copy(suspended = true) },
        )
        compose.enableAccessibilityChecks()
        compose.setContent {
            AlohaTheme {
                ModerationScreen(
                    suspended,
                    ModerationActions(onDeleteContent = { deleted += it }),
                    {},
                    {},
                    initialTab = ModerationTab.Accounts,
                )
            }
        }
        compose.onNodeWithText("Delete posts").performClick()
        compose.onNodeWithText("Delete everything @spam@bad.example posted?").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-delete-content.png")
        assertEquals(emptyList<String>(), deleted)
        compose.onAllNodesWithText("Delete posts").onLast().performClick()
        assertEquals(listOf("9"), deleted)
    }

    @Test
    fun `the server's activity reads as numbers, lists and months`() {
        val activity = ServerActivity(
            measures = listOf(
                AdminMeasure("active_users", total = 90, previousTotal = 60, daily = List(30) { 3L }),
                AdminMeasure("new_users", total = 4, previousTotal = 1, daily = List(30) { 0L }),
                AdminMeasure("interactions", total = 1_240, previousTotal = 980, daily = List(30) { 0L }),
                AdminMeasure("opened_reports", total = 3, previousTotal = 5, daily = List(30) { 0L }),
                AdminMeasure("resolved_reports", total = 3, previousTotal = 4, daily = List(30) { 0L }),
            ),
            dimensions = listOf(
                AdminDimension(
                    "servers",
                    listOf(AdminDimensionEntry("mastodon.social", "412"), AdminDimensionEntry("chaos.social", "97")),
                ),
                AdminDimension(
                    "software_versions",
                    listOf(AdminDimensionEntry("Aloha Social", "0.27.0"), AdminDimensionEntry("Nextcloud", "33.0.1")),
                ),
            ),
            cohorts = listOf(
                AdminCohort(Instant.parse("2026-11-01T00:00:00Z"), listOf(1.0, 0.5)),
                AdminCohort(Instant.parse("2026-12-01T00:00:00Z"), listOf(1.0)),
            ),
        )
        compose.enableAccessibilityChecks()
        compose.setContent { AlohaTheme { Activity(ActivityState(activity), {}) } }
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onNodeWithText("30 days before: 2").assertExists()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-activity.png")
    }

    @Test
    fun `a token without the admin scopes asks for them`() {
        var allowed = false
        compose.enableAccessibilityChecks()
        compose.setContent {
            AlohaTheme {
                ModerationScreen(state.copy(consent = true), ModerationActions(onAllow = { allowed = true }), {}, {})
            }
        }
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onRoot().captureRoboImage("src/test/screenshots/moderation-consent.png")
        compose.onNodeWithText("Allow moderation").performClick()
        assertEquals(true, allowed)
    }
}
