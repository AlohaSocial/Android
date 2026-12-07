// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.bluesky.Bluesky
import social.aloha.core.data.bluesky.ModerationLists
import social.aloha.core.model.BlueskyAvailability
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

private const val FEEDS = "GET /api/v1/social/bluesky/feeds"
private const val IDENTITY = "GET /api/v1/social/bluesky/identity"
private const val LISTS = "/api/v1/social/moderation_lists"

/** Social's identity answer for an account published on Bluesky. */
private const val PUBLISHED = """{"handle":"alice.cloud.example.bsky","did":"did:plc:alice","active":true,
"assigned_handle":"alice.cloud.example.bsky","publish_blocks":true}"""

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BlueskyViewModelsTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val store = ViewModelStore()
    private val asked = CopyOnWriteArrayList<String>()
    private val answers = ConcurrentHashMap<String, Pair<Int, String>>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val route = "${request.method} ${request.url.encodedPath}"
                asked += route
                val (code, body) = answers[route] ?: (200 to "[]")
                return MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json")
                    .build()
            }
        }
        start()
    }

    @After
    fun close() {
        store.clear()
        fixture.close()
        server.close()
    }

    private suspend fun reader(): String {
        val capabilities = ServerCapabilities.minimal(server.url("/").toString())
            .copy(softwareName = "nextcloud-social", softwareVersion = "0.26.230")
        val reader = fixture.signIn(server.url("/"), capabilities)
        fixture.connectNextcloud(reader.id, "Basic YWxpY2U6YXBw")
        return reader.id
    }

    private fun account(): BlueskyAccountViewModel = runBlocking {
        BlueskyAccountViewModel(reader(), fixture.accounts, Bluesky(fixture.clients)).also { store.put("a", it) }
    }

    private fun lists(): ModerationListsViewModel = runBlocking {
        ModerationListsViewModel(reader(), fixture.accounts, ModerationLists(fixture.clients))
            .also { store.put("l", it) }
    }

    private suspend fun BlueskyAccountViewModel.ready() =
        withTimeout(WAIT_MILLIS) { uiState.first { it.status != PageStatus.Loading && !it.working } }

    @Test
    fun `a server without Bluesky says so and asks nothing more`() = runBlocking {
        answers[FEEDS] = 404 to """{"error":"Bluesky is not enabled on this server"}"""
        val state = account().ready()
        assertEquals(PageStatus.Ready, state.status)
        assertEquals(BlueskyAvailability.Off, state.availability)
        assertEquals(listOf(FEEDS), asked)
    }

    @Test
    fun `an app password the server no longer takes asks for the Nextcloud connection again`() = runBlocking {
        answers[FEEDS] = 401 to "{}"
        assertEquals(PageStatus.NeedsConnection, account().ready().status)
        answers["GET $LISTS"] = 401 to "{}"
        val lists = withTimeout(WAIT_MILLIS) { lists().uiState.first { it.status != PageStatus.Loading } }
        assertEquals(PageStatus.NeedsConnection, lists.status)
    }

    @Test
    fun `an account not on Bluesky is ready to be put there`() = runBlocking {
        answers[IDENTITY] = 404 to "{}"
        val state = account().ready()
        assertEquals(PageStatus.Ready, state.status)
        assertNull(state.identity)
        assertTrue(state.webPage.endsWith("/settings"))
    }

    @Test
    fun `a handle the app password may not set opens the web settings`() = runBlocking {
        answers[IDENTITY] = 200 to PUBLISHED
        answers["POST /api/v1/social/bluesky/handle"] = 403 to """{"error":"Password confirmation required"}"""
        val viewModel = account()
        assertTrue(viewModel.ready().publishBlocks)
        viewModel.onHandle("@alice.example")
        val state = viewModel.ready()
        assertTrue(state.toWeb)
        assertNull(state.notice)
        viewModel.onWebOpened()
        assertEquals(false, viewModel.uiState.value.toWeb)
    }

    @Test
    fun `following from an account while an import runs tells so rather than failing`() = runBlocking {
        answers[IDENTITY] = 200 to PUBLISHED
        answers["POST /api/v1/social/bluesky/follow-from"] =
            422 to """{"error":"An import is already running","code":"import-in-progress"}"""
        val viewModel = account()
        viewModel.ready()
        viewModel.onFollowFrom("bob.bsky.social")
        assertEquals(BlueskyNotice.ImportRunning, viewModel.ready().notice)
    }

    @Test
    fun `a refused switch goes back and says it failed`() = runBlocking {
        answers[IDENTITY] = 200 to PUBLISHED
        answers["POST /api/v1/social/bluesky/state"] = 500 to "{}"
        val viewModel = account()
        viewModel.ready()
        viewModel.onActive(false)
        val state = viewModel.ready()
        assertEquals(BlueskyNotice.Failed, state.notice)
        assertEquals(true, state.identity?.active)
    }

    @Test
    fun `a list taken on comes first, one let go leaves, and a refusal is told in the server's words`() = runBlocking {
        answers["GET $LISTS"] = 200 to """[{"uri":"at://a/list/1","name":"Spam","kind":"mute","accounts":3}]"""
        answers["POST $LISTS"] = 200 to """{"uri":"at://b/list/2","name":"Trolls","kind":"block","accounts":1}"""
        val viewModel = lists()
        withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.status == PageStatus.Ready } }
        viewModel.onSubscribe("https://bsky.app/profile/b/lists/2", block = true)
        var state = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.lists.size == 2 && !it.working } }
        assertEquals(listOf("Trolls", "Spam"), state.lists.map { it.name })
        assertTrue(state.lists.first().block)
        answers["DELETE $LISTS"] = 200 to """[{"uri":"at://b/list/2","name":"Trolls","kind":"block"}]"""
        viewModel.onUnsubscribe("at://a/list/1")
        state = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.lists.size == 1 && !it.working } }
        assertEquals("at://b/list/2", state.lists.single().uri)
        answers["POST $LISTS"] = 422 to """{"error":"That is not a moderation list"}"""
        viewModel.onSubscribe("at://c/list/3", block = false)
        state = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.refused != null } }
        assertEquals("That is not a moderation list", state.refused)
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
