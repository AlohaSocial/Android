// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.ReplyAudience
import social.aloha.core.model.ReplyPolicy

private enum class ReplyChoice { Everyone, Some, Nobody }

/**
 * Who may reply to a post, starting at [current]: anyone, only some people, or nobody but its author.
 * Lists [current] names stay as they were.
 */
@Composable
public fun ReplyPolicyDialog(current: ReplyPolicy, onPick: (ReplyPolicy) -> Unit, onDismiss: () -> Unit) {
    val only = current as? ReplyPolicy.Only
    var choice by remember { mutableStateOf(choiceOf(current)) }
    var audiences by remember { mutableStateOf(only?.audiences ?: setOf(ReplyAudience.Followers)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reply_policy_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                ReplyChoice.entries.forEach { option ->
                    ListItem(
                        leadingContent = { RadioButton(selected = option == choice, onClick = null) },
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = option == choice,
                            role = Role.RadioButton,
                            onClick = { choice = option },
                        ),
                    ) { Text(stringResource(option.label)) }
                    if (option == ReplyChoice.Some && choice == ReplyChoice.Some) {
                        ReplyAudience.entries.forEach { audience ->
                            val checked = audience in audiences
                            ListItem(
                                leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                                modifier = Modifier.fillMaxWidth().padding(start = AlohaSpacing.l).toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = {
                                        audiences = if (it) audiences + audience else audiences - audience
                                    },
                                ),
                            ) { Text(stringResource(audience.label)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                val picked = when (choice) {
                    ReplyChoice.Everyone -> ReplyPolicy.Everyone
                    ReplyChoice.Some -> ReplyPolicy.Only(audiences, only?.lists.orEmpty())
                    ReplyChoice.Nobody -> ReplyPolicy.Only()
                }
                if (picked != current) onPick(picked)
            }) { Text(stringResource(R.string.reply_policy_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.reply_policy_cancel)) } },
    )
}

private fun choiceOf(policy: ReplyPolicy): ReplyChoice = when {
    policy !is ReplyPolicy.Only -> ReplyChoice.Everyone
    policy.audiences.isEmpty() && policy.lists.isEmpty() -> ReplyChoice.Nobody
    else -> ReplyChoice.Some
}

private val ReplyChoice.label: Int
    get() = when (this) {
        ReplyChoice.Everyone -> R.string.reply_policy_everyone
        ReplyChoice.Some -> R.string.reply_policy_some
        ReplyChoice.Nobody -> R.string.reply_policy_nobody
    }

private val ReplyAudience.label: Int
    get() = when (this) {
        ReplyAudience.Followers -> R.string.reply_policy_followers
        ReplyAudience.Following -> R.string.reply_policy_following
        ReplyAudience.Mentioned -> R.string.reply_policy_mentioned
    }
