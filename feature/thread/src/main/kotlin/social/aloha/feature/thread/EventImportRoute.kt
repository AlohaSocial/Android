// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.nextcloud.NextcloudExtras
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.navigation.EventImportKey
import social.aloha.core.network.ApiError

/** Where putting an event into Nextcloud Calendar stands; [calendar] names the one it went into. */
@Immutable
internal data class EventImportUiState(val step: Step = Step.Working, val calendar: String = "") {
    enum class Step { Working, Added, AlreadyThere, NotConnected, NoCalendar, Failed }
}

/** Puts a post's event into the reader's Nextcloud Calendar as soon as it opens. */
@HiltViewModel(assistedFactory = EventImportViewModel.Factory::class)
internal class EventImportViewModel @AssistedInject constructor(
    @Assisted private val key: EventImportKey,
    private val accounts: AccountRepository,
    private val extras: NextcloudExtras,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(key: EventImportKey): EventImportViewModel
    }

    private val state = MutableStateFlow(EventImportUiState())
    val uiState: StateFlow<EventImportUiState> = state.asStateFlow()

    init {
        onRetry()
    }

    fun onRetry() {
        state.value = EventImportUiState()
        viewModelScope.launch {
            val reader = accounts.byId(key.readerId) ?: return@launch
            state.value = when (val answer = extras.importEvent(reader, key.statusId)) {
                is Answer.Got -> EventImportUiState(
                    if (answer.value.already) EventImportUiState.Step.AlreadyThere else EventImportUiState.Step.Added,
                    answer.value.calendar,
                )

                is Answer.Missed -> EventImportUiState(stepOf(answer.error))
            }
        }
    }

    private fun stepOf(error: ApiError) = when {
        error is ApiError.Unauthorised -> EventImportUiState.Step.NotConnected
        error is ApiError.Server && error.status == CONFLICT -> EventImportUiState.Step.NoCalendar
        else -> EventImportUiState.Step.Failed
    }

    private companion object {
        const val CONFLICT = 409
    }
}

@Composable
public fun EventImportRoute(
    key: EventImportKey,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<EventImportViewModel, EventImportViewModel.Factory>(key = key.toString()) {
        it.create(key)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    EventImportScreen(state, onConnect, viewModel::onRetry, onBack, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventImportScreen(
    state: EventImportUiState,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.event_import_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Close, stringResource(R.string.event_import_close)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(AlohaSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
        ) {
            if (state.step == EventImportUiState.Step.Working) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                Text(message(state), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            when (state.step) {
                EventImportUiState.Step.NotConnected -> Button(onClick = onConnect) {
                    Text(stringResource(R.string.event_import_connect))
                }

                EventImportUiState.Step.Failed -> Button(onClick = onRetry) {
                    Text(stringResource(R.string.event_import_retry))
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun message(state: EventImportUiState): String = when (state.step) {
    EventImportUiState.Step.Added -> if (state.calendar.isEmpty()) {
        stringResource(R.string.event_import_added_plain)
    } else {
        stringResource(R.string.event_import_added, state.calendar)
    }

    EventImportUiState.Step.AlreadyThere -> stringResource(R.string.event_import_already)

    EventImportUiState.Step.NotConnected -> stringResource(R.string.event_import_not_connected)

    EventImportUiState.Step.NoCalendar -> stringResource(R.string.event_import_no_calendar)

    EventImportUiState.Step.Failed, EventImportUiState.Step.Working -> stringResource(R.string.event_import_failed)
}
