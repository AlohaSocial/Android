// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.ui.EmptyAction
import social.aloha.core.ui.EmptyState
import social.aloha.core.ui.Skeleton

/**
 * The servers of the Aloha Directory. Whatever became of the list, the directory's website and the server's
 * address are offered below it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DirectoryScreen(
    state: DirectoryUiState,
    actions: DirectoryActions,
    exits: DirectoryExits,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.directory_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = exits.onBack) {
                        Icon(AlohaIcons.Back, stringResource(R.string.directory_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = CONTENT_WIDTH).padding(horizontal = AlohaSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
        ) {
            when (val content = state.content) {
                DirectoryContent.Loading ->
                    item(key = "loading") { Skeleton(label = stringResource(R.string.directory_loading), rows = 3) }

                is DirectoryContent.Failed -> item(key = "failed") { NotLoaded(content.offline, actions) }

                is DirectoryContent.Listed -> servers(content, state, actions, exits)
            }
            item(key = "elsewhere") { Elsewhere(exits) }
        }
    }
}

private fun LazyListScope.servers(
    content: DirectoryContent.Listed,
    state: DirectoryUiState,
    actions: DirectoryActions,
    exits: DirectoryExits,
) {
    if (content.servers.isEmpty()) {
        item(key = "empty") {
            EmptyState(
                stringResource(R.string.directory_empty),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                body = stringResource(R.string.directory_empty_body),
            )
        }
        return
    }
    item(key = "intro") { Intro(content.asOf, state.blueskyOnly, actions) }
    val shown = if (state.blueskyOnly) content.servers.filter { it.bluesky } else content.servers
    if (shown.isEmpty()) {
        item(key = "none") {
            Text(
                stringResource(R.string.directory_none_with_bluesky),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
    // the first that can be joined, which the order puts at the top
    val suggested = shown.firstOrNull()?.takeIf { it.joinable }?.domain
    items(shown, key = { it.domain }) { server ->
        ServerCard(
            server,
            suggested = server.domain == suggested,
            open = server.domain == state.open,
            check = state.check,
            actions = actions,
            exits = exits,
        )
    }
}

@Composable
private fun Intro(asOf: Instant?, blueskyOnly: Boolean, actions: DirectoryActions) {
    Column(verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        Text(stringResource(R.string.directory_intro), style = MaterialTheme.typography.bodyLarge)
        asOf?.let {
            Text(
                stringResource(
                    R.string.directory_as_of,
                    DateFormat.getDateInstance(DateFormat.LONG).format(Date.from(it)),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilterChip(
            selected = blueskyOnly,
            onClick = { actions.onBlueskyOnly(!blueskyOnly) },
            label = { Text(stringResource(R.string.directory_bluesky)) },
            leadingIcon = { if (blueskyOnly) Icon(AlohaIcons.Check, contentDescription = null) },
        )
    }
}

@Composable
private fun NotLoaded(offline: Boolean, actions: DirectoryActions) {
    EmptyState(
        stringResource(R.string.directory_not_loaded),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        body = if (offline) stringResource(R.string.directory_offline) else null,
        action = EmptyAction(stringResource(R.string.signin_try_again), actions::onTryAgain),
    )
}

@Composable
private fun Elsewhere(exits: DirectoryExits) {
    Column(Modifier.fillMaxWidth().padding(bottom = AlohaSpacing.l)) {
        OutlinedButton(onClick = exits.onEnterAddress, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.directory_enter_address))
        }
        TextButton(onClick = { exits.onPage(DIRECTORY_SITE) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.directory_website))
        }
    }
}

/** The Aloha Directory's website, which shows the same servers with their long descriptions and rules. */
internal const val DIRECTORY_SITE = "https://directory.aloha.social"
private val CONTENT_WIDTH = 560.dp
