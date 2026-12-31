// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.Trouble
import social.aloha.core.data.explore.Explore
import social.aloha.core.data.explore.MediaDiscovery
import social.aloha.core.data.explore.People
import social.aloha.core.data.explore.TrendingPhotos
import social.aloha.core.data.profile.FollowedAuthors
import social.aloha.core.data.profile.ProfileRepository
import social.aloha.core.data.trouble
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.html.RichTextCache
import social.aloha.core.model.Card
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.StarterPack
import social.aloha.core.model.Status
import social.aloha.core.model.Tag
import social.aloha.core.navigation.DiscoverTab
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.StatusRowMapper

/** Whether the tab shows what is trending, which the reader may keep out of sight. */
internal val DiscoverTab.trending: Boolean get() =
    this == DiscoverTab.Photos || this == DiscoverTab.Videos || this == DiscoverTab.Hashtags

/** Something Discover loads: on its way, loaded, or not, and why. */
internal sealed interface Load<out T> {
    data object Waiting : Load<Nothing>

    data class Loaded<T>(val value: T) : Load<T>

    data class Failed(val trouble: Trouble) : Load<Nothing>
}

@Immutable
internal data class ExploreUiState(
    val tab: DiscoverTab = DiscoverTab.People,
    /** The trending posts, which Search lists under its empty field. */
    val posts: Load<List<Status>> = Load.Waiting,
    val hashtags: Load<List<Tag>> = Load.Waiting,
    val period: String = Explore.PERIODS[2],
    /** The trending links, listed under the hashtags; without them their section is left out. */
    val links: List<Card> = emptyList(),
    /**
     * Whether the server is Aloha Social, which alone has starter packs and the follow graph, and measures
     * trending hashtags over a period the reader picks.
     */
    val aloha: Boolean = false,
    val people: Load<People> = Load.Waiting,
    val packs: Load<List<StarterPack>> = Load.Waiting,
    val photos: Load<TrendingPhotos> = Load.Waiting,
    val videos: Load<List<Status>> = Load.Waiting,
    /** The starter packs followed here, which say so rather than offer it again. */
    val followed: Set<String> = emptySet(),
    /** A starter pack could not be followed, said once. */
    val followFailed: Boolean = false,
    /** The starter pack open in its sheet. */
    val sheet: PackSheet? = null,
    /** Whether the reader follows each account asked about, by id. */
    val following: Map<String, Boolean> = emptyMap(),
    /** The accounts whose approval a follow request of the reader's waits on. */
    val requested: Set<String> = emptySet(),
    /** The name of a member of a starter pack who could not be followed, said once. */
    val memberFailed: String? = null,
    val directory: Directory = Directory(),
    val viewer: String = "",
    /** Whether what is trending shows; off, Discover is its people and starter packs. */
    val trends: Boolean = true,
) {
    /** The tabs there are, in their order. */
    val tabs: List<DiscoverTab>
        get() = DiscoverTab.entries.filter { (trends || !it.trending) && (aloha || it != DiscoverTab.Packs) }
}

/**
 * Discover as one account: each tab loads the first time it is shown, and again on a retry. A
 * suggestion dismissed goes at once, and comes back if the server would not forget it. A starter pack
 * opens with its members, each saying whether the reader follows them.
 */
