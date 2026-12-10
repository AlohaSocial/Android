// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.nextcloud.AccountMove
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

private const val INSPECTED = """{"account": {"acct": "ada@old.example", "name": "Ada",
"following": {"total": 12, "readable": true}, "posts": {"total": 40, "readable": false}, "finishable": false}}"""

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MoveAccountViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val store = ViewModelStore()
    private val asked = CopyOnWriteArrayList<String>()

    @Volatile private var aliasesFail = false
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                asked += "${request.method} $path ${request.headers["Authorization"].orEmpty().substringBefore(' ')}"
                if (aliasesFail && path.endsWith("/aliases")) return MockResponse.Builder().code(500).body("{}").build()
                val body = when {
                    path.endsWith("/move") -> """{"moved_to": "", "moved_at": null, "can_move_at": 0}"""
                    path.endsWith("/announcement") -> """{"handle": "@alice@here.example", "url": "u", "text": "t"}"""
                    path.endsWith("/aliases") -> """{"aliases": ["https://old.example/users/ada"]}"""
                    path.endsWith("/inspect") -> INSPECTED
                    else -> """{"import": {"id": 9, "kind": "move_in", "status": "queued"}}"""
                }
                return MockResponse.Builder().body(body).addHeader("content-type", "application/json").build()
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

    private fun open(connected: Boolean): MoveAccountViewModel = runBlocking {
        val capabilities = ServerCapabilities.minimal(server.url("/").toString())
            .copy(softwareName = "nextcloud-social", softwareVersion = "0.26.220")
        val reader = fixture.signIn(server.url("/"), capabilities)
        if (connected) fixture.connectNextcloud(reader.id, "Basic YWxpY2U6YXBw")
        MoveAccountViewModel(reader.id, fixture.accounts, AccountMove(fixture.clients))
            .also { store.put("move", it) }
    }

    @Test
    fun `aliases that could not be read are unknown, not none`() = runBlocking {
        aliasesFail = true
        val state =
            withTimeout(WAIT_MILLIS) { open(connected = true).uiState.first { it.status == PageStatus.Ready } }
        assertNull(state.aliases)
    }

    @Test
    fun `without the Nextcloud connection the page asks for it`() = runBlocking {
        val state =
            withTimeout(WAIT_MILLIS) { open(connected = false).uiState.first { it.status != PageStatus.Loading } }
        assertEquals(PageStatus.NeedsConnection, state.status)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `an account looked up shows what can be copied, and moving here is queued`() = runBlocking {
        val viewModel = open(connected = true)
        val state = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.status == PageStatus.Ready } }
        assertFalse(state.move.moved)
        assertEquals("@alice@here.example", state.handle)
        assertEquals(listOf("https://old.example/users/ada"), state.aliases)
        assertTrue(state.webPage.endsWith("/migration"))
        viewModel.onLookUp(" ada@old.example ")
        val found = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.candidate != null && !it.busy } }
        assertTrue(checkNotNull(found.candidate).following.readable)
        assertFalse(checkNotNull(found.candidate).posts.readable)
        viewModel.onMoveIn(follows = true, posts = false)
        val queued = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.notice != null } }
        assertEquals(MoveNotice.Queued, queued.notice)
        assertTrue(asked.any { it.startsWith("POST /api/v1/migration/move-in Basic") })
        assertTrue(asked.any { it.startsWith("GET /api/v1/migration/aliases Basic") })
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
