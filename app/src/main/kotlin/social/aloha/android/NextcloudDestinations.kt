// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.navigation.AccountExportKey
import social.aloha.core.navigation.AccountImportKey
import social.aloha.core.navigation.AuthorizedAppsKey
import social.aloha.core.navigation.BlueskyAccountKey
import social.aloha.core.navigation.ChannelsKey
import social.aloha.core.navigation.LookingBackKey
import social.aloha.core.navigation.ModerationListsKey
import social.aloha.core.navigation.MoveAccountKey
import social.aloha.feature.settings.NEXTCLOUD_SECTION_KEY
import social.aloha.feature.settings.NEXTCLOUD_SECTION_ORDER
import social.aloha.feature.settings.R as SettingsR
import social.aloha.feature.settings.SettingsDestination

/** The Nextcloud section's own key, where connecting the Nextcloud starts. */
internal const val NEXTCLOUD_SECTION = NEXTCLOUD_SECTION_KEY

// right after the Nextcloud section, which connects what these pages need
private const val LOOKING_BACK_ORDER = NEXTCLOUD_SECTION_ORDER + 1
private const val CHANNELS_ORDER = NEXTCLOUD_SECTION_ORDER + 2
private const val AUTHORIZED_APPS_ORDER = NEXTCLOUD_SECTION_ORDER + 3
private const val EXPORT_ORDER = NEXTCLOUD_SECTION_ORDER + 4
private const val IMPORT_ORDER = NEXTCLOUD_SECTION_ORDER + 5
private const val MOVE_ORDER = NEXTCLOUD_SECTION_ORDER + 6
private const val BLUESKY_ORDER = NEXTCLOUD_SECTION_ORDER + 7
private const val MODERATION_LISTS_ORDER = NEXTCLOUD_SECTION_ORDER + 8

/**
 * What only the Nextcloud session reaches on Aloha Social, listed for every account there: a page
 * says itself when the Nextcloud is not connected yet.
 */
internal fun nextcloudDestinations(readerId: String, backStack: MutableList<NavKey>) = listOf(
    SettingsDestination("looking-back", LOOKING_BACK_ORDER, SettingsR.string.looking_back_title, AlohaIcons.OnThisDay) {
        backStack.push(LookingBackKey(readerId))
    },
    SettingsDestination("channels", CHANNELS_ORDER, SettingsR.string.channels_title, AlohaIcons.Video) {
        backStack.push(ChannelsKey(readerId))
    },
    SettingsDestination("authorized-apps", AUTHORIZED_APPS_ORDER, SettingsR.string.apps_title, AlohaIcons.Apps) {
        backStack.push(AuthorizedAppsKey(readerId))
    },
    SettingsDestination("export", EXPORT_ORDER, SettingsR.string.export_title, AlohaIcons.Download) {
        backStack.push(AccountExportKey(readerId))
    },
    SettingsDestination("import", IMPORT_ORDER, SettingsR.string.import_title, AlohaIcons.Upload) {
        backStack.push(AccountImportKey(readerId))
    },
    SettingsDestination("move", MOVE_ORDER, SettingsR.string.move_title, AlohaIcons.Move) {
        backStack.push(MoveAccountKey(readerId))
    },
    SettingsDestination("bluesky", BLUESKY_ORDER, SettingsR.string.bluesky_title, AlohaIcons.Feed) {
        backStack.push(BlueskyAccountKey(readerId))
    },
    SettingsDestination(
        "moderation-lists",
        MODERATION_LISTS_ORDER,
        SettingsR.string.moderation_lists_title,
        AlohaIcons.Muted,
    ) {
        backStack.push(ModerationListsKey(readerId))
    },
)

/** Video mode's way to the reader's own channels, where the server has them. */
@Composable
internal fun ChannelsLink(onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.s), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onOpen) {
            Icon(AlohaIcons.Video, contentDescription = null, Modifier.padding(end = AlohaSpacing.xs))
            Text(stringResource(R.string.video_your_channels))
        }
    }
}
