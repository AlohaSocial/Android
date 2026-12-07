// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.BlueskyAvailability
import social.aloha.core.model.BlueskyIdentity
import social.aloha.core.navigation.BlueskyAccountKey
import social.aloha.core.ui.SwitchRow
import social.aloha.core.ui.openInBrowser
import social.aloha.core.ui.readingColumn

/** The reader's presence on Bluesky, and the way to their Bluesky feeds. */
@Composable
public fun BlueskyAccountRoute(
    key: BlueskyAccountKey,
    onFeeds: () -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<BlueskyAccountViewModel, BlueskyAccountViewModel.Factory>(key = key.toString()) {
        it.create(key.readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.toWeb) {
        if (state.toWeb) {
            openInBrowser(context, state.webPage)
            viewModel.onWebOpened()
        }
    }
    BlueskyAccountScreen(state, viewModel, onFeeds, { openInBrowser(context, it) }, onConnect, onBack, modifier)
}

@Composable
internal fun BlueskyAccountScreen(
    state: BlueskyAccountUiState,
    actions: BlueskyAccountActions,
    onFeeds: () -> Unit,
    onWeb: (String) -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbars = remember { SnackbarHostState() }
    val notice = state.notice?.let { stringResource(it.text) }
    LaunchedEffect(notice) {
        if (notice != null) {
            try {
                snackbars.showSnackbar(notice)
            } finally {
                actions.onNoticeShown()
            }
        }
    }
    NextcloudPage(
        stringResource(R.string.bluesky_title),
        state.status,
        onBack,
        onConnect,
        actions::onRetry,
        modifier,
        snackbars,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).readingColumn()) {
            when (val availability = state.availability) {
                BlueskyAvailability.Available -> state.identity?.let { Identity(it, state, actions, onFeeds) }
                    ?: Explained(stringResource(R.string.bluesky_unpublished))

                is BlueskyAvailability.NotSetUp -> {
                    Explained(stringResource(R.string.bluesky_not_set_up))
                    availability.setupUrl?.let { url ->
                        TextButton(onClick = { onWeb(url) }, Modifier.padding(horizontal = AlohaSpacing.s)) {
                            Text(stringResource(R.string.bluesky_finish_setup))
                        }
                    }
                }

                else -> Explained(stringResource(R.string.bluesky_off))
            }
            ListItem(
                modifier = Modifier.clickable { onWeb(state.webPage) },
                leadingContent = { Icon(AlohaIcons.OpenInBrowser, contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.bluesky_web_summary)) },
            ) { Text(stringResource(R.string.bluesky_web)) }
        }
    }
}

@Composable
private fun Identity(
    identity: BlueskyIdentity,
    state: BlueskyAccountUiState,
    actions: BlueskyAccountActions,
    onFeeds: () -> Unit,
) {
    val context = LocalContext.current
    var leaving by rememberSaveable { mutableStateOf(false) }
    ListItem(
        modifier = identity.url?.let { url -> Modifier.clickable { openInBrowser(context, url) } } ?: Modifier,
        supportingContent = {
            Text(
                stringResource(
                    if (identity.customHandleBroken) R.string.bluesky_handle_broken else R.string.bluesky_open_profile,
                ),
                color = if (identity.customHandleBroken) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        },
    ) { Text("@" + identity.handle) }
    SwitchRow(
        stringResource(R.string.bluesky_active),
        identity.active,
        { on -> if (on) actions.onActive(true) else leaving = true },
        stringResource(R.string.bluesky_active_summary),
    )
    if (identity.active) {
        SwitchRow(
            stringResource(R.string.bluesky_publish_blocks),
            state.publishBlocks,
            actions::onPublishBlocks,
            stringResource(R.string.bluesky_publish_blocks_summary),
        )
    }
    ListItem(
        modifier = Modifier.clickable(onClick = onFeeds),
        supportingContent = { Text(stringResource(R.string.bluesky_feeds_summary)) },
    ) { Text(stringResource(R.string.bluesky_feeds)) }
    OwnDomain(identity, state.working, actions)
    FollowFrom(state.working, actions::onFollowFrom)
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.bluesky_leave_title)) },
            text = { Text(stringResource(R.string.bluesky_leave_body)) },
            confirmButton = {
                TextButton(onClick = {
                    leaving = false
                    actions.onActive(false)
                }) { Text(stringResource(R.string.bluesky_leave_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.apps_cancel)) }
            },
        )
    }
}

@Composable
private fun OwnDomain(identity: BlueskyIdentity, working: Boolean, actions: BlueskyAccountActions) {
    Heading(stringResource(R.string.bluesky_own_domain))
    if (identity.customHandle.isNotEmpty()) {
        ListItem(
            supportingContent = { Text(stringResource(R.string.bluesky_assigned, "@" + identity.assignedHandle)) },
            trailingContent = {
                TextButton(onClick = actions::onClearHandle, enabled = !working) {
                    Text(stringResource(R.string.bluesky_use_assigned))
                }
            },
        ) { Text("@" + identity.customHandle) }
    } else {
        Field(R.string.bluesky_own_domain_field, R.string.bluesky_own_domain_use, working, actions::onHandle)
    }
}

@Composable
private fun FollowFrom(working: Boolean, onFollow: (String) -> Unit) {
    Heading(stringResource(R.string.bluesky_follow_from))
    Explained(stringResource(R.string.bluesky_follow_from_summary))
    Field(R.string.bluesky_follow_from_field, R.string.bluesky_follow_from_go, working, onFollow)
}

@Composable
private fun Field(label: Int, action: Int, working: Boolean, onGo: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val go = {
        onGo(text)
        text = ""
    }
    Row(
        Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { go() }),
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = go,
            enabled = text.isNotBlank() && !working,
            modifier = Modifier.padding(start = AlohaSpacing.s),
        ) {
            Text(stringResource(action))
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        Modifier.padding(start = AlohaSpacing.m, end = AlohaSpacing.m, top = AlohaSpacing.l).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Explained(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private val BlueskyNotice.text: Int
    get() = when (this) {
        BlueskyNotice.Failed -> R.string.bluesky_failed
        BlueskyNotice.FollowStarted -> R.string.bluesky_follow_started
        BlueskyNotice.ImportRunning -> R.string.bluesky_import_running
    }
