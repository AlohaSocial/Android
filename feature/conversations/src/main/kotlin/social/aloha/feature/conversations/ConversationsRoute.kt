// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.conversations

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.html.StatusHtmlParser
import social.aloha.core.model.Conversation
import social.aloha.core.ui.Avatar
import social.aloha.core.ui.EmptyState
import social.aloha.core.ui.PostTime
import social.aloha.core.ui.Skeleton
import social.aloha.core.ui.TopBarTitle
import social.aloha.core.ui.openInBrowser
import social.aloha.core.ui.rememberTopScroll

/**
 * [readerId]'s direct conversations: who with, the last message, and whether it is unread. One opens the
 * thread of its last message; a new one starts with someone chosen in [onNew]. [navigationIcon] is the account
 * button where this is a destination of the navigation, and the way back where it lies over a feed.
 */
@Composable
public fun ConversationsRoute(
    readerId: String,
    onThread: (statusId: String) -> Unit,
    onNew: () -> Unit,
    navigationIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<ConversationsViewModel, ConversationsViewModel.Factory>(key = readerId) {
        it.create(readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val calls = hiltViewModel<TalkCallViewModel, TalkCallViewModel.Factory>(key = "talk:$readerId") {
        it.create(readerId)
    }
    val call by calls.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(call.joinUrl) {
        call.joinUrl?.let {
            openCall(context, it)
            calls.onOpened()
        }
    }
    val message = stringResource(R.string.conversations_call_message)
    LifecycleResumeEffect(viewModel) {
        viewModel.onRefresh()
        onPauseOrDispose {}
    }
    val actions = remember(viewModel, calls, message) {
        ConversationsActions(
            onCall = { calls.onCall(it, message) },
            onCallFailureShown = calls::onFailureShown,
            onOpen = { conversation ->
                viewModel.onOpened(conversation.id)
                conversation.lastStatus?.let { onThread(it.id) }
            },
            onDelete = viewModel::onDelete,
            onReadAll = viewModel::onReadAll,
            onMore = viewModel::onMore,
            onNew = onNew,
        )
    }
    ConversationsScreen(state, actions, viewModel::onChangeFailureShown, navigationIcon, modifier, call = call)
}

/** The call's web link, which Talk's app takes where installed; not the in-app browser, as a call needs the camera. */
private fun openCall(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        openInBrowser(context, url)
    }
}

/** What the conversations screen asks for. */
internal class ConversationsActions(
    val onCall: (Conversation) -> Unit = {},
    val onCallFailureShown: () -> Unit = {},
    val onOpen: (Conversation) -> Unit,
    val onDelete: (String) -> Unit,
    val onReadAll: () -> Unit,
    val onMore: () -> Unit,
    val onNew: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationsScreen(
    state: ConversationsUiState,
    actions: ConversationsActions,
    onChangeFailureShown: () -> Unit,
    navigationIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    now: Instant = remember { Instant.now() },
    call: TalkCallUiState = TalkCallUiState(),
) {
    val title = stringResource(R.string.conversations_title)
    val list = rememberLazyListState()
    val scrollToTop = rememberTopScroll(list)
    val snackbars = remember { SnackbarHostState() }
    val refused = stringResource(R.string.conversations_change_failed)
    LaunchedEffect(state.changeFailed) {
        if (state.changeFailed) {
            snackbars.showSnackbar(refused)
            onChangeFailureShown()
        }
    }
    CallFailure(call.failed, snackbars, actions.onCallFailureShown)
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var calling by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { TopBarTitle(title, scrollToTop) },
                navigationIcon = navigationIcon,
                actions = {
                    if (state.conversations.any { it.unread }) {
                        IconButton(onClick = actions.onReadAll) {
                            Icon(AlohaIcons.Check, stringResource(R.string.conversations_read_all))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = actions.onNew,
                icon = { Icon(AlohaIcons.Compose, contentDescription = stringResource(R.string.conversations_new)) },
                text = { Text(stringResource(R.string.conversations_new)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.conversations.isEmpty() && state.loading -> Skeleton()

                state.conversations.isEmpty() -> EmptyState(
                    stringResource(if (state.failed) R.string.conversations_failed else R.string.conversations_none),
                )

                else -> LazyColumn(Modifier.fillMaxSize(), list) {
                    items(state.conversations, key = { it.id }) { conversation ->
                        val onCall = { calling = conversation.id }.takeIf { call.available && !call.calling }
                        ConversationRow(conversation, now, actions.onOpen, onCall) { deleting = conversation.id }
                    }
                    if (!state.done) {
                        item(key = "more") {
                            TextButton(
                                onClick = actions.onMore,
                                enabled = !state.loading,
                                modifier = Modifier.fillMaxWidth().padding(AlohaSpacing.s),
                            ) { Text(stringResource(R.string.conversations_more)) }
                        }
                    }
                }
            }
        }
    }
    CallDialog(state.conversations.firstOrNull { it.id == calling }, actions.onCall) { calling = null }
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.conversations_delete_title)) },
            text = { Text(stringResource(R.string.conversations_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    actions.onDelete(id)
                }) { Text(stringResource(R.string.conversations_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

/** Says once in [snackbars] that a call could not start. */
@Composable
private fun CallFailure(failed: Boolean, snackbars: SnackbarHostState, onShown: () -> Unit) {
    val text = stringResource(R.string.conversations_call_failed)
    LaunchedEffect(failed) {
        if (failed) {
            snackbars.showSnackbar(text)
            onShown()
        }
    }
}

/** Says the call's link is public before a call in [conversation] starts; nothing while there is none. */
@Composable
private fun CallDialog(conversation: Conversation?, onCall: (Conversation) -> Unit, onDismiss: () -> Unit) {
    if (conversation == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.conversations_call_title)) },
        text = { Text(stringResource(R.string.conversations_call_body)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onCall(conversation)
            }) { Text(stringResource(R.string.conversations_call_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Who with, the last message (its content warning while it has one), when, and whether it is unread. */
@Composable
private fun ConversationRow(
    conversation: Conversation,
    now: Instant,
    onOpen: (Conversation) -> Unit,
    onCall: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    val last = conversation.lastStatus
    val names = conversation.accounts.joinToString(", ") { it.bestDisplayName }
        .ifEmpty { stringResource(R.string.conversations_only_you) }
    val excerpt = remember(last) {
        last?.let { if (it.hasContentWarning) it.spoilerText else StatusHtmlParser.plainText(it.content) }.orEmpty()
    }
    val unread = stringResource(R.string.conversations_unread)
    val weight = if (conversation.unread) FontWeight.Bold else null
    ListItem(
        modifier = Modifier.clickable { onOpen(conversation) }
            .semantics { if (conversation.unread) stateDescription = unread },
        leadingContent = { Avatar(conversation.accounts.firstOrNull()?.smallAvatar, AVATAR) },
        overlineContent = last?.let {
            { PostTime(it.createdAt, now, LocalTextStyle.current, LocalContentColor.current) }
        },
        supportingContent = { Text(excerpt, fontWeight = weight, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Row {
                onCall?.let {
                    IconButton(onClick = it) {
                        Icon(AlohaIcons.Video, stringResource(R.string.conversations_call, names))
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(AlohaIcons.Delete, stringResource(R.string.conversations_delete, names))
                }
            }
        },
    ) { Text(names, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

private val AVATAR = 48.dp
