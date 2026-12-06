// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import java.text.Normalizer
import java.util.Locale
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.ui.SettingsSection
import social.aloha.core.ui.readingColumn

/** The list of sections and [destinations]; on a wide screen it stays beside the one opened. */
@Composable
public fun SettingsRoute(
    onBack: () -> Unit,
    onSection: (String) -> Unit,
    modifier: Modifier = Modifier,
    destinations: List<SettingsDestination> = emptyList(),
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    SettingsScreen(viewModel.sections, onBack, onSection, modifier, destinations)
}

/** One section, opened from the list. */
@Composable
public fun SettingsSectionRoute(key: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: SettingsViewModel = hiltViewModel()
    viewModel.section(key)?.let { SectionScreen(it, onBack, modifier) }
}

/** The pane beside the list before a section is opened. */
@Composable
public fun SettingsPlaceholder() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.fillMaxSize().padding(AlohaSpacing.l), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.settings_choose),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    sections: List<SettingsSection>,
    onBack: () -> Unit,
    onSection: (String) -> Unit,
    modifier: Modifier = Modifier,
    destinations: List<SettingsDestination> = emptyList(),
) {
    val title = stringResource(R.string.settings_title)
    var query by rememberSaveable { mutableStateOf("") }
    val words = LocalResources.current
    // one list, sections and destinations alike in order
    val rows = remember(sections, destinations, words) {
        (
            sections.map { section ->
                val terms = section.searchTerms.map(words::getString)
                Row(section.key, section.order, words.getString(section.title), section.icon, terms) {
                    onSection(section.key)
                }
            } + destinations.map { Row(it.key, it.order, words.getString(it.title), it.icon, emptyList(), it.onOpen) }
            ).sortedBy { it.order }
    }
    val found = remember(rows, query) {
        rows.mapNotNull { row -> settingFound(query, row.title, row.terms)?.let { row to it } }
    }
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Back, stringResource(R.string.settings_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).readingColumn()) {
            item(key = SEARCH) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.settings_search)) },
                    leadingIcon = { Icon(AlohaIcons.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
                )
            }
            if (found.isEmpty()) {
                item(key = NOTHING) {
                    Text(
                        stringResource(R.string.settings_search_none),
                        modifier = Modifier.padding(AlohaSpacing.m).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            items(found, key = { it.first.key }) { (row, match) ->
                ListItem(
                    modifier = Modifier.clickable(role = Role.Button, onClick = row.onOpen),
                    leadingContent = { Icon(row.icon, contentDescription = null) },
                    supportingContent = match.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                ) { Text(row.title) }
            }
        }
    }
}

/** A row of the settings list, found by its title and its [terms]. */
private class Row(
    val key: String,
    val order: Int,
    val title: String,
    val icon: ImageVector,
    val terms: List<String>,
    val onOpen: () -> Unit,
)

/**
 * Whether a section titled [title] with [terms] answers [query], ignoring case and accents: "" when the
 * query is blank or the title holds it, the first term holding it otherwise, null when nothing does.
 */
internal fun settingFound(query: String, title: String, terms: List<String>): String? {
    val wanted = folded(query.trim())
    if (wanted.isEmpty() || folded(title).contains(wanted)) return ""
    return terms.firstOrNull { folded(it).contains(wanted) }
}

private fun folded(text: String) =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

private val MARKS = Regex("\\p{Mn}+")
private const val SEARCH = "search"
private const val NOTHING = "nothing"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SectionScreen(section: SettingsSection, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val title = stringResource(section.title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Back, stringResource(R.string.settings_back)) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).readingColumn().verticalScroll(rememberScrollState())) { section.Content() }
    }
}
