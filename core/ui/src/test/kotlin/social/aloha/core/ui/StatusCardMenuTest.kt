// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.html.RichTextCache
import social.aloha.core.model.SensitiveMediaPolicy
import social.aloha.core.testing.StatusSamples

/** Pressing and holding a post opens the menu its button opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class StatusCardMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private val chosen = mutableListOf<StatusMenuItem>()
    private val opened = mutableListOf<String>()

    private val actions = object : StatusActions {
        override fun onOpen(statusId: String) {
            opened += statusId
        }
        override fun onProfile(accountId: String) = Unit
        override fun onLink(target: RichLinkTarget) = Unit
        override fun onMedia(row: StatusRowUi, index: Int) = Unit
        override fun onReply(row: StatusRowUi) = Unit
        override fun onBoost(row: StatusRowUi) = Unit
        override fun onFavourite(row: StatusRowUi) = Unit
        override fun onBookmark(row: StatusRowUi) = Unit
        override fun onVote(row: StatusRowUi, choices: List<Int>) = Unit
        override fun onReact(row: StatusRowUi, name: String, add: Boolean) = Unit
        override fun onMenu(row: StatusRowUi, item: StatusMenuItem) {
            chosen += item
        }
    }

    @Test
    fun `holding a post opens its menu, and does not open the post`() {
        compose.setContent {
            AlohaTheme {
                val row = StatusRowMapper(RichTextCache(), RichTextColors.fromTheme())
                    .map(StatusSamples.post("<p>Aloha</p>"), "1")
                StatusCard(row, StatusSamples.NOW, SensitiveMediaPolicy.Blur, actions)
            }
        }
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription).and(
                SemanticsMatcher("has custom actions") { it.config.contains(SemanticsActions.CustomActions) },
            ),
        ).performTouchInput { longClick() }
        compose.onNodeWithText("Copy link").performClick()
        assertEquals(listOf(StatusMenuItem.CopyLink), chosen)
        assertEquals(emptyList<String>(), opened)
    }
}
