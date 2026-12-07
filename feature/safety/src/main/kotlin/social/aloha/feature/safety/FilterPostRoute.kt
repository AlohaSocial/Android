// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.safety

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.timeline.FilterRepository
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.Filter
import social.aloha.core.model.FilterAction
import social.aloha.core.navigation.FilterPostKey
import social.aloha.core.network.endpoints.FilterDraft

/** The reader's filters to put a post into; [failed] when the server refused; [done] once it is in one. */
@Immutable
internal data class FilterPostUiState(
    val filters: List<Filter> = emptyList(),
    val busy: Boolean = false,
    val failed: Boolean = false,
    val done: Boolean = false,
)

/** Puts one post into a filter the reader picks, or into a new one named for filtered posts. */
@HiltViewModel(assistedFactory = FilterPostViewModel.Factory::class)
internal class FilterPostViewModel @AssistedInject constructor(
    @Assisted private val key: FilterPostKey,
    private val accounts: AccountRepository,
    private val filters: FilterRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(key: FilterPostKey): FilterPostViewModel
    }

    private val state = MutableStateFlow(FilterPostUiState())
    val uiState: StateFlow<FilterPostUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            val reader = accounts.byId(key.readerId) ?: return@launch
            state.update { it.copy(filters = filters.observe(reader.id).first()) }
            filters.refresh(reader)
            state.update { it.copy(filters = filters.observe(reader.id).first()) }
        }
    }

    /** Puts the post into filter [id], or into a new one called [newTitle] where [id] is null. */
    fun onPick(id: String?, newTitle: String) {
        state.update { it.copy(busy = true, failed = false) }
        viewModelScope.launch {
            val reader = accounts.byId(key.readerId) ?: return@launch
            val filterId = id ?: (filters.save(reader, null, draft(newTitle)) as? Answer.Got)?.value?.id
            val added = filterId?.let { filters.addStatus(reader, it, key.statusId) } is Answer.Got
            state.update { it.copy(busy = false, failed = !added, done = added) }
        }
    }

    private fun draft(title: String) = FilterDraft(
        title = title,
        context = FilterEditUiState.DEFAULT_CONTEXTS.toList(),
        action = FilterAction.Warn,
        expiresInSeconds = null,
        keywords = emptyList(),
    )
}

@Composable
public fun FilterPostRoute(key: FilterPostKey, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<FilterPostViewModel, FilterPostViewModel.Factory>(key = key.toString()) {
        it.create(key)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onDone() }
    FilterPostScreen(state, viewModel::onPick, onDone, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterPostScreen(
    state: FilterPostUiState,
    onPick: (id: String?, newTitle: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.filter_post_title)
    val newTitle = stringResource(R.string.filter_post_new_name)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Close, stringResource(R.string.filters_discard)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (state.failed) {
                item(key = "failed") {
                    Text(
                        stringResource(R.string.filter_post_failed),
                        Modifier.padding(AlohaSpacing.m).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            items(state.filters, key = { it.id }) { filter ->
                ListItem(
                    modifier = Modifier.clickable(enabled = !state.busy, role = Role.Button) {
                        onPick(filter.id, newTitle)
                    },
                ) { Text(filter.title) }
            }
            item(key = "new") {
                ListItem(
                    modifier = Modifier.clickable(enabled = !state.busy, role = Role.Button) { onPick(null, newTitle) },
                    leadingContent = { Icon(AlohaIcons.Add, contentDescription = null) },
                    supportingContent = { Text(newTitle) },
                ) { Text(stringResource(R.string.filter_post_new)) }
            }
        }
    }
}
