// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.model.QuoteApprovalPolicy
import social.aloha.core.ui.R as UiR
import social.aloha.core.ui.ReplyPolicyDialog

/** Shows the quote dialog [quotes] asks for, and says in [snackbars] when a change failed. */
@Composable
internal fun QuoteControlsHost(quotes: QuoteControlsViewModel, snackbars: SnackbarHostState) {
    val state by quotes.uiState.collectAsStateWithLifecycle()
    val failed = stringResource(UiR.string.status_action_failed)
    LaunchedEffect(state.failed) {
        if (state.failed) {
            snackbars.showSnackbar(failed)
            quotes.onFailureShown()
        }
    }
    when (val ask = state.asking) {
        is QuoteAsk.Policy -> QuotePolicyDialog(
            current = ask.current,
            onPick = { quotes.onPolicy(ask.statusId, it) },
            onDismiss = quotes::onDismiss,
        )

        is QuoteAsk.Detach -> DetachQuoteDialog(
            onDetach = { quotes.onDetach(ask.statusId) },
            onDismiss = quotes::onDismiss,
        )

        is QuoteAsk.Reply -> ReplyPolicyDialog(
            current = ask.current,
            onPick = { quotes.onReplyPolicy(ask.statusId, it) },
            onDismiss = quotes::onDismiss,
        )

        null -> Unit
    }
}

/**
 * Who may quote the reader's own post from now on, starting at [current]; quotes already made stay, and each
 * can be detached on its own.
 */
@Composable
internal fun QuotePolicyDialog(
    current: QuoteApprovalPolicy?,
    onPick: (QuoteApprovalPolicy) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by rememberSaveable { mutableStateOf(current ?: QuoteApprovalPolicy.Public) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quote_policy_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                Text(stringResource(R.string.quote_policy_note), style = MaterialTheme.typography.bodyMedium)
                QuoteApprovalPolicy.entries.forEach { policy ->
                    ListItem(
                        leadingContent = { RadioButton(selected = policy == chosen, onClick = null) },
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = policy == chosen,
                            role = Role.RadioButton,
                            onClick = { chosen = policy },
                        ),
                    ) { Text(stringResource(policy.label)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                if (chosen != current) onPick(chosen)
            }) { Text(stringResource(R.string.quote_policy_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.quote_cancel)) } },
    )
}

/** Asks before detaching a post that quotes the reader's own; it stays, shown as withdrawn on its server. */
@Composable
internal fun DetachQuoteDialog(onDetach: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quote_detach_title)) },
        text = { Text(stringResource(R.string.quote_detach_note)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDetach()
            }) { Text(stringResource(R.string.quote_detach)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.quote_cancel)) } },
    )
}

private val QuoteApprovalPolicy.label: Int
    get() = when (this) {
        QuoteApprovalPolicy.Public -> R.string.quote_policy_anyone
        QuoteApprovalPolicy.Followers -> R.string.quote_policy_followers
        QuoteApprovalPolicy.Nobody -> R.string.quote_policy_nobody
    }
