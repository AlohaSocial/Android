// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.safety

import android.app.Application
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.profile.FollowRequests
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

/** Kai and Lani wait on the first page, Mano on the second; whoever is in [refused] cannot be answered. */
private class Waiting : Dispatcher() {
    val sent = CopyOnWriteArrayList<String>()

    @Volatile var refused = emptySet<String>()

    @Volatile var broken = false

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        if (request.method != "GET") sent += path
        return when {
            broken -> json(500, "{}")

            request.method != "GET" -> {
                val id = path.substringAfter("follow_requests/").substringBefore('/')
                json(if (id in refused) 500 else 200, """{"id":"$id"}""")
            }

            request.url.queryParameter("max_id") != null -> json(200, "[${person("9", "mano")}]")

            else -> json(200, "[${person("7", "kai")},${person("8", "lani")}]").newBuilder()
                .addHeader(
                    "Link",
                    "<${request.url.newBuilder().addQueryParameter("max_id", "8").build()}>; rel=\"next\"",
                )
                .build()
        }
    }

    private fun person(id: String, name: String) = """{"id":"$id","username":"$name","acct":"$name"}"""

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build()
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FollowRequestsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Application>())
    private val answers = Waiting()
    private val server = MockWebServer().apply {
        dispatcher = answers
        start()
    }
    private val store = ViewModelStore()

    @After
    fun close() {
        store.clear()
        fixture.close()
        server.close()
    }

    private suspend fun open(): FollowRequestsViewModel {
        val reader = fixture.signIn(server.url("/"))
        return FollowRequestsViewModel(reader.id, fixture.accounts, FollowRequests(fixture.clients))
            .also { store.put("requests", it) }
    }

    private suspend fun FollowRequestsViewModel.await(done: (FollowRequestsState) -> Boolean) =
        withTimeout(5.seconds) { state.first(done) }

    private val FollowRequestsState.ids get() = waiting?.map { it.id }

    @Test
    fun `an answer goes to the server and takes the row away at once`() = runBlocking {
        val viewModel = open()
        viewModel.await { it.ids == listOf("7", "8") }
        viewModel.onAnswer("7", accept = true)
        assertEquals(listOf("8"), viewModel.state.value.ids)
        viewModel.onAnswer("8", accept = false)
        withTimeout(5.seconds) { while (answers.sent.size < 2) delay(20.milliseconds) }
        assertEquals(
            listOf("/api/v1/follow_requests/7/authorize", "/api/v1/follow_requests/8/reject"),
            answers.sent.sorted(),
        )
    }

    @Test
    fun `one answered stays gone as further pages arrive`() = runBlocking {
        val viewModel = open()
        viewModel.await { it.ids == listOf("7", "8") && !it.loading }
        viewModel.onAnswer("7", accept = true)
        viewModel.onNearEnd()
        assertEquals(listOf("8", "9"), viewModel.await { it.ids?.contains("9") == true }.ids)
        // the first page again, as the server had it before it took the answer
        viewModel.onRefresh()
        assertEquals(listOf("8"), viewModel.await { it.ids?.contains("9") == false }.ids)
    }

    @Test
    fun `an answer the server refuses comes back where it was, and says so once`() = runBlocking {
        answers.refused = setOf("7")
        val viewModel = open()
        viewModel.await { it.ids == listOf("7", "8") }
        viewModel.onAnswer("7", accept = true)
        assertEquals(listOf("7", "8"), viewModel.await { it.refused }.ids)
        viewModel.onRefusalShown()
        assertEquals(false, viewModel.state.value.refused)
    }

    @Test
    fun `a list that could not be read says so, and is read again when asked`() = runBlocking {
        answers.broken = true
        val viewModel = open()
        assertEquals(null, viewModel.await { it.failed }.ids)
        answers.broken = false
        viewModel.onRefresh()
        assertEquals(listOf("7", "8"), viewModel.await { it.waiting != null }.ids)
    }
}
