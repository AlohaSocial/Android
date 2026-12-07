// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.timeline

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import java.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.NewAccount
import social.aloha.core.data.profile.FollowedAuthors
import social.aloha.core.data.sync.TimelineSignals
import social.aloha.core.data.timeline.FilterRepository
import social.aloha.core.data.timeline.StatusInteractions
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.data.timeline.TimelinePosition
import social.aloha.core.data.timeline.TimelinePositions
import social.aloha.core.data.timeline.TimelineRepository
import social.aloha.core.data.timeline.Toggle
import social.aloha.core.data.video.WatchPositions
import social.aloha.core.database.AccountsDatabase
import social.aloha.core.database.CacheDatabase
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.datastore.ModePreferences
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.datastore.TokenVault
import social.aloha.core.html.RichTextCache
import social.aloha.core.media.ImagePrefetcher
import social.aloha.core.model.AccessToken
import social.aloha.core.model.FeedMode
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.SwipeAction
import social.aloha.core.model.TimelineKey
import social.aloha.core.model.TimelineSource
import social.aloha.core.network.RateLimiter
import social.aloha.core.testing.FakeSecretCipher
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.MockCredentials
import social.aloha.core.testing.NumberedTimeline
import social.aloha.core.ui.RichTextColors

// the ViewModel's scope is the main dispatcher, which a JVM test replaces
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TimelineViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val clock = Clock.systemUTC()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val accountsDb = Room.inMemoryDatabaseBuilder(context, AccountsDatabase::class.java).build()
    private val cache = Room.inMemoryDatabaseBuilder(context, CacheDatabase::class.java).build()
    private val accounts = AccountRepository(
        accountsDb.accountDao(),
        TokenVault(InMemoryDataStore(ByteArray(0)), FakeSecretCipher(), Dispatchers.IO),
        AppPreferences(InMemoryDataStore(emptyPreferences())),
        clock,
        scope,
    )
    private val clients =
        ClientFactory(OkHttpClient(), RateLimiter(nowMillis = clock::millis), Dispatchers.IO, accounts)
    private val statuses = StatusRepository(cache.statusDao(), clock)
    private val settings = AccountSettingsStore(InMemoryDataStore(emptyMap()))
    private val preferences = AppPreferences(InMemoryDataStore(emptyPreferences()))
    private val modes = ModePreferences(InMemoryDataStore(emptyPreferences()))
    private val signals = TimelineSignals()
    private val timeline = NumberedTimeline().apply { newest = 100 }
    private val server = MockWebServer().apply { dispatcher = timeline }
    private lateinit var viewModel: TimelineViewModel

    @Before
    fun create() = runBlocking {
        server.start()
        val apiBase = server.url("/")
        accounts.signedIn(
            NewAccount(
                apiBase.host,
                "6",
                "alice",
                "Alice",
                null,
                null,
                ServerCapabilities.minimal(apiBase.toString()),
                profilePending = false,
            ),
            AccessToken(MockCredentials.ACCESS_TOKEN, ""),
        )
        viewModel = create(TimelineFeed.Home)
    }

    private fun create(feed: TimelineFeed) = main.keep(
        TimelineViewModel(
            feed,
            accounts,
            TimelineRepository(cache.timelineDao(), statuses, clients, accounts, clock, Dispatchers.IO),
            TimelineRowBuilder(
                RichTextCache(),
                FilterRepository(cache.filterDao(), clients),
                FollowedAuthors(clients),
                clock,
            ),
            StatusInteractions(statuses, clients),
            TimelinePositions(cache.positionDao(), clients),
            settings,
            preferences,
            ReadingPreferences(InMemoryDataStore(emptyPreferences())),
            modes,
            clock,
            ApplicationProvider.getApplicationContext<Context>().let { ImagePrefetcher(it, ImageLoader(it)) },
            signals,
            WatchPositions(clients, cache.watchPositionDao(), statuses, clock),
        ),
    ).apply { onColors(RichTextColors(Color.Blue, Color.Gray, Color.LightGray)) }

    @After
    fun close() {
        main.clear()
        scope.cancel()
        accountsDb.close()
        cache.close()
        server.close()
    }

    private suspend fun await(predicate: (TimelineUiState) -> Boolean): TimelineUiState =
        withTimeout(10.seconds) { viewModel.uiState.first(predicate) }

    private fun TimelineUiState.postIds() = items.filterIsInstance<TimelineItem.Post>().map { it.row.statusId }

    private fun TimelineUiState.row(id: String) = items.filterIsInstance<TimelineItem.Post>().single {
        it.row.statusId ==
            id
    }.row

    @Test
    fun `the first open shows the newest page, with nothing held back`() = runBlocking {
        val state = await { it.loadedOnce && it.items.isNotEmpty() }
        assertEquals((100 downTo 81).map(Int::toString), state.postIds())
        assertEquals(0, state.pending)
        assertEquals(null, state.trouble)
    }

    @Test
    fun `posts a refresh brings wait behind the pill, and revealing them scrolls to the top`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        timeline.newest = 103
        viewModel.onRefresh()
        val held = await { it.pending == 3 }
        assertEquals("100", held.postIds().first())
        viewModel.onRevealPending()
        val shown = await { it.pending == 0 && it.scrollToTop }
        assertEquals(listOf("103", "102", "101", "100"), shown.postIds().take(4))
        viewModel.onScrolledToTop()
        assertFalse(await { !it.scrollToTop }.scrollToTop)
    }

    @Test
    fun `a timeline on screen refreshes when a poll says it is due, and holds what came behind the pill`() =
        runBlocking {
            await { it.loadedOnce && it.items.isNotEmpty() }
            val account = checkNotNull(accounts.activeAccount.value)
            viewModel.onShown(isShown = true)
            assertTrue(signals.onScreen(account.id))
            timeline.newest = 102
            signals.markDue(account.id)
            assertEquals("100", await { it.pending == 2 }.postIds().first())
            viewModel.onShown(isShown = false)
            // one off screen is not kept fresh: it refreshes when it is shown again
            assertFalse(signals.onScreen(account.id))
        }

    @Test
    fun `the caught-up line sits above the newest post read before, from this device or the server`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        // nothing read before: no line
        assertFalse(await { it.loadedOnce }.items.any { it is TimelineItem.CaughtUp })
        val account = checkNotNull(accounts.activeAccount.value)
        // the previous visit on this device ended at 95, and the process started over
        TimelinePositions(cache.positionDao(), clients).save(account, TimelineKey.home(), TimelinePosition("95", 0))
        viewModel = create(TimelineFeed.Home)
        val state = await { it.items.any { item -> item is TimelineItem.CaughtUp } }
        assertEquals("95", state.items[state.items.indexOf(TimelineItem.CaughtUp) + 1].key)
        // the restore lands on the post itself, the line just above the top edge
        assertEquals(TimelineUiState.Restore(index = 6, offset = 0), await { it.restoreTo != null }.restoreTo)
        // another device read on to 98: the line follows the newest read anywhere
        timeline.homeMarker = 98
        viewModel = create(TimelineFeed.Home)
        val synced = await { it.items.any { item -> item is TimelineItem.CaughtUp } }
        assertEquals("98", synced.items[synced.items.indexOf(TimelineItem.CaughtUp) + 1].key)
        viewModel.onCaughtUp()
        assertTrue(await { it.scrollToTop }.scrollToTop)
    }

    @Test
    fun `nearing the end loads the next page below`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        viewModel.onNearEnd()
        val state = await { it.postIds().size == 40 && !it.loadingOlder }
        assertEquals("61", state.postIds().last())
    }

    @Test
    fun `a favourite shows at once and stays when the server agrees`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        viewModel.onToggle("99", Toggle.Favourite)
        assertTrue(await { it.row("99").state.favourited }.row("99").state.favourited)
        assertFalse(viewModel.uiState.value.actionFailed)
    }

    @Test
    fun `a favourite the server refuses is taken back and reported`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        timeline.failActions = true
        viewModel.onToggle("99", Toggle.Favourite)
        // the guess is shown first, then taken back when the server refuses
        val state = await { it.actionFailed && !it.row("99").state.favourited }
        assertFalse(state.row("99").state.favourited)
        viewModel.onActionFailureShown()
        assertFalse(await { !it.actionFailed }.actionFailed)
    }

    @Test
    fun `the source chosen is kept for the account and loads its own timeline`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        viewModel.onSource(TimelineSource.Local)
        val state = await { it.source == TimelineSource.Local && it.loadedOnce && it.items.isNotEmpty() }
        assertEquals("100", state.postIds().first())
        val account = checkNotNull(accounts.activeAccount.value)
        assertEquals(TimelineSource.Local, settings.settings(account.id).first().homeSource)
    }

    @Test
    fun `a server that disables its live feeds offers only Following, whatever was chosen before`() = runBlocking {
        await { it.loadedOnce && it.items.isNotEmpty() }
        val account = checkNotNull(accounts.activeAccount.value)
        settings.update(account.id) { it.copy(homeSource = TimelineSource.Local) }
        await { it.source == TimelineSource.Local }
        accounts.updateCapabilities(account.id, account.capabilities.copy(localFeed = false, federatedFeed = false))
        val state = await { it.sources == listOf(TimelineSource.Home) }
        assertEquals(TimelineSource.Home, state.source)
    }

    @Test
    fun `a titled timeline reads as the account it was opened for, not the active one`() = runBlocking {
        val other = MockWebServer().apply {
            dispatcher = NumberedTimeline().apply { newest = 50 }
            start()
        }
        try {
            val alice = accounts.activeAccount.filterNotNull().first()
            val otherBase = other.url("/")
            val bob = accounts.signedIn(
                NewAccount(
                    otherBase.host,
                    "7",
                    "bob",
                    "Bob",
                    null,
                    null,
                    ServerCapabilities.minimal(otherBase.toString()),
                    profilePending = false,
                ),
                AccessToken(MockCredentials.ACCESS_TOKEN, ""),
            )
            accounts.activate(alice.id)
            withTimeout(10.seconds) { accounts.activeAccount.first { it?.id == alice.id } }
            val link = create(TimelineFeed.Titled(TimelineSource.Link("https://news.example/a"), "A", bob.id))
            withTimeout(10.seconds) { link.uiState.first { it.loadedOnce && it.items.isNotEmpty() } }
            fun MockWebServer.linkReads() =
                List(requestCount) { takeRequest() }.count { it.url.encodedPath.endsWith("/timelines/link") }
            assertEquals(1, other.linkReads())
            assertEquals(0, server.linkReads())
        } finally {
            other.close()
        }
    }

    @Test
    fun `a hashtag reads its own public timeline, with no sources to choose and nothing hidden`() = runBlocking {
        val tag = create(TimelineFeed.Tag("surf"))
        val state = withTimeout(10.seconds) { tag.uiState.first { it.loadedOnce && it.items.isNotEmpty() } }
        assertEquals(TimelineSource.Hashtag("surf"), state.source)
        assertEquals(emptyList<TimelineSource>(), state.sources)
        // stored under the hashtag's own timeline, apart from home's
        val reader = checkNotNull(accounts.activeAccount.value)
        assertTrue(
            cache.timelineDao().entries(
                reader.id,
                TimelineKey.home(TimelineSource.Hashtag("surf")).storageKey,
            ).isNotEmpty(),
        )
    }

    @Test
    fun `a mode reads its own kind of post from a source of its own, with nothing of home's hidden`() = runBlocking {
        timeline.media = { if (it % 2 == 0) listOf(NumberedTimeline.image(it)) else emptyList() }
        val account = accounts.activeAccount.filterNotNull().first()
        settings.update(account.id) { it.copy(showBoosts = false, homeSource = TimelineSource.Federated) }
        val photos = create(TimelineFeed.Mode(FeedMode.Photos))
        val state = withTimeout(10.seconds) { photos.uiState.first { it.loadedOnce && it.items.isNotEmpty() } }
        assertEquals((100 downTo 62 step 2).map(Int::toString), state.postIds())
        // home's choice of source is home's: the mode starts on the people followed
        assertEquals(TimelineSource.Home, state.source)
        assertTrue(state.showBoosts)
        // this server narrows nothing, so an empty photos timeline would say why
        assertTrue(state.sparse)
        photos.onSource(TimelineSource.Local)
        withTimeout(10.seconds) { photos.uiState.first { it.source == TimelineSource.Local } }
        val stored = settings.settings(account.id).first()
        assertEquals(TimelineSource.Local, stored.modeSources[FeedMode.Photos.key])
        assertEquals(TimelineSource.Federated, stored.homeSource)
        // photos start as a feed, and a grid chosen instead is kept; home is always a list
        assertEquals(false, state.grid)
        photos.onGrid(true)
        withTimeout(10.seconds) { photos.uiState.first { it.grid == true } }
        assertEquals(true, modes.photosGrid.first())
        assertEquals(null, await { it.loadedOnce }.grid)
    }

    @Test
    fun `a swipe does what the settings chose`() = runBlocking {
        preferences.setSwipeTowardsEnd(SwipeAction.Reply)
        preferences.setSwipeTowardsStart(SwipeAction.None)
        val state = await { it.swipeTowardsEnd == SwipeAction.Reply }
        assertEquals(SwipeAction.None, state.swipeTowardsStart)
    }
}
