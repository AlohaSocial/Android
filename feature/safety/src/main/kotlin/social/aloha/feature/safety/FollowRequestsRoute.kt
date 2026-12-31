// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.safety

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.navigation.FollowRequestsKey
import social.aloha.core.ui.Avatar
import social.aloha.core.ui.EmptyAction
import social.aloha.core.ui.EmptyState
import social.aloha.core.ui.ListProgress
import social.aloha.core.ui.NearEndEffect
import social.aloha.core.ui.Skeleton
import social.aloha.core.ui.readingColumn

/** Who asked to follow the reader and waits for an answer: accepted or declined here, their profile a tap away. */
@Composable
public fun FollowRequestsRoute(
    key: FollowRequestsKey,
    onProfile: (accountId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<FollowRequestsViewModel, FollowRequestsViewModel.Factory>(key = key.toString()) {
        it.create(key.readerId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    FollowRequestsScreen(
        state,
        FollowRequestsActions(viewModel::onAnswer, onProfile, viewModel::onNearEnd, viewModel::onRefresh),
        viewModel::onRefusalShown,
        onBack,
        modifier,
    )
}

/** What the screen asks for. */
internal class FollowRequestsActions(
    val onAnswer: (id: String, accept: Boolean) -> Unit = { _, _ -> },
    val onProfile: (id: String) -> Unit = {},
    val onNearEnd: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FollowRequestsScreen(
    state: FollowRequestsState,
    actions: FollowRequestsActions,
    onRefusalShown: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.follow_requests_title)
    val snackbars = remember { SnackbarHostState() }
    val refused = stringResource(R.string.blocked_refused)
    LaunchedEffect(state.refused) {
        if (state.refused) {
            snackbars.showSnackbar(refused)
            onRefusalShown()
        }
    }
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Back, stringResource(R.string.blocked_back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        val content = Modifier.padding(padding).fillMaxSize()
        val waiting = state.waiting
        when {
            waiting == null && state.failed -> EmptyState(
                stringResource(R.string.blocked_failed),
                content,
                action = EmptyAction(stringResource(R.string.follow_requests_retry), actions.onRetry),
            )

            waiting == null -> Skeleton(content)

            waiting.isEmpty() && !state.loading -> EmptyState(
                stringResource(R.string.follow_requests_none),
                content,
                body = stringResource(R.string.follow_requests_none_why),
            )

            else -> Waiting(waiting, state.loading, actions, content)
        }
    }
}

@Composable
private fun Waiting(waiting: List<Kept>, loading: Boolean, actions: FollowRequestsActions, modifier: Modifier) {
    val list = rememberLazyListState()
    NearEndEffect(list, waiting.size, actions.onNearEnd)
    LazyColumn(modifier.readingColumn(), list) {
        items(waiting, key = { it.id }) { person ->
            Column(Modifier.animateItem()) {
                Request(person, actions)
                HorizontalDivider()
            }
        }
        if (loading) item(key = "loading") { ListProgress() }
    }
}

@Composable
private fun Request(person: Kept, actions: FollowRequestsActions) {
    val name = person.name.ifBlank { person.handle }
    ListItem(
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.follow_requests_profile)) {
            actions.onProfile(person.id)
        },
        leadingContent = { Avatar(person.avatarUrl, AVATAR) },
        supportingContent = { Text(person.handle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val accept = stringResource(R.string.follow_requests_accept_from, name)
    val decline = stringResource(R.string.follow_requests_decline_from, name)
    FlowRow(
        // under the name, clear of the picture
        Modifier.padding(start = AlohaSpacing.m + AVATAR + NAME_GAP, end = AlohaSpacing.m, bottom = AlohaSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
    ) {
        Button(
            onClick = { actions.onAnswer(person.id, true) },
            modifier = Modifier.semantics { contentDescription = accept },
        ) { Text(stringResource(R.string.follow_requests_accept)) }
        OutlinedButton(
            onClick = { actions.onAnswer(person.id, false) },
            modifier = Modifier.semantics { contentDescription = decline },
        ) { Text(stringResource(R.string.follow_requests_decline)) }
    }
}

private val AVATAR = 40.dp

/** What a list item leaves between its picture and its name. */
private val NAME_GAP = 12.dp
