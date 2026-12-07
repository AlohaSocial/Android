// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.conversations.Conversations
import social.aloha.core.data.profile.PhotoTags
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.Account
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.TaggedPerson
import social.aloha.core.navigation.TagPeopleKey
import social.aloha.core.ui.Avatar

/**
 * Who the reader names in their own photo: the people tagged now, the people found by name, and whether the list
 * is being saved. The list can be saved once the people named now are [known]; [unreadable] says they could not
 * be read. [saved] closes the screen; [failed] says the server refused the list.
 */
@Immutable
internal data class TagPeopleUiState(
    val tagged: List<TaggedPerson> = emptyList(),
    val query: String = "",
    val found: List<Account> = emptyList(),
    val searching: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val failed: Boolean = false,
    val known: Boolean = false,
    val unreadable: Boolean = false,
) {
    val full: Boolean get() = tagged.size >= TagPeopleViewModel.MAXIMUM
}

/** Names people in one of the reader's photos, the whole list sent at once as the server takes it. */
@HiltViewModel(assistedFactory = TagPeopleViewModel.Factory::class)
internal class TagPeopleViewModel @AssistedInject constructor(
    @Assisted private val key: TagPeopleKey,
    private val accounts: AccountRepository,
    private val tags: PhotoTags,
    private val conversations: Conversations,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(key: TagPeopleKey): TagPeopleViewModel
    }

    private val state = MutableStateFlow(TagPeopleUiState())
    val uiState: StateFlow<TagPeopleUiState> = state.asStateFlow()

    private var reader: SignedInAccount? = null
    private var search: Job? = null

    init {
        viewModelScope.launch {
            val account = accounts.byId(key.readerId) ?: return@launch
            reader = account
            when (val tagged = tags.taggedPeople(account, key.statusId)) {
                is Answer.Got -> state.update { it.copy(tagged = tagged.value, known = true) }
                is Answer.Missed -> state.update { it.copy(unreadable = true) }
            }
            if (state.value.query.isNotBlank()) onQuery(state.value.query)
        }
    }

    fun onQuery(query: String) {
        state.update { it.copy(query = query) }
        search?.cancel()
        val account = reader ?: return
        if (query.isBlank()) return state.update { it.copy(found = emptyList(), searching = false) }
        search = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            state.update { it.copy(searching = true) }
            val found = (conversations.people(account, query) as? Answer.Got)?.value.orEmpty()
            state.update { it.copy(found = found, searching = false) }
        }
    }

    fun onAdd(person: Account) = state.update { current ->
        if (current.full || current.tagged.any { it.acct == person.acct }) return@update current
        val added = TaggedPerson(person.id, person.acct, person.bestDisplayName)
        current.copy(tagged = current.tagged + added, query = "", found = emptyList())
    }

    fun onRemove(person: TaggedPerson) = state.update { current ->
        current.copy(tagged = current.tagged.filterNot { it.acct == person.acct })
    }

    fun onSave() {
        val account = reader ?: return
        if (state.value.saving || !state.value.known) return
        state.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            val answer = tags.tagPeople(account, key.statusId, state.value.tagged.map { it.acct })
            state.update {
                if (answer is Answer.Got) {
                    it.copy(saving = false, saved = true)
                } else {
                    it.copy(saving = false, failed = true)
                }
            }
        }
    }

    fun onFailureShown() = state.update { it.copy(failed = false) }

    companion object {
        /** The most people Aloha Social names in one photo. */
        const val MAXIMUM = 20

        private const val DEBOUNCE_MS = 300L
    }
}

@Composable
public fun TagPeopleRoute(key: TagPeopleKey, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<TagPeopleViewModel, TagPeopleViewModel.Factory>(key = key.toString()) {
        it.create(key)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    val failed = stringResource(R.string.tag_people_failed)
    LaunchedEffect(state.failed) {
        if (state.failed) {
            snackbars.showSnackbar(failed)
            viewModel.onFailureShown()
        }
    }
    LaunchedEffect(state.saved) { if (state.saved) onBack() }
    val actions = remember(viewModel) {
        TagPeopleActions(viewModel::onQuery, viewModel::onAdd, viewModel::onRemove, viewModel::onSave, onBack)
    }
    TagPeopleScreen(state, actions, snackbars, modifier)
}

/** What the tagging screen can ask for. */
internal class TagPeopleActions(
    val onQuery: (String) -> Unit,
    val onAdd: (Account) -> Unit,
    val onRemove: (TaggedPerson) -> Unit,
    val onSave: () -> Unit,
    val onBack: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagPeopleScreen(
    state: TagPeopleUiState,
    actions: TagPeopleActions,
    snackbars: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.tag_people_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(AlohaIcons.Back, stringResource(R.string.profile_back))
                    }
                },
                actions = {
                    TextButton(onClick = actions.onSave, enabled = !state.saving && state.known) {
                        Text(stringResource(R.string.tag_people_save))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (state.saving) item(key = "saving") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            item(key = "query") { TagQuery(state, actions.onQuery) }
            items(state.found, key = { "found:${it.id}" }) { person ->
                ListItem(
                    modifier = Modifier.clickable(enabled = !state.full) { actions.onAdd(person) },
                    leadingContent = { Avatar(person.smallAvatar, AVATAR) },
                    supportingContent = {
                        Text(person.qualifiedHandle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                ) { Text(person.bestDisplayName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (state.found.isNotEmpty()) item(key = "divider") { HorizontalDivider() }
            item(key = "count") {
                when {
                    state.unreadable -> TaggedLine(stringResource(R.string.tag_people_unreadable))
                    state.known -> TaggedCount(state.tagged.size)
                    else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            items(state.tagged, key = { "tagged:${it.acct}" }) { person ->
                val remove = stringResource(R.string.tag_people_remove, person.acct)
                ListItem(
                    supportingContent = { Text("@${person.acct}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = {
                        IconButton(onClick = { actions.onRemove(person) }) { Icon(AlohaIcons.Close, remove) }
                    },
                ) {
                    Text(person.displayName ?: person.acct, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TagQuery(state: TagPeopleUiState, onQuery: (String) -> Unit) {
    OutlinedTextField(
        value = state.query,
        onValueChange = onQuery,
        label = { Text(stringResource(R.string.tag_people_search)) },
        supportingText = if (state.full) ({ Text(stringResource(R.string.tag_people_full)) }) else null,
        enabled = !state.full,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(AlohaSpacing.m),
    )
    if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun TaggedCount(count: Int) {
    val text = if (count == 0) {
        stringResource(R.string.tag_people_none)
    } else {
        pluralStringResource(R.plurals.tag_people_count, count, count)
    }
    TaggedLine(text)
}

@Composable
private fun TaggedLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
    )
}

private val AVATAR = 40.dp
