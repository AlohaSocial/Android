// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.model.StatusPlace

/** Tags the opening post with a place, where the server keeps places; an edit keeps the one it has. */
@Composable
internal fun PlaceToggle(state: ComposerUiState, actions: PlaceActions) {
    if (!state.places || state.editing) return
    OutlinedIconToggleButton(
        checked = state.place != null,
        onCheckedChange = { if (it) actions.onPickPlace() else actions.onPlace(null) },
        enabled = !state.posting,
    ) {
        Icon(AlohaIcons.Place, stringResource(R.string.composer_place_toggle))
    }
}

/** The place the opening post is tagged with, which can be taken off. */
@Composable
internal fun PlaceLine(place: StatusPlace, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(place.label) },
        leadingIcon = { Icon(AlohaIcons.Place, contentDescription = null) },
        trailingIcon = { Icon(AlohaIcons.Close, stringResource(R.string.composer_place_remove)) },
    )
}

/**
 * Finds a place the server knows through [search], or names a new one as typed; [onPick] takes the one
 * chosen. A new place has no id until the server makes it.
 */
@Composable
internal fun PlacePickerDialog(
    search: suspend (String) -> List<StatusPlace>,
    onPick: (StatusPlace) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf(emptyList<StatusPlace>()) }
    LaunchedEffect(query) {
        val typed = query.trim()
        if (typed.length < MINIMUM_QUERY) {
            found = emptyList()
            return@LaunchedEffect
        }
        delay(TYPING_PAUSE_MILLIS)
        found = search(typed)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.composer_place_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.composer_place_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = RESULTS_HEIGHT.dp)) {
                    items(found, key = { it.id }) { place ->
                        ListItem(
                            leadingContent = { Icon(AlohaIcons.Place, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth().clickable { onPick(place) },
                        ) { Text(place.label) }
                    }
                    val typed = query.trim()
                    if (typed.length >= MINIMUM_QUERY && found.none { it.name.equals(typed, ignoreCase = true) }) {
                        item(key = "new") {
                            ListItem(
                                leadingContent = { Icon(AlohaIcons.Add, contentDescription = null) },
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onPick(StatusPlace(id = "", name = typed))
                                },
                            ) { Text(stringResource(R.string.composer_place_new, typed)) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.composer_place_cancel)) } },
    )
}

private const val MINIMUM_QUERY = 2
private const val TYPING_PAUSE_MILLIS = 300L
private const val RESULTS_HEIGHT = 280
