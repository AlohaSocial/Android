// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test
import social.aloha.core.navigation.AccountKey
import social.aloha.core.navigation.ComposerKey
import social.aloha.core.navigation.DraftsKey
import social.aloha.core.navigation.FollowRequestsKey
import social.aloha.core.navigation.HomeKey
import social.aloha.core.navigation.OwnProfilePlace
import social.aloha.core.navigation.ProfileKey
import social.aloha.core.navigation.SettingsSectionKey

/** Saved, Drafts and Statistics live on the reader's own profile, and what led to them before leads there. */
class OwnProfileRoutesTest {
    @Test
    fun `the drafts a notification or shortcut opens are the Drafts tab of the reader's own profile`() {
        assertEquals(
            AccountKey("r", id = "6", open = OwnProfilePlace.Drafts),
            DraftsKey("r").asOwnProfile(serverAccountId = "6"),
        )
    }

    @Test
    fun `a draft picked from the drafts the composer opened takes the place of both`() {
        val stack = mutableListOf<NavKey>(HomeKey, ComposerKey("r"), DraftsKey("r"))
        stack.openDraft("r", "d1")
        assertEquals(listOf(HomeKey, ComposerKey("r", draftId = "d1")), stack)
    }

    @Test
    fun `a draft picked on the profile opens over it`() {
        val stack = mutableListOf<NavKey>(HomeKey, ProfileKey)
        stack.openDraft("r", "d1")
        assertEquals(listOf(HomeKey, ProfileKey, ComposerKey("r", draftId = "d1")), stack)
    }

    @Test
    fun `the account sheet's profile is the reader's own, on the tab its account chose`() {
        assertEquals(AccountKey("r", id = "6"), ownProfile("r", "6"))
    }

    @Test
    fun `the account sheet lists the reader's pages in the web's order, no main place and no tab of the profile`() {
        val everything = SwitcherAccount(
            "a",
            "Alice",
            "@alice@cloud.example",
            null,
            active = true,
            needsReauth = false,
            nextcloudSocial = true,
            collections = true,
        )
        assertEquals(
            listOf(
                AccountPlace.Profile,
                AccountPlace.FollowRequests,
                AccountPlace.Blocked,
                AccountPlace.Lists,
                AccountPlace.Collections,
                AccountPlace.Hashtags,
                AccountPlace.Interests,
                AccountPlace.Filters,
                AccountPlace.Announcements,
                AccountPlace.Server,
                AccountPlace.Settings,
            ),
            AccountPlace.entries.filter { it.offeredTo(everything) },
        )
        val elsewhere = everything.copy(nextcloudSocial = false, collections = false)
        assertEquals(
            setOf(AccountPlace.Collections, AccountPlace.Interests),
            AccountPlace.entries.filterNot { it.offeredTo(elsewhere) }.toSet(),
        )
    }

    @Test
    fun `each entry of the account sheet opens its own page`() {
        assertEquals(FollowRequestsKey("r"), AccountPlace.FollowRequests.key("r", "6"))
        assertEquals(SettingsSectionKey("server"), AccountPlace.Server.key("r", "6"))
        assertEquals(AccountPlace.entries.size, AccountPlace.entries.map { it.key("r", "6") }.toSet().size)
    }
}
