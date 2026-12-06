// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.explore.Explore
import social.aloha.core.data.profile.ProfileRepository
import social.aloha.core.data.profile.RelationshipChange
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.html.RichTextCache
import social.aloha.core.model.FollowGraph
import social.aloha.core.navigation.FollowGraphKey
import social.aloha.core.ui.ListProgress
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.StatusActions
import social.aloha.core.ui.StatusNavigation
import social.aloha.core.ui.StatusRowMapper
import social.aloha.core.ui.rememberThreadRoutedActions

/** Who the people the reader follows follow, as far as it has been asked. */
@Immutable
internal sealed interface FollowGraphUi {
    data object Checking : FollowGraphUi

    /** The reader follows too few accounts for the walk to find anything; [needs] more would do. */
    data class TooFew(val needs: Int) : FollowGraphUi

    /** Worth asking, which the reader starts, as the server limits how often it may be asked. */
    data object Ready : FollowGraphUi

    data object Walking : FollowGraphUi

    data class Shown(val graph: FollowGraph, val following: Set<String> = emptySet()) : FollowGraphUi

    data object Failed : FollowGraphUi
}

/** Asks whether the walk is worth it on opening, walks when asked, and follows from the list. */
@HiltViewModel(assistedFactory = FollowGraphViewModel.Factory::class)
internal class FollowGraphViewModel @AssistedInject constructor(
    @Assisted private val key: FollowGraphKey,
    private val accounts: AccountRepository,
    private val explore: Explore,
    private val profiles: ProfileRepository,
    private val cache: RichTextCache,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(key: FollowGraphKey): FollowGraphViewModel
    }

    private val state = MutableStateFlow<FollowGraphUi>(FollowGraphUi.Checking)
    val uiState: StateFlow<FollowGraphUi> = state.asStateFlow()

    init {
        viewModelScope.launch {
            val reader = accounts.byId(key.readerId) ?: return@launch
            state.value = when (val answer = explore.followGraphStatus(reader)) {
                is Answer.Got -> if (answer.value.isWorthwhile) {
                    FollowGraphUi.Ready
                } else {
                    FollowGraphUi.TooFew(answer.value.needs)
                }

                is Answer.Missed -> FollowGraphUi.Ready
            }
        }
    }

    fun mapper(colors: RichTextColors): StatusRowMapper = StatusRowMapper(cache, colors)

    fun onWalk() {
        state.value = FollowGraphUi.Walking
        viewModelScope.launch {
            val reader = accounts.byId(key.readerId) ?: return@launch
            state.value = when (val answer = explore.followGraph(reader)) {
                is Answer.Got -> FollowGraphUi.Shown(answer.value)
                is Answer.Missed -> FollowGraphUi.Failed
            }
        }
    }

    fun onFollow(accountId: String) {
        viewModelScope.launch {
            val reader = accounts.byId(key.readerId) ?: return@launch
            if (profiles.change(reader, accountId, RelationshipChange.Follow()) is Answer.Got) {
                state.update { (it as? FollowGraphUi.Shown)?.run { copy(following = following + accountId) } ?: it }
            }
        }
    }
}

/** Who the people [key]'s reader follows follow, ranked by how many of them do. */
@Composable
public fun FollowGraphRoute(
    key: FollowGraphKey,
    navigation: StatusNavigation,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<FollowGraphViewModel, FollowGraphViewModel.Factory>(key = key.toString()) {
        it.create(key)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RichTextColors.fromTheme()
    val mapper = remember(colors) { viewModel.mapper(colors) }
    val rowActions = rememberThreadRoutedActions(navigation)
    FollowGraphScreen(state, onBack, viewModel::onWalk, modifier) {
        Suggestions(it, mapper, rowActions, viewModel::onFollow)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FollowGraphScreen(
    state: FollowGraphUi,
    onBack: () -> Unit,
    onWalk: () -> Unit,
    modifier: Modifier = Modifier,
    shown: @Composable (FollowGraphUi.Shown) -> Unit,
) {
    val title = stringResource(R.string.follow_graph_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Back, stringResource(R.string.follow_graph_back)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when (state) {
                FollowGraphUi.Checking, FollowGraphUi.Walking -> ListProgress()

                is FollowGraphUi.TooFew -> Message(
                    pluralStringResource(R.plurals.follow_graph_too_few, state.needs, state.needs),
                )

                FollowGraphUi.Ready -> Message(stringResource(R.string.follow_graph_intro)) {
                    Button(onClick = onWalk) { Text(stringResource(R.string.follow_graph_walk)) }
                }

                FollowGraphUi.Failed -> Message(stringResource(R.string.follow_graph_failed)) {
                    Button(onClick = onWalk) { Text(stringResource(R.string.follow_graph_retry)) }
                }

                is FollowGraphUi.Shown -> shown(state)
            }
        }
    }
}

@Composable
private fun Message(text: String, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(AlohaSpacing.l),
        verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        action?.invoke()
    }
}

@Composable
private fun Suggestions(
    state: FollowGraphUi.Shown,
    mapper: StatusRowMapper,
    rowActions: StatusActions,
    onFollow: (String) -> Unit,
) {
    val graph = state.graph
    if (graph.suggestions.isEmpty()) {
        return Message(pluralStringResource(R.plurals.follow_graph_none, graph.asked, graph.asked))
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(graph.suggestions, key = { it.id }) { suggestion ->
            Column {
                Person(suggestion.account, mapper, rowActions) {
                    if (suggestion.id in state.following) {
                        Text(
                            stringResource(R.string.follow_graph_following),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(end = AlohaSpacing.m),
                        )
                    } else {
                        OutlinedButton(
                            onClick = { onFollow(suggestion.id) },
                            modifier = Modifier.padding(end = AlohaSpacing.m),
                        ) { Text(stringResource(R.string.follow_graph_follow)) }
                    }
                }
                Text(
                    pluralStringResource(R.plurals.follow_graph_count, suggestion.count, suggestion.count),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = AlohaSpacing.m, end = AlohaSpacing.m, bottom = AlohaSpacing.s),
                )
                HorizontalDivider()
            }
        }
    }
}
