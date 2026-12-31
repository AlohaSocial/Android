// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing

/** The bar for how the search stands: the field at rest, typed in, or holding what was searched for. */
@Composable
internal fun SearchBar(
    query: String,
    resting: Boolean,
    editing: Boolean,
    accountButton: (@Composable () -> Unit)?,
    actions: SearchActions,
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
    onEdit: () -> Unit,
) {
    when {
        resting -> RestBar(accountButton, actions.onBack, onEdit)
        editing || query.isBlank() -> EditBar(query, actions, onBack, onSubmit)
        else -> QueryBar(query, actions, onBack, onEdit)
    }
}

/** The field at rest above Discover's tabs, a pill that a tap turns into the field typed in. */
@Composable
private fun RestBar(accountButton: (@Composable () -> Unit)?, onBack: () -> Unit, onEdit: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(BAR)
                .padding(start = AlohaSpacing.xs, end = AlohaSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accountButton?.invoke() ?: Back(onBack)
            Surface(
                onClick = onEdit,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f).padding(start = AlohaSpacing.xs).height(PILL)
                    .semantics { role = Role.Button },
            ) {
                Row(
                    Modifier.padding(horizontal = AlohaSpacing.m),
                    horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AlohaIcons.Search, contentDescription = null)
                    Text(
                        stringResource(R.string.search_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The field across the whole bar, focused, with a line under it: what Gmail shows while one types. */
@Composable
private fun EditBar(query: String, actions: SearchActions, onBack: () -> Unit, onSubmit: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(BAR), verticalAlignment = Alignment.CenterVertically) {
                Back(onBack)
                TextField(
                    value = query,
                    onValueChange = actions.onQuery,
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                if (query.isNotEmpty()) Clear { actions.onQuery("") }
            }
            HorizontalDivider()
        }
    }
}

/** Searched: the query in a pill between Back and clearing, as Gmail shows it above the results. */
@Composable
private fun QueryBar(query: String, actions: SearchActions, onBack: () -> Unit, onEdit: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(BAR),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Back(onBack)
            Surface(
                onClick = onEdit,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f).height(PILL),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        query,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = AlohaSpacing.m),
                    )
                }
            }
            Clear {
                actions.onQuery("")
                onEdit()
            }
        }
    }
}

@Composable
private fun Back(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(AlohaIcons.Back, stringResource(R.string.search_back)) }
}

@Composable
private fun Clear(onClear: () -> Unit) {
    IconButton(onClick = onClear) { Icon(AlohaIcons.Close, stringResource(R.string.search_clear)) }
}

private val BAR = 64.dp
private val PILL = 48.dp
