// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.moderation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.ModeratorRole
import social.aloha.core.model.ServerRule
import social.aloha.core.model.ServerRuleList
import social.aloha.core.network.endpoints.AdminRuleEndpoints.Severity
import social.aloha.core.ui.readingColumn

/** The lists [role] may keep: blocked and allowed servers, blocked addresses and email domains. */
internal fun ruleListsOf(role: ModeratorRole?): List<ServerRuleList> = listOfNotNull(
    ServerRuleList.DomainBlocks.takeIf { role?.federation == true },
    ServerRuleList.DomainAllows.takeIf { role?.federation == true },
    ServerRuleList.IpBlocks.takeIf { role?.blocks == true },
    ServerRuleList.EmailDomainBlocks.takeIf { role?.blocks == true },
)

@Composable
internal fun ServerRulesTab(readerId: String, lists: List<ServerRuleList>, snackbars: SnackbarHostState) {
    val viewModel = hiltViewModel<ServerRulesViewModel, ServerRulesViewModel.Factory>(key = "rules-$readerId") {
        it.create(readerId, lists)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refused = stringResource(R.string.moderation_refused)
    LaunchedEffect(state.refused) {
        if (state.refused) {
            snackbars.showSnackbar(refused)
            viewModel.onRefusalShown()
        }
    }
    LazyColumn(Modifier.readingColumn().fillMaxSize()) {
        lists.forEach { list ->
            ruleList(list, state, onRemove = { viewModel.remove(list, it) }) { value, severity ->
                viewModel.add(list, value, severity)
            }
        }
    }
}

private fun LazyListScope.ruleList(
    list: ServerRuleList,
    state: ServerRulesState,
    onRemove: (ServerRule) -> Unit,
    onAdd: (String, Severity) -> Unit,
) {
    item(key = "heading-$list") {
        Heading(stringResource(list.title()))
        Note(stringResource(list.about()))
    }
    rows(state.rules[list], list in state.failed, R.string.moderation_rules_none) { rule ->
        val detail = rule.detail()
        ListItem(
            supportingContent = detail?.let { { Text(it) } },
            trailingContent = {
                IconButton(onClick = { onRemove(rule) }) {
                    Icon(AlohaIcons.Close, stringResource(R.string.moderation_rules_remove_for, rule.value))
                }
            },
        ) { Text(rule.value) }
    }
    item(key = "add-$list") { AddRule(list, onAdd) }
}

@Composable
private fun AddRule(list: ServerRuleList, onAdd: (String, Severity) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var severity by rememberSaveable { mutableStateOf(Severity.Suspend) }
    Column(Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s)) {
        if (list == ServerRuleList.DomainBlocks) {
            Row(horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
                Severity.entries.forEach { choice ->
                    FilterChip(
                        selected = severity == choice,
                        onClick = { severity = choice },
                        label = { Text(stringResource(choice.label())) },
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
        ) {
            OutlinedTextField(
                text,
                { text = it },
                Modifier.weight(1f),
                label = { Text(stringResource(list.fieldLabel())) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedButton(
                onClick = {
                    onAdd(text, severity)
                    text = ""
                },
                enabled = text.isNotBlank(),
            ) { Text(stringResource(R.string.moderation_rules_add)) }
        }
    }
}

@Composable
private fun ServerRule.detail(): String? = when (detail) {
    "" -> null
    "suspend" -> stringResource(R.string.moderation_rules_suspend)
    "silence" -> stringResource(R.string.moderation_rules_silence)
    else -> detail
}

private fun Severity.label(): Int = when (this) {
    Severity.Suspend -> R.string.moderation_rules_suspend
    Severity.Silence -> R.string.moderation_rules_silence
}

private fun ServerRuleList.title(): Int = when (this) {
    ServerRuleList.DomainBlocks -> R.string.moderation_rules_domain_blocks
    ServerRuleList.DomainAllows -> R.string.moderation_rules_domain_allows
    ServerRuleList.IpBlocks -> R.string.moderation_rules_ip_blocks
    ServerRuleList.EmailDomainBlocks -> R.string.moderation_rules_email_blocks
}

private fun ServerRuleList.about(): Int = when (this) {
    ServerRuleList.DomainBlocks -> R.string.moderation_rules_domain_blocks_about
    ServerRuleList.DomainAllows -> R.string.moderation_rules_domain_allows_about
    ServerRuleList.IpBlocks -> R.string.moderation_rules_ip_blocks_about
    ServerRuleList.EmailDomainBlocks -> R.string.moderation_rules_email_blocks_about
}

private fun ServerRuleList.fieldLabel(): Int = when (this) {
    ServerRuleList.IpBlocks -> R.string.moderation_rules_ip
    else -> R.string.moderation_rules_domain
}
