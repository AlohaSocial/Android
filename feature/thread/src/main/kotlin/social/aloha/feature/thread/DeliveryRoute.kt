// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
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
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.thread.ThreadRepository
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.DeliveryInstance
import social.aloha.core.model.DeliveryReport
import social.aloha.core.model.DeliveryState
import social.aloha.core.navigation.DeliveryKey
import social.aloha.core.ui.PostAge
import social.aloha.core.ui.Skeleton
import social.aloha.core.ui.short

/** The delivery report of one of the reader's own posts, as the screen shows it. */
@Immutable
internal sealed interface DeliveryUiState {
    data object Loading : DeliveryUiState

    data object Failed : DeliveryUiState

    data class Shown(val report: DeliveryReport, val now: Instant) : DeliveryUiState
}

/** Reads where the reader's post got to, once, and again when asked. */
@HiltViewModel(assistedFactory = DeliveryViewModel.Factory::class)
internal class DeliveryViewModel @AssistedInject constructor(
    @Assisted private val key: DeliveryKey,
    private val accounts: AccountRepository,
    private val threads: ThreadRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(key: DeliveryKey): DeliveryViewModel
    }

    private val state = MutableStateFlow<DeliveryUiState>(DeliveryUiState.Loading)
    val uiState: StateFlow<DeliveryUiState> = state.asStateFlow()

    init {
        onRetry()
    }

    fun onRetry() {
        state.value = DeliveryUiState.Loading
        viewModelScope.launch {
            val answer = accounts.byId(key.readerId)?.let { threads.delivery(it, key.statusId) }
            state.value = if (answer is Answer.Got) {
                DeliveryUiState.Shown(answer.value, Instant.now())
            } else {
                DeliveryUiState.Failed
            }
        }
    }
}

@Composable
public fun DeliveryRoute(key: DeliveryKey, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<DeliveryViewModel, DeliveryViewModel.Factory>(key = key.toString()) {
        it.create(key)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DeliveryScreen(state, onBack, viewModel::onRetry, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeliveryScreen(
    state: DeliveryUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.delivery_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AlohaIcons.Back, stringResource(R.string.thread_back)) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state) {
                DeliveryUiState.Loading -> Skeleton()
                DeliveryUiState.Failed -> DeliveryFailed(onRetry)
                is DeliveryUiState.Shown -> DeliveryList(state.report, state.now)
            }
        }
    }
}

@Composable
private fun DeliveryList(report: DeliveryReport, now: Instant) {
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "summary") {
            DeliverySummary(report)
            HorizontalDivider()
        }
        items(report.instances, key = { it.id }) { instance ->
            InstanceRow(instance, now)
            HorizontalDivider()
        }
    }
}

@Composable
private fun DeliverySummary(report: DeliveryReport) {
    val days = (report.retention / SECONDS_PER_DAY).coerceAtLeast(1)
    Column(Modifier.padding(AlohaSpacing.l), verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        if (report.total == 0) {
            Text(stringResource(R.string.delivery_none), style = MaterialTheme.typography.bodyLarge)
        } else {
            Text(
                pluralStringResource(R.plurals.delivery_reached, report.total, report.delivered, report.total),
                style = MaterialTheme.typography.titleMedium,
            )
            val open = report.sending + report.waiting + report.failing
            if (open > 0) Text(pluralStringResource(R.plurals.delivery_open, open, open))
            if (report.abandoned > 0) {
                Text(pluralStringResource(R.plurals.delivery_abandoned, report.abandoned, report.abandoned))
            }
        }
        Text(
            pluralStringResource(R.plurals.delivery_retention, days, days),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InstanceRow(instance: DeliveryInstance, now: Instant) {
    val state = stringResource(
        when (instance.state) {
            DeliveryState.Delivered -> R.string.delivery_state_delivered
            DeliveryState.Sending -> R.string.delivery_state_sending
            DeliveryState.Waiting -> R.string.delivery_state_waiting
            DeliveryState.Failing -> R.string.delivery_state_failing
            DeliveryState.Abandoned -> R.string.delivery_state_abandoned
        },
    )
    val justNow = stringResource(R.string.delivery_just_now)
    val last = instance.last?.let { PostAge.of(it, now).short(justNow) }
    val tries = pluralStringResource(R.plurals.delivery_tries, instance.tries, instance.tries)
    ListItem(
        supportingContent = { Text(listOfNotNull(state, tries, last).joinToString(" · ")) },
    ) { Text(instance.host) }
}

@Composable
private fun DeliveryFailed(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(AlohaSpacing.l),
        verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.delivery_error), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry) { Text(stringResource(R.string.thread_retry)) }
    }
}

private const val SECONDS_PER_DAY = 86_400
