// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.data.Trouble
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.Account
import social.aloha.core.model.StarterPack
import social.aloha.core.navigation.DiscoverTab
import social.aloha.core.network.endpoints.DirectoryOrder
import social.aloha.core.ui.EmptyState
import social.aloha.core.ui.RichLinkTarget
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.Skeleton
import social.aloha.core.ui.StatusActions
import social.aloha.core.ui.StatusNavigation
import social.aloha.core.ui.StatusRowMapper
import social.aloha.core.ui.TabPager
import social.aloha.core.ui.TroubleStrip
import social.aloha.core.ui.rememberThreadRoutedActions

/**
 * Discover's tabs, as [readerId], opened on [start]: who to follow and the directory of the accounts here
 * that chose to be in it, the starter packs, and the photos, videos and hashtags that are trending.
 */
@Composable
public fun ExploreRoute(
    readerId: String,
    navigation: StatusNavigation,
    modifier: Modifier = Modifier,
    start: DiscoverTab = DiscoverTab.People,
    onOpen: (ExploreDestination) -> Unit = {},
) {
    val viewModel = exploreModel(readerId, start)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RichTextColors.fromTheme()
    val mapper = remember(colors) { viewModel.mapper(colors) }
    val nav by rememberUpdatedState(navigation)
    val open by rememberUpdatedState(onOpen)
    val rowActions = rememberThreadRoutedActions(navigation)
    val discovery = hiltViewModel<BlueskyDiscoveryViewModel, BlueskyDiscoveryViewModel.Factory>(
        key = "bluesky-$readerId",
    ) { it.create(readerId) }
    val actions = remember(viewModel, discovery) {
        object : ExploreActions {
            override fun onTab(tab: DiscoverTab) = viewModel.onTab(tab)

            override fun onRetry() {
                viewModel.onRetry()
                discovery.onRetry()
            }

            override fun onPeriod(period: String) = viewModel.onPeriod(period)

            override fun onOrder(order: DirectoryOrder) = viewModel.directory.onOrder(order)

            override fun onMoreDirectory() = viewModel.directory.more()

            override fun onDismiss(accountId: String) = viewModel.onDismiss(accountId)

            override fun onFollowAll(slug: String) = viewModel.onFollowAll(slug)

            override fun onFollowFailedShown() = viewModel.onFollowFailedShown()

            override fun onWeb(url: String) = nav.openWeb(url)

            override fun onOpenPack(pack: StarterPack) = viewModel.packs.open(pack)

            override fun onClosePack() = viewModel.packs.close()

            override fun onRetryPack() = viewModel.packs.retry()

            override fun onFollowMember(member: Account) = viewModel.packs.followMember(member)

            override fun onOpen(destination: ExploreDestination) = open(destination)

            override fun onPhoto(statusId: String) = nav.openThread(statusId)

            override fun onVideo(statusId: String) = nav.openVideo(statusId)
        }
    }
    val bluesky by discovery.uiState.collectAsStateWithLifecycle()
    ExploreScreen(state, mapper, actions, rowActions, modifier, BlueskyParts(bluesky, discovery))
}

/** One model for Discover's tabs and the trending posts of the same screen. */
@Composable
private fun exploreModel(readerId: String, start: DiscoverTab): ExploreViewModel =
    hiltViewModel<ExploreViewModel, ExploreViewModel.Factory>(key = "explore-$readerId") { it.create(readerId, start) }

/**
 * The posts trending on the server of [readerId], under [header], for Search while nothing is typed; the
 * header alone while the reader keeps trends out of sight.
 */
@Composable
public fun TrendingPostsRoute(
    readerId: String,
    navigation: StatusNavigation,
    modifier: Modifier = Modifier,
    start: DiscoverTab = DiscoverTab.People,
    header: @Composable () -> Unit = {},
) {
    val viewModel = exploreModel(readerId, start)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RichTextColors.fromTheme()
    val mapper = remember(colors) { viewModel.mapper(colors) }
    LaunchedEffect(viewModel, state.trends) { if (state.trends) viewModel.onPosts() }
    // a trending post is read here and acted on in its thread
    val rowActions = rememberThreadRoutedActions(navigation)
    TrendingPosts(state, mapper, rowActions, viewModel::onPosts, modifier, header)
}

/** A screen Discover opens beyond its own tabs. */
public sealed interface ExploreDestination {
    /** Who the people the reader follows follow. */
    public data object FollowGraph : ExploreDestination

    /** The posts that share the web address [url], a trending link titled [title]. */
    public data class LinkPosts(val url: String, val title: String) : ExploreDestination

    /** A Bluesky feed by its `at://` [uri], read as a timeline under [title]. */
    public data class BlueskyFeed(val uri: String, val title: String) : ExploreDestination

