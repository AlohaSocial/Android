// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import social.aloha.core.model.StarterPack
import social.aloha.core.ui.rememberTopScroll

/** The starter packs, sets of accounts followed at once, and a field for one of Bluesky's where it is there. */
@Composable
internal fun PacksTab(
    packs: List<StarterPack>,
    followed: Set<String>,
    actions: ExploreActions,
    bluesky: BlueskyParts = BlueskyParts.None,
) {
    var asking by remember { mutableStateOf<StarterPack?>(null) }
    val list = rememberLazyListState()
    rememberTopScroll(list)
    LazyColumn(Modifier.fillMaxSize(), list) {
        if (packs.isEmpty()) item(key = "none") { Empty(R.string.explore_packs_none) }
        items(packs, key = { "k:${it.slug}" }) { pack ->
            Pack(pack, followed = pack.slug in followed, { actions.onOpenPack(pack) }) { asking = pack }
        }
        if (bluesky.state.available) item(key = "bluesky-pack") { BlueskyPackField(bluesky.actions) }
    }
    asking?.let { pack ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.explore_follow_all_title, pack.name)) },
            text = {
                Column {
                    Text(pluralStringResource(R.plurals.explore_follow_all_body, pack.size, pack.size))
                    pack.url?.let { url ->
                        TextButton(onClick = { actions.onWeb(url) }) {
                            Text(stringResource(R.string.explore_pack_source))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    asking = null
                    actions.onFollowAll(pack.slug)
                }) { Text(stringResource(R.string.explore_follow_all)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun Pack(pack: StarterPack, followed: Boolean, onOpen: () -> Unit, onFollowAll: () -> Unit) {
    ListItem(
        supportingContent = { Text(packLine(pack), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            if (followed) {
                Text(stringResource(R.string.explore_pack_followed), style = MaterialTheme.typography.labelLarge)
            } else {
                OutlinedButton(onClick = onFollowAll) { Text(stringResource(R.string.explore_follow_all)) }
            }
        },
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.explore_pack_open), onClick = onOpen),
    ) { Text(pack.name) }
}

/** Who curated [pack], where it says, what it is about and how many it holds. */
@Composable
internal fun packLine(pack: StarterPack): String = listOfNotNull(
    pack.curator?.let { stringResource(R.string.explore_pack_curator, "@$it") },
    pack.description.takeIf { it.isNotBlank() },
    pluralStringResource(R.plurals.explore_pack_size, pack.size, pack.size),
).joinToString(" · ")
