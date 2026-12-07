// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.explore.Explore
import social.aloha.core.data.lists.Lists
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.Account
import social.aloha.core.model.AccountList
import social.aloha.core.model.Tag

/** What the context column shows: trending hashtags, unless trends are off, people to follow, and lists. */
@Immutable
internal data class ContextUiState(
    val tags: List<Tag> = emptyList(),
    val people: List<Account> = emptyList(),
    val lists: List<AccountList> = emptyList(),
)

/** Loads the context column once for [readerId]; what a server does not answer stays out. */
@HiltViewModel(assistedFactory = ContextViewModel.Factory::class)
internal class ContextViewModel @AssistedInject constructor(
    @Assisted readerId: String,
    accounts: AccountRepository,
    explore: Explore,
    lists: Lists,
    reading: ReadingPreferences,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): ContextViewModel
    }

    private val state = MutableStateFlow(ContextUiState())
    val uiState: StateFlow<ContextUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            val trends = reading.style.first().showTrends
            val tags = async { if (trends) explore.hashtags(reader).got().orEmpty() else emptyList() }
            val people = async { explore.people(reader).got()?.suggestions.orEmpty().map { it.account } }
            val own = async { lists.all(reader).got().orEmpty() }
            state.value = ContextUiState(
                tags.await().take(SHOWN),
                people.await().take(SHOWN),
                own.await(),
            )
        }
    }
}

/** Where the context column leads: a hashtag's timeline, a profile, a list. */
public class ContextLinks(
    public val onTag: (String) -> Unit,
    public val onProfile: (String) -> Unit,
    public val onList: (id: String, title: String) -> Unit,
)

/** A column beside the feed on an extra-wide window: what is trending, who to follow, the reader's lists. */
@Composable
public fun ContextColumn(readerId: String, links: ContextLinks, modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<ContextViewModel, ContextViewModel.Factory>(key = "context:$readerId") {
        it.create(readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title = stringResource(R.string.context_title)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.width(COLUMN_WIDTH).fillMaxHeight().semantics { paneTitle = title },
    ) {
        LazyColumn {
            part(
                R.string.context_trending,
                state.tags.map {
                    ContextRow("t:${it.name}", "#${it.name}") { links.onTag(it.name) }
                },
            )
            part(
                R.string.context_people,
                state.people.map {
                    ContextRow("p:${it.id}", it.bestDisplayName) { links.onProfile(it.id) }
                },
            )
            part(
                R.string.context_lists,
                state.lists.map {
                    ContextRow("l:${it.id}", it.title) { links.onList(it.id, it.title) }
                },
            )
        }
    }
}

/** One row of the column, under [key] in its list. */
private class ContextRow(val key: String, val label: String, val onOpen: () -> Unit)

private fun LazyListScope.part(heading: Int, rows: List<ContextRow>) {
    if (rows.isEmpty()) return
    item(key = "h:$heading") {
        Text(
            stringResource(heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s)
                .semantics { heading() },
        )
    }
    items(rows, key = { it.key }) { row ->
        ListItem(modifier = Modifier.clickable(role = Role.Button, onClick = row.onOpen)) {
            Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun <T> Answer<T>.got(): T? = (this as? Answer.Got)?.value

private val COLUMN_WIDTH = 320.dp
private const val SHOWN = 5
