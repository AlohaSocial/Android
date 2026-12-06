// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigation3.runtime.NavKey
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.navigation.SearchKey
import social.aloha.core.navigation.SettingsKey

/** One thing the palette does: go somewhere, write, search or switch accounts. */
@Immutable
internal class PaletteCommand(val label: String, val icon: ImageVector, val run: () -> Unit)

/** The commands whose label holds [query], ignoring case, in their order; all of them for a blank one. */
internal fun paletteMatches(commands: List<PaletteCommand>, query: String): List<PaletteCommand> {
    val wanted = query.trim()
    return if (wanted.isEmpty()) commands else commands.filter { it.label.contains(wanted, ignoreCase = true) }
}

/**
 * The palette over the app: a field that narrows [commands] as it is typed in, Enter running the first
 * left, a tap any of them; each closes it, as Back does.
 */
@Composable
internal fun CommandPalette(commands: List<PaletteCommand>, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(commands, query) { paletteMatches(commands, query) }
    val focus = remember { FocusRequester() }
    val title = stringResource(R.string.palette_title)
    val run = { command: PaletteCommand ->
        onDismiss()
        command.run()
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier.widthIn(max = PALETTE_WIDTH).semantics { paneTitle = title },
        ) {
            Column(Modifier.padding(vertical = AlohaSpacing.m)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(title) },
                    leadingIcon = { Icon(AlohaIcons.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { shown.firstOrNull()?.let(run) }),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m).focusRequester(focus),
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
                LazyColumn(Modifier.heightIn(max = PALETTE_HEIGHT)) {
                    items(shown) { command ->
                        ListItem(
                            modifier = Modifier.clickable(role = Role.Button) { run(command) },
                            leadingContent = { Icon(command.icon, contentDescription = null) },
                        ) { Text(command.label) }
                    }
                }
            }
        }
    }
}

/** The palette while [open], offering the [places] to go to and then the [more] there is to do. */
@Composable
internal fun ShellPalette(
    open: Boolean,
    onClose: () -> Unit,
    more: @Composable () -> List<PaletteCommand>,
    places: @Composable () -> List<PaletteCommand>,
) {
    if (open) CommandPalette(places() + more(), onClose)
}

/**
 * What the palette offers besides the destinations: a new post and search as [readerId], the settings,
 * and switching to each of the other [accounts].
 */
@Composable
internal fun shellCommands(
    readerId: String,
    accounts: List<SwitcherAccount>,
    onSwitch: (String) -> Unit,
    push: (NavKey) -> Unit,
): List<PaletteCommand> = listOf(
    PaletteCommand(stringResource(R.string.palette_new_post), AlohaIcons.Compose) { push(composerFor(readerId)) },
    PaletteCommand(stringResource(R.string.palette_search), AlohaIcons.Search) { push(SearchKey(readerId)) },
    PaletteCommand(stringResource(R.string.palette_settings), AlohaIcons.Settings) { push(SettingsKey) },
) + accounts.filter { !it.active }.map { account ->
    PaletteCommand(stringResource(R.string.palette_switch, account.handle), AlohaIcons.Profile) { onSwitch(account.id) }
}

private val PALETTE_WIDTH = 560.dp
private val PALETTE_HEIGHT = 420.dp
