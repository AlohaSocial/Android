// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.audio

import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.AllAccounts
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.NewAccount
import social.aloha.core.data.timeline.ModeFeeds
import social.aloha.core.data.timeline.ModeSources
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.data.timeline.TimelineRepository
import social.aloha.core.database.AccountsDatabase
import social.aloha.core.database.CacheDatabase
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.AccountViewPreferences
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.datastore.TokenVault
import social.aloha.core.model.AccessToken
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.network.RateLimiter
import social.aloha.core.testing.FakeSecretCipher
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.MockCredentials
import social.aloha.core.testing.NumberedTimeline
import social.aloha.core.ui.isElsewhere

// the ViewModel's scope is the main dispatcher, which a JVM test replaces
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MergedAudioTest {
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

    // the first account's post n has a sound and came at minute n; the second sees the first's even ones too
    // and has odd ones of its own at the same minutes
    private val first = NumberedTimeline().apply {
        newest = 100
        fields = { stamped("https://other.social/$it", it) }
        media = { listOf(sound(it)) }
    }
    private val second = NumberedTimeline().apply {
        newest = 100
        fields = { stamped(if (it % 2 == 0) "https://other.social/$it" else "https://second.social/$it", it) }
        media = { listOf(sound(it)) }
    }
    private val firstServer = MockWebServer().apply { dispatcher = first }
    private val secondServer = MockWebServer().apply { dispatcher = second }
    private lateinit var viewModel: AudioViewModel
    private lateinit var secondPrefix: String

    private fun stamped(uri: String, minute: Int) = mapOf(
        "uri" to JsonPrimitive(uri),
        "created_at" to JsonPrimitive(NOON.plusSeconds(minute * 60L).toString()),
    )

    private fun sound(id: Int) = JsonObject(
        mapOf(
            "id" to JsonPrimitive("a$id"),
            "type" to JsonPrimitive("audio"),
            "url" to JsonPrimitive("https://media.example/$id.mp3"),
        ),
    )

    @Before
    fun create() = runBlocking {
        firstServer.start()
        secondServer.start()
        signIn(firstServer, "6")
        // accounts are in the order they were added, which a shared millisecond leaves open
        delay(ADDED_APART_MILLIS)
        signIn(secondServer, "7")
        secondPrefix = "remote:${secondServer.url("/").host}:"
        val allAccounts = AllAccounts(accounts, AccountViewPreferences(InMemoryDataStore(emptyPreferences())))
        val modes = ModeSources(accounts, AccountSettingsStore(InMemoryDataStore(emptyMap())), allAccounts)
        val statuses = StatusRepository(cache.statusDao(), clock)
        val timelines = TimelineRepository(cache.timelineDao(), statuses, clients, accounts, clock, Dispatchers.IO)
        viewModel = main.keep(
            AudioViewModel(
                together = true,
                ModeFeeds(timelines, modes, clock),
                modes,
                AudioPlayback(context, accounts, scope),
            ),
        )
    }

    private suspend fun signIn(server: MockWebServer, remoteId: String) {
        val apiBase = server.url("/")
        accounts.signedIn(
            NewAccount(
                apiBase.host,
                remoteId,
                "alice$remoteId",
                "Alice",
                null,
                null,
                ServerCapabilities.minimal(apiBase.toString()),
                profilePending = false,
            ),
            AccessToken(MockCredentials.ACCESS_TOKEN, ""),
        )
    }

    @After
    fun close() {
        main.clear()
        scope.cancel()
        accountsDb.close()
        cache.close()
        firstServer.close()
        secondServer.close()
    }

    private suspend fun loaded(more: Int = 0): AudioUiState = withTimeout(10.seconds) {
        viewModel.uiState.first { state ->
            state.loadedOnce && state.posts.size > more &&
                state.posts.map { isElsewhere(it.statusId) }.toSet().size == 2
        }
    }

    /** The post number each sound shows, the second's own marked as such. */
    private fun AudioUiState.numbers() = posts.map { it.statusId.replace(secondPrefix, "second-") }

    @Test
    fun `every account's sounds show newest first, a shared one once, the second's own under its server's name`() =
        runBlocking {
            val state = loaded()
            val numbers = state.numbers()
            val expected = (100 downTo 1).flatMap { if (it % 2 == 0) listOf("$it") else listOf("$it", "second-$it") }
            assertEquals(expected.take(numbers.size), numbers)
            val held = state.posts.first { it.statusId == "${secondPrefix}99" }
            assertEquals(listOf("https://media.example/99.mp3", "1"), listOf(held.url, "${held.seenBy.size}"))
            assertTrue(held.link != null)
            assertEquals(2, state.posts.first { it.statusId == "100" }.seenBy.size)
            assertTrue(state.sources.size <= 1)
        }

    @Test
    fun `scrolling on adds the next page below, leaving every sound above where it was`() = runBlocking {
        val before = loaded().numbers()
        withTimeout(10.seconds) {
            while (viewModel.uiState.value.posts.size <= before.size) {
                viewModel.onNearEnd()
                delay(NEAR_END_AGAIN_MILLIS)
            }
        }
        val after = loaded(more = before.size).numbers()
        assertEquals(before, after.take(before.size))
        assertEquals(after, after.distinct())
    }

    private companion object {
        const val ADDED_APART_MILLIS = 5L
        const val NEAR_END_AGAIN_MILLIS = 50L
        val NOON: Instant = Instant.parse("2026-10-11T12:00:00Z")
    }
}