@HiltViewModel(assistedFactory = ExploreViewModel.Factory::class)
internal class ExploreViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    @Assisted start: DiscoverTab,
    private val accounts: AccountRepository,
    private val explore: Explore,
    private val media: MediaDiscovery,
    private val cache: RichTextCache,
    reading: ReadingPreferences,
    private val profiles: ProfileRepository,
    private val follows: FollowedAuthors,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String, start: DiscoverTab): ExploreViewModel
    }

    private val state = MutableStateFlow(ExploreUiState(tab = start))
    val uiState: StateFlow<ExploreUiState> = state.asStateFlow()

    /** The directory under the people, paged. */
    val directory = DirectoryPages(state, viewModelScope, explore) { reader }

    private var reader: SignedInAccount? = null
    private var postsAsked = false

    init {
        viewModelScope.launch {
            val account = accounts.byId(readerId) ?: return@launch
            reader = account
            state.update { it.copy(aloha = account.capabilities.isNextcloudSocial, viewer = account.serverAccountId) }
            // what is shown by now, which may have been picked before the account was known
            load(state.value.tab)
            if (postsAsked) loadPosts()
        }
        viewModelScope.launch {
            reading.style.map { it.showTrends }.distinctUntilChanged().collect { trends ->
                state.update {
                    it.copy(
                        trends = trends,
                        tab = it.tab.takeUnless { tab -> !trends && tab.trending } ?: DiscoverTab.People,
                    )
                }
                if (reader != null && waiting(state.value.tab)) load(state.value.tab)
            }
        }
        viewModelScope.launch {
            follows.observe(readerId).collect { following -> state.update { it.copy(following = following) } }
        }
        viewModelScope.launch {
            follows.observeRequested(readerId).collect { requested -> state.update { it.copy(requested = requested) } }
        }
    }

    /** The posts as rows, drawn in [colors]. */
    fun mapper(colors: RichTextColors): StatusRowMapper = StatusRowMapper(cache, colors)

    fun onTab(tab: DiscoverTab) {
        state.update { it.copy(tab = tab) }
        if (waiting(tab)) load(tab)
    }

    fun onRetry() = load(state.value.tab)

    /** The trending posts are shown: asked for once, and again on a retry. */
    fun onPosts() {
        postsAsked = true
        if (state.value.posts !is Load.Loaded) loadPosts()
    }

    private fun loadPosts() {
        val account = reader ?: return
        viewModelScope.launch {
            val answer = explore.posts(account).load()
            state.update { it.copy(posts = answer) }
        }
    }

    fun onPeriod(period: String) {
        state.update { it.copy(period = period, hashtags = Load.Waiting) }
        load(DiscoverTab.Hashtags)
    }

    fun onDismiss(accountId: String) {
        val account = reader ?: return
        val shown = (state.value.people as? Load.Loaded)?.value?.suggestions ?: return
        val index = shown.indexOfFirst { it.id == accountId }
        if (index < 0) return
        val dismissed = shown[index]
        people { it.copy(suggestions = it.suggestions.filterNot { s -> s.id == accountId }) }
        viewModelScope.launch {
            // the server would not forget them: they are suggested again, where they were, and only they
            if (explore.dismiss(account, accountId) is Answer.Missed) {
                people { now ->
                    val back = now.suggestions.toMutableList().apply { add(index.coerceAtMost(size), dismissed) }
                    now.copy(suggestions = back)
                }
            }
        }
    }

    private fun people(change: (People) -> People) = state.update { now ->
        val loaded = (now.people as? Load.Loaded)?.value ?: return@update now
        now.copy(people = Load.Loaded(change(loaded)))
    }

    /** The starter pack sheet, and following a pack whole, from it or from its row. */
    val packs = PackSheets(state, viewModelScope, explore, profiles, follows) { reader }

    fun onFollowAll(slug: String) = packs.followAll(slug)

    fun onFollowFailedShown() = state.update { it.copy(followFailed = false, memberFailed = null) }

    private fun waiting(tab: DiscoverTab): Boolean = when (tab) {
        DiscoverTab.People -> state.value.people !is Load.Loaded
        DiscoverTab.Packs -> state.value.packs !is Load.Loaded
        DiscoverTab.Photos -> state.value.photos !is Load.Loaded
        DiscoverTab.Videos -> state.value.videos !is Load.Loaded
        DiscoverTab.Hashtags -> state.value.hashtags !is Load.Loaded
    }

    private fun load(tab: DiscoverTab) {
        val account = reader ?: return
        // the directory ends the people, a page of its own that pages on
        if (tab == DiscoverTab.People && state.value.directory.accounts.isEmpty()) directory.more()
        viewModelScope.launch {
            when (tab) {
                DiscoverTab.People -> explore.people(account).load().let { people ->
                    state.update { it.copy(people = people) }
                }

                DiscoverTab.Packs -> explore.packs(account).load().let { packs ->
                    state.update { it.copy(packs = packs) }
                }

                DiscoverTab.Photos -> media.photos(account).load().let { found ->
                    state.update { it.copy(photos = found) }
                }

                DiscoverTab.Videos -> media.videos(account).load().let { found ->
                    state.update { it.copy(videos = found) }
                }

                DiscoverTab.Hashtags -> hashtags(account)
            }
        }
    }

    private suspend fun hashtags(account: SignedInAccount) = coroutineScope {
        if (state.value.links.isEmpty()) {
            launch {
                val links = (explore.links(account) as? Answer.Got)?.value ?: return@launch
                state.update { it.copy(links = links) }
            }
        }
        val period = state.value.period
        val answer = explore.hashtags(account, period).load()
        state.update { if (it.period == period) it.copy(hashtags = answer) else it }
    }
}

internal fun <T> Answer<T>.load(): Load<T> = when (this) {
    is Answer.Got -> Load.Loaded(value)
    is Answer.Missed -> Load.Failed(error.trouble)
}
