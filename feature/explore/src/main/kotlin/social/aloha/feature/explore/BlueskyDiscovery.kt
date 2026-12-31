// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.bluesky.Bluesky
import social.aloha.core.data.bluesky.BlueskyDiscovery
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.BlueskyAvailability
import social.aloha.core.model.BlueskyPerson
import social.aloha.core.model.BlueskyStarterPack
import social.aloha.core.model.BlueskyTrend
import social.aloha.core.model.StarterPackFollow

/** A Bluesky starter pack opened by its address: on its way, there, or not found. */
internal sealed interface BlueskyPackUi {
    data object Loading : BlueskyPackUi

    data object Failed : BlueskyPackUi

    data class Shown(
        val pack: BlueskyStarterPack,
        val following: Boolean = false,
        val result: StarterPackFollow? = null,
    ) : BlueskyPackUi
}

@Immutable
internal data class BlueskyDiscoveryUiState(
    val available: Boolean = false,
    val suggestions: List<BlueskyPerson> = emptyList(),
    val trends: List<BlueskyTrend> = emptyList(),
    val pack: BlueskyPackUi? = null,
)

/** Discover's Bluesky parts: what they show and what they ask for; nothing where Bluesky is not there. */
internal class BlueskyParts(val state: BlueskyDiscoveryUiState, val actions: BlueskyDiscoveryActions) {
    companion object {
        val None = BlueskyParts(
            BlueskyDiscoveryUiState(),
            object : BlueskyDiscoveryActions {
                override fun onOpenPack(address: String) = Unit

                override fun onClosePack() = Unit

                override fun onFollowPack() = Unit
            },
        )
    }
}

/** What Discover's Bluesky parts ask for. */
internal interface BlueskyDiscoveryActions {
    fun onOpenPack(address: String)

    fun onClosePack()

    fun onFollowPack()
}

/** Who and what Bluesky suggests, where the reader's server bridges to it, and its starter packs by address. */
@HiltViewModel(assistedFactory = BlueskyDiscoveryViewModel.Factory::class)
internal class BlueskyDiscoveryViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val bluesky: Bluesky,
    private val discovery: BlueskyDiscovery,
) : ViewModel(),
    BlueskyDiscoveryActions {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): BlueskyDiscoveryViewModel
    }

    private val state = MutableStateFlow(BlueskyDiscoveryUiState())
    val uiState: StateFlow<BlueskyDiscoveryUiState> = state.asStateFlow()

    private var loading: Job? = null

    init {
        load()
    }

    /** Asks again whether Bluesky is there, where it is not shown yet. */
    fun onRetry() {
        if (!state.value.available && loading?.isActive != true) load()
    }

    private fun load() {
        loading = viewModelScope.launch {
            val reader = accounts.byId(readerId)?.takeIf { it.capabilities.isNextcloudSocial } ?: return@launch
            if (bluesky.probe(reader) != BlueskyAvailability.Available) return@launch
            val suggestions = async { discovery.suggestions(reader) }
            val trends = discovery.trends(reader)
            state.update {
                it.copy(
                    available = true,
                    suggestions = (suggestions.await() as? Answer.Got)?.value.orEmpty(),
                    trends = (trends as? Answer.Got)?.value.orEmpty(),
                )
            }
        }
    }

    override fun onOpenPack(address: String) {
        val pack = address.trim().takeIf { it.isNotEmpty() } ?: return
        state.update { it.copy(pack = BlueskyPackUi.Loading) }
        viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            val shown = (discovery.starterPack(reader, pack) as? Answer.Got)?.value
            state.update { it.copy(pack = shown?.let { found -> BlueskyPackUi.Shown(found) } ?: BlueskyPackUi.Failed) }
        }
    }

    override fun onClosePack() = state.update { it.copy(pack = null) }

    override fun onFollowPack() {
        val shown = state.value.pack as? BlueskyPackUi.Shown ?: return
        if (shown.following) return
        state.update { it.copy(pack = shown.copy(following = true)) }
        viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            val dids = shown.pack.members.map { it.did }.filter { it.isNotEmpty() }
            val answer = discovery.followStarterPack(reader, shown.pack.uri, dids)
            val result = (answer as? Answer.Got)?.value ?: StarterPackFollow(emptyList(), dids)
            state.update { it.copy(pack = shown.copy(following = false, result = result)) }
        }
    }
}

/** Who Bluesky suggests, each opening as a profile here, and the way to open a starter pack of Bluesky's. */
internal fun LazyListScope.blueskyPeople(state: BlueskyDiscoveryUiState, onPerson: (String) -> Unit) {
    if (!state.available) return
    section(R.string.explore_bluesky_suggested, state.suggestions.isNotEmpty()) {
        items(state.suggestions, key = { "b:${it.did.ifEmpty { it.handle }}" }) { person ->
            BlueskyPersonRow(person) { onPerson(person.handle) }
        }
    }
}

