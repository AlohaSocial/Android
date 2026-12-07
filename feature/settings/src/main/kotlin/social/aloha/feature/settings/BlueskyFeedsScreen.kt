// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.BlueskyFeed
import social.aloha.core.navigation.BlueskyFeedsKey
import social.aloha.core.ui.readingColumn

/** The Bluesky feeds the reader keeps, each opening as a timeline, and the way to keep more. */
@Composable
public fun BlueskyFeedsRoute(
    key: BlueskyFeedsKey,
    onOpen: (uri: String, title: String) -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<BlueskyFeedsViewModel, BlueskyFeedsViewModel.Factory>(key = key.toString()) {
        it.create(key.readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BlueskyFeedsScreen(state, viewModel, onOpen, onConnect, onBack, modifier)
}

@Composable
internal fun BlueskyFeedsScreen(
    state: BlueskyFeedsUiState,
    actions: BlueskyFeedsActions,
    onOpen: (uri: String, title: String) -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbars = remember { SnackbarHostState() }
    val failed = stringResource(R.string.bluesky_failed)
    LaunchedEffect(state.refused) {
        val refused = state.refused ?: return@LaunchedEffect
        try {
            snackbars.showSnackbar(refused.ifEmpty { failed })
        } finally {
            actions.onRefusalShown()
        }
    }
    NextcloudPage(
        stringResource(R.string.bluesky_feeds),
        state.status,
        onBack,
        onConnect,
        actions::onRetry,
        modifier,
        snackbars,
    ) { padding ->
        val kept = state.kept.map { it.uri }.toSet()
        LazyColumn(Modifier.padding(padding).fillMaxSize().readingColumn()) {
            item(key = "add") { AddFeed(state.working, actions::onAdd) }
            if (state.kept.isEmpty()) {
                item(key = "none") {
                    Text(
                        stringResource(R.string.bluesky_feeds_empty),
                        Modifier.padding(AlohaSpacing.m),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.kept, key = { "kept:" + it.uri }) { feed ->
                val label = stringResource(R.string.bluesky_feed_remove, feed.title)
                FeedRow(feed, onOpen) {
                    IconButton(onClick = { actions.onRemove(feed.uri) }) { Icon(AlohaIcons.Delete, label) }
                }
            }
            val suggested = state.suggested.filterNot { it.uri in kept }
            if (suggested.isNotEmpty()) {
                item(key = "suggested") {
                    Text(
                        stringResource(R.string.bluesky_feeds_suggested),
                        Modifier.padding(start = AlohaSpacing.m, top = AlohaSpacing.l).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            items(suggested, key = { "suggested:" + it.uri }) { feed ->
                val label = stringResource(R.string.bluesky_feed_add, feed.title)
                FeedRow(feed, onOpen) {
                    IconButton(onClick = { actions.onAdd(feed.uri) }, enabled = !state.working) {
                        Icon(AlohaIcons.Add, label)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedRow(feed: BlueskyFeed, onOpen: (String, String) -> Unit, action: @Composable () -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onOpen(feed.uri, feed.title) },
        supportingContent = {
            val by = feed.creator.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.bluesky_feed_by, it) }
            listOfNotNull(by, feed.description.takeIf { it.isNotBlank() }).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), maxLines = 2)
            }
        },
        trailingContent = action,
    ) { Text(feed.title) }
}

@Composable
private fun AddFeed(working: Boolean, onAdd: (String) -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    val add = {
        onAdd(address)
        address = ""
    }
    Row(Modifier.padding(AlohaSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text(stringResource(R.string.bluesky_feed_address)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = add,
            enabled = address.isNotBlank() && !working,
            modifier = Modifier.padding(start = AlohaSpacing.s),
        ) {
            Text(stringResource(R.string.bluesky_feed_add_button))
        }
    }
}
