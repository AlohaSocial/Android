// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.ModerationList
import social.aloha.core.navigation.ModerationListsKey
import social.aloha.core.ui.readingColumn

/** The shared Bluesky lists the reader mutes or blocks, and the way to take one on. */
@Composable
public fun ModerationListsRoute(
    key: ModerationListsKey,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<ModerationListsViewModel, ModerationListsViewModel.Factory>(key = key.toString()) {
        it.create(key.readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ModerationListsScreen(state, viewModel, onConnect, onBack, modifier)
}

@Composable
internal fun ModerationListsScreen(
    state: ModerationListsUiState,
    actions: ModerationListsActions,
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
        stringResource(R.string.moderation_lists_title),
        state.status,
        onBack,
        onConnect,
        actions::onRetry,
        modifier,
        snackbars,
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().readingColumn()) {
            item(key = "add") { Subscribe(state.working, actions::onSubscribe) }
            if (state.lists.isEmpty()) {
                item(key = "none") {
                    Text(
                        stringResource(R.string.moderation_lists_empty),
                        Modifier.padding(AlohaSpacing.m),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.lists, key = { it.uri }) { list -> ListRow(list, state.working, actions::onUnsubscribe) }
        }
    }
}

@Composable
private fun ListRow(list: ModerationList, working: Boolean, onUnsubscribe: (String) -> Unit) {
    val kind = stringResource(if (list.block) R.string.moderation_lists_block else R.string.moderation_lists_mute)
    val accounts = pluralStringResource(R.plurals.moderation_lists_accounts, list.accounts, list.accounts)
    ListItem(
        supportingContent = { Text("$kind · $accounts") },
        trailingContent = {
            IconButton(onClick = { onUnsubscribe(list.uri) }, enabled = !working) {
                Icon(AlohaIcons.Delete, stringResource(R.string.moderation_lists_leave, list.name))
            }
        },
    ) { Text(list.name) }
}

@Composable
private fun Subscribe(working: Boolean, onSubscribe: (String, Boolean) -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    var block by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(AlohaSpacing.m), verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
        Text(
            stringResource(R.string.moderation_lists_explained),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text(stringResource(R.string.moderation_lists_address)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(!block, { block = false }, { Text(stringResource(R.string.moderation_lists_mute)) })
            FilterChip(block, { block = true }, { Text(stringResource(R.string.moderation_lists_block)) })
            Button(
                onClick = {
                    onSubscribe(address, block)
                    address = ""
                },
                enabled = address.isNotBlank() && !working,
            ) { Text(stringResource(R.string.moderation_lists_add)) }
        }
    }
}