/** What trends on Bluesky: a trend with a feed opens it, any other a search for it. */
internal fun LazyListScope.blueskyTrends(state: BlueskyDiscoveryUiState, onTrend: (BlueskyTrend) -> Unit) {
    if (!state.available) return
    section(R.string.explore_bluesky_trending, state.trends.isNotEmpty()) {
        items(state.trends, key = { "t:${it.topic}${it.feed}" }) { trend ->
            ListItem(
                leadingContent = { Icon(AlohaIcons.Feed, contentDescription = null) },
                modifier = Modifier.clickable { onTrend(trend) },
            ) { Text(trend.title) }
        }
    }
}

/** The field a Bluesky starter pack's address goes in. */
@Composable
internal fun BlueskyPackField(actions: BlueskyDiscoveryActions) {
    var address by rememberSaveable { mutableStateOf("") }
    Row(
        Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text(stringResource(R.string.explore_bluesky_pack_field)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = { actions.onOpenPack(address) },
            enabled = address.isNotBlank(),
            modifier = Modifier.padding(start = AlohaSpacing.s),
        ) { Text(stringResource(R.string.explore_bluesky_pack_open)) }
    }
}

/** A Bluesky starter pack: who made it, its people and feeds, and following them all. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlueskyPackSheet(
    pack: BlueskyPackUi,
    actions: BlueskyDiscoveryActions,
    onPerson: (String) -> Unit,
    onFeed: (uri: String, title: String) -> Unit,
) {
    val title = (pack as? BlueskyPackUi.Shown)?.pack?.name.orEmpty()
    ModalBottomSheet(onDismissRequest = actions::onClosePack, modifier = Modifier.semantics { paneTitle = title }) {
        when (pack) {
            BlueskyPackUi.Loading ->
                CircularProgressIndicator(Modifier.padding(AlohaSpacing.l).align(Alignment.CenterHorizontally))

            BlueskyPackUi.Failed ->
                Text(stringResource(R.string.explore_bluesky_pack_failed), Modifier.padding(AlohaSpacing.l))

            is BlueskyPackUi.Shown -> PackContent(pack, actions, onPerson, onFeed)
        }
    }
}

@Composable
private fun PackContent(
    shown: BlueskyPackUi.Shown,
    actions: BlueskyDiscoveryActions,
    onPerson: (String) -> Unit,
    onFeed: (String, String) -> Unit,
) {
    val pack = shown.pack
    LazyColumn {
        item(key = "head") {
            Column(
                Modifier.padding(horizontal = AlohaSpacing.m),
                verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs),
            ) {
                Text(
                    pack.name,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                pack.creator?.let { Text(stringResource(R.string.explore_bluesky_pack_by, it.displayName)) }
                if (pack.joined > 0) {
                    Text(pluralStringResource(R.plurals.explore_bluesky_pack_joined, pack.joined, pack.joined))
                }
                if (pack.description.isNotBlank()) Text(pack.description)
                shown.result?.let { result ->
                    val (plural, count) = if (result.failed.isEmpty()) {
                        R.plurals.explore_bluesky_pack_followed to result.followed.size
                    } else {
                        R.plurals.explore_bluesky_pack_some_failed to result.failed.size
                    }
                    Text(
                        pluralStringResource(plural, count, count),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(onClick = actions::onFollowPack, enabled = !shown.following && shown.result == null) {
                    Text(stringResource(R.string.explore_follow_all))
                }
            }
        }
        section(R.string.explore_bluesky_pack_feeds, pack.feeds.isNotEmpty()) {
            items(pack.feeds, key = { "f:${it.uri}" }) { feed ->
                ListItem(
                    leadingContent = { Icon(AlohaIcons.Feed, contentDescription = null) },
                    modifier = Modifier.clickable { onFeed(feed.uri, feed.title) },
                ) { Text(feed.title) }
            }
        }
        section(R.string.explore_bluesky_pack_people, pack.members.isNotEmpty()) {
            items(pack.members, key = { "m:${it.did.ifEmpty { it.handle }}" }) { person ->
                BlueskyPersonRow(person) { onPerson(person.handle) }
            }
        }
    }
}

@Composable
private fun BlueskyPersonRow(person: BlueskyPerson, onOpen: () -> Unit) {
    ListItem(
        leadingContent = {
            AsyncImage(person.avatar, contentDescription = null, modifier = Modifier.size(AVATAR).clip(CircleShape))
        },
        supportingContent = { Text("@" + person.handle, maxLines = 1) },
        modifier = Modifier.clickable(onClick = onOpen),
    ) { Text(person.displayName, maxLines = 1) }
}

private val AVATAR = 40.dp