    /** A search for [query]. */
    public data class Search(val query: String) : ExploreDestination
}

/** What the starter packs ask for. */
internal interface PackActions {
    fun onFollowAll(slug: String)

    fun onFollowFailedShown()

    fun onOpenPack(pack: StarterPack)

    fun onClosePack()

    fun onRetryPack()

    fun onFollowMember(member: Account)
}

/** What Discover asks for. */
internal interface ExploreActions : PackActions {
    fun onTab(tab: DiscoverTab)

    fun onRetry()

    fun onPeriod(period: String)

    fun onOrder(order: DirectoryOrder)

    fun onMoreDirectory()

    fun onDismiss(accountId: String)

    fun onWeb(url: String)

    fun onOpen(destination: ExploreDestination)

    fun onPhoto(statusId: String)

    fun onVideo(statusId: String)
}

@Composable
internal fun ExploreScreen(
    state: ExploreUiState,
    mapper: StatusRowMapper,
    actions: ExploreActions,
    rowActions: StatusActions,
    modifier: Modifier = Modifier,
    bluesky: BlueskyParts = BlueskyParts.None,
) {
    val snackbars = remember { SnackbarHostState() }
    val followFailed = stringResource(R.string.explore_follow_all_failed)
    val memberFailed = state.memberFailed?.let { stringResource(R.string.explore_member_failed, it) }
    // said first and cleared after: clearing it first would end the effect, and the snackbar with it
    LaunchedEffect(state.followFailed, memberFailed) {
        val said = memberFailed ?: followFailed.takeIf { state.followFailed } ?: return@LaunchedEffect
        try {
            snackbars.showSnackbar(said)
        } finally {
            actions.onFollowFailedShown()
        }
    }
    Box(modifier.fillMaxSize()) {
        Pager(state, mapper, actions, rowActions, bluesky)
        // an open sheet is a window above this one, so it shows what is said itself
        if (state.sheet == null) SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
    }
    state.sheet?.let { StarterPackSheet(it, state, mapper, actions, rowActions, snackbars) }
    bluesky.state.pack?.let { pack ->
        BlueskyPackSheet(
            pack,
            bluesky.actions,
            onPerson = { rowActions.onLink(RichLinkTarget.Mention(null, it)) },
            onFeed = { uri, title -> actions.onOpen(ExploreDestination.BlueskyFeed(uri, title)) },
        )
    }
}

@Composable
private fun Pager(
    state: ExploreUiState,
    mapper: StatusRowMapper,
    actions: ExploreActions,
    rowActions: StatusActions,
    bluesky: BlueskyParts,
) {
    TabPager(state.tabs, state.tab, actions::onTab, { stringResource(tabName(it)) }, Modifier.fillMaxSize()) { tab ->
        when (tab) {
            DiscoverTab.People -> Loading(state.people, actions::onRetry) {
                PeopleTab(it, state, mapper, actions, rowActions, bluesky.state)
            }

            DiscoverTab.Packs -> Loading(state.packs, actions::onRetry) {
                PacksTab(it, state.followed, actions, bluesky)
            }

            DiscoverTab.Photos -> Loading(state.photos, actions::onRetry) { PhotosTab(it, actions::onPhoto) }

            DiscoverTab.Videos -> Loading(state.videos, actions::onRetry) { VideosTab(it, actions::onVideo) }

            DiscoverTab.Hashtags -> Loading(state.hashtags, actions::onRetry) {
                HashtagsTab(it, state, actions, rowActions, bluesky.state)
            }
        }
    }
}

/** What [load] holds once it is there; a spinner until then, and why it is not, with a retry. */
@Composable
internal fun <T> Loading(load: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        Load.Waiting -> Skeleton()
        is Load.Failed -> Failed(load.trouble, onRetry, Modifier.fillMaxSize())
        is Load.Loaded -> content(load.value)
    }
}

@Composable
internal fun Failed(trouble: Trouble, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(AlohaSpacing.l), horizontalAlignment = Alignment.CenterHorizontally) {
        TroubleStrip(
            stringResource(if (trouble == Trouble.Offline) R.string.explore_offline else R.string.explore_error),
        )
        Button(onClick = onRetry, modifier = Modifier.padding(top = AlohaSpacing.m)) {
            Text(stringResource(R.string.explore_retry))
        }
    }
}

@Composable
internal fun Empty(text: Int) = EmptyState(stringResource(text))

private fun tabName(tab: DiscoverTab): Int = when (tab) {
    DiscoverTab.People -> R.string.explore_people
    DiscoverTab.Packs -> R.string.explore_packs
    DiscoverTab.Photos -> R.string.explore_photos
    DiscoverTab.Videos -> R.string.explore_videos
    DiscoverTab.Hashtags -> R.string.explore_hashtags
}
