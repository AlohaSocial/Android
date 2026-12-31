// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.navigation.AnnouncementsKey
import social.aloha.core.navigation.BlockedKey
import social.aloha.core.navigation.CollectionsKey
import social.aloha.core.navigation.FiltersKey
import social.aloha.core.navigation.FollowRequestsKey
import social.aloha.core.navigation.HashtagsKey
import social.aloha.core.navigation.InterestsKey
import social.aloha.core.navigation.ListsKey
import social.aloha.core.navigation.SettingsKey
import social.aloha.core.navigation.SettingsSectionKey
import social.aloha.feature.settings.SERVER_SECTION_KEY

/** Where the account button's sheet leads, one [AccountPlace] at a time. */
data class AccountLinks(val open: (AccountPlace) -> Unit = {})

/**
 * Where the account sheet leads, in the order the web and the Apple app have them. What the reader saved,
 * drafted and counted is on their profile; Activities, Direct messages and Discover are main places of their own.
 */
enum class AccountPlace(@param:StringRes val label: Int, val icon: ImageVector) {
    Profile(R.string.accounts_profile, AlohaIcons.Profile),
    FollowRequests(R.string.accounts_follow_requests, AlohaIcons.FollowRequests),
    Blocked(R.string.accounts_blocked, AlohaIcons.Blocked),
    Lists(R.string.accounts_lists, AlohaIcons.Lists),
    Collections(R.string.accounts_collections, AlohaIcons.Collection),
    Hashtags(R.string.accounts_hashtags, AlohaIcons.Hashtag),
    Interests(R.string.accounts_interests, AlohaIcons.Interests),
    Filters(R.string.accounts_filters, AlohaIcons.Filtered),
    Announcements(R.string.accounts_announcements, AlohaIcons.Announcements),
    Server(R.string.accounts_server, AlohaIcons.About),
    Settings(R.string.accounts_settings, AlohaIcons.Settings),
    ;

    /** Whether the server of [account] has it: interests only Aloha Social keeps, collections not every one. */
    fun offeredTo(account: SwitcherAccount): Boolean = when (this) {
        Interests -> account.nextcloudSocial
        Collections -> account.collections
        else -> true
    }
}

internal fun AccountPlace.key(readerId: String, serverAccountId: String): NavKey = when (this) {
    AccountPlace.Profile -> ownProfile(readerId, serverAccountId)
    AccountPlace.FollowRequests -> FollowRequestsKey(readerId)
    AccountPlace.Blocked -> BlockedKey(readerId)
    AccountPlace.Lists -> ListsKey(readerId)
    AccountPlace.Collections -> CollectionsKey(readerId)
    AccountPlace.Hashtags -> HashtagsKey(readerId)
    AccountPlace.Interests -> InterestsKey(readerId)
    AccountPlace.Filters -> FiltersKey(readerId)
    AccountPlace.Announcements -> AnnouncementsKey(readerId)
    AccountPlace.Server -> SettingsSectionKey(SERVER_SECTION_KEY)
    AccountPlace.Settings -> SettingsKey
}
