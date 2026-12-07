// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.MoveInCandidate
import social.aloha.core.model.Reach
import social.aloha.core.navigation.MoveAccountKey
import social.aloha.core.ui.SwitchRow
import social.aloha.core.ui.openInBrowser
import social.aloha.core.ui.readingColumn

/** Moving the account here from another server, and the way to move it away on the web. */
@Composable
public fun MoveAccountRoute(
    key: MoveAccountKey,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<MoveAccountViewModel, MoveAccountViewModel.Factory>(key = key.toString()) {
        it.create(key.readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    MoveAccountScreen(state, viewModel, { openInBrowser(context, state.webPage) }, onConnect, onBack, modifier)
}

@Composable
internal fun MoveAccountScreen(
    state: MoveAccountUiState,
    actions: MoveAccountActions,
    onWebPage: () -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbars = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        try {
            snackbars.showSnackbar(resources.getString(notice.text()))
        } finally {
            actions.onNoticeShown()
        }
    }
    NextcloudPage(
        stringResource(R.string.move_title),
        state.status,
        onBack,
        onConnect,
        actions::onRetry,
        modifier,
        snackbars,
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().readingColumn()) {
            if (state.move.moved) {
                item(key = "moved") {
                    Paragraph(stringResource(R.string.move_moved_to, state.move.movedTo))
                    WebButton(R.string.move_undo_on_web, onWebPage)
                }
            }
            movingHere(state, actions)
            copyingHere(state, actions)
            item(key = "away") {
                Heading(R.string.move_away_heading)
                Paragraph(stringResource(R.string.move_away_about))
                WebButton(R.string.move_open_web, onWebPage)
            }
        }
    }
}

private fun LazyListScope.movingHere(state: MoveAccountUiState, actions: MoveAccountActions) {
    item(key = "here") {
        Heading(R.string.move_here_heading)
        Paragraph(stringResource(R.string.move_here_about))
        SelectionContainer {
            Text(
                state.handle,
                Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Paragraph(stringResource(R.string.move_aliases_about))
        if (state.aliases == null) Paragraph(stringResource(R.string.move_aliases_unread))
    }
    items(state.aliases.orEmpty(), key = { "alias-$it" }) { alias ->
        ListItem(
            trailingContent = {
                IconButton(onClick = { actions.onRemoveAlias(alias) }, enabled = !state.busy) {
                    Icon(AlohaIcons.Close, stringResource(R.string.move_alias_remove_for, alias))
                }
            },
        ) { Text(alias) }
    }
    item(key = "alias-new") {
        HandleField(R.string.move_alias_label, R.string.move_alias_add, enabled = !state.busy, actions::onAddAlias)
    }
}

private fun LazyListScope.copyingHere(state: MoveAccountUiState, actions: MoveAccountActions) {
    item(key = "copy") {
        Heading(R.string.move_copy_heading)
        Paragraph(stringResource(R.string.move_copy_about))
        HandleField(R.string.move_copy_label, R.string.move_look_up, enabled = !state.busy, actions::onLookUp)
    }
    state.candidate?.let { candidate ->
        item(key = "candidate-${candidate.acct}") { Candidate(candidate, enabled = !state.busy, actions::onMoveIn) }
    }
}

@Composable
private fun Candidate(candidate: MoveInCandidate, enabled: Boolean, onMoveIn: (Boolean, Boolean) -> Unit) {
    var follows by rememberSaveable { mutableStateOf(candidate.following.readable) }
    var posts by rememberSaveable { mutableStateOf(candidate.posts.readable) }
    ListItem(supportingContent = { Text(candidate.acct) }) { Text(candidate.name.ifEmpty { candidate.acct }) }
    SwitchRow(
        stringResource(R.string.move_copy_follows),
        follows && candidate.following.readable,
        { follows = it },
        reach(candidate.following, R.plurals.move_follows_count),
    )
    SwitchRow(
        stringResource(R.string.move_copy_posts),
        posts && candidate.posts.readable,
        { posts = it },
        reach(candidate.posts, R.plurals.move_posts_count),
    )
    Row(Modifier.fillMaxWidth().padding(AlohaSpacing.m), horizontalArrangement = Arrangement.End) {
        Button(onClick = { onMoveIn(follows, posts) }, enabled = enabled && (follows || posts)) {
            Text(stringResource(R.string.move_in))
        }
    }
}

@Composable
private fun reach(reach: Reach, count: Int): String =
    if (reach.readable) pluralStringResource(count, reach.total, reach.total) else stringResource(R.string.move_hidden)

@Composable
private fun HandleField(label: Int, button: Int, enabled: Boolean, onSubmit: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
    ) {
        OutlinedTextField(
            text,
            { text = it },
            Modifier.weight(1f),
            label = { Text(stringResource(label)) },
            placeholder = { Text(stringResource(R.string.move_handle_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        OutlinedButton(
            onClick = {
                onSubmit(text)
                text = ""
            },
            enabled = enabled && '@' in text.trim().removePrefix("@"),
        ) { Text(stringResource(button)) }
    }
}

@Composable
private fun Heading(text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(start = AlohaSpacing.m, end = AlohaSpacing.m, top = AlohaSpacing.l)
            .semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Paragraph(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WebButton(text: Int, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.padding(horizontal = AlohaSpacing.m)) { Text(stringResource(text)) }
}

private fun MoveNotice.text(): Int = when (this) {
    MoveNotice.AliasFailed -> R.string.move_alias_failed
    MoveNotice.NotFound -> R.string.move_not_found
    MoveNotice.Queued -> R.string.move_queued
    MoveNotice.AlreadyRunning -> R.string.move_already_running
    MoveNotice.Failed -> R.string.move_failed
}
