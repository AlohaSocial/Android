// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.moderation

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.atomic.AtomicInteger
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.moderation.ServerRules
import social.aloha.core.model.ServerRuleList
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

/** Blocked servers that gain one between the first read and the next; removing one is refused. */
private class Blocks : Dispatcher() {
    private val reads = AtomicInteger()

    override fun dispatch(request: RecordedRequest): MockResponse = when {
        request.method == "DELETE" -> MockResponse.Builder().code(500).body("{}").build()

        request.url.encodedPath == "/api/v1/admin/domain_blocks" -> {
            val ids = if (reads.getAndIncrement() == 0) listOf("1", "2") else listOf("1", "2", "3")
            val body = ids.joinToString(",", "[", "]") { """{"id":"$it","domain":"d$it.example"}""" }
            MockResponse.Builder().code(200).body(body).addHeader("content-type", "application/json").build()
        }

        else -> MockResponse.Builder().code(404).body("{}").build()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ServerRulesViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val server = MockWebServer()
    private val store = ViewModelStore()

    @After
    fun close() {
        store.clear()
        fixture.close()
        server.close()
    }

    @Test
    fun `a refused removal reads the list again, keeping what was added meanwhile`() = runBlocking {
        server.dispatcher = Blocks()
        server.start()
        val reader = fixture.signIn(server.url("/"))
        val viewModel = ServerRulesViewModel(
            reader.id,
            listOf(ServerRuleList.DomainBlocks),
            fixture.accounts,
            ServerRules(fixture.clients),
        ).also { store.put("rules", it) }
        val loaded = withTimeout(WAIT_MILLIS) { viewModel.state.first { ServerRuleList.DomainBlocks in it.rules } }

        viewModel.remove(ServerRuleList.DomainBlocks, checkNotNull(loaded.rules[ServerRuleList.DomainBlocks]).first())

        val after = withTimeout(WAIT_MILLIS) {
            viewModel.state.first { it.refused && it.rules[ServerRuleList.DomainBlocks]?.size == 3 }
        }
        assertEquals(listOf("1", "2", "3"), after.rules[ServerRuleList.DomainBlocks]?.map { it.id })
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
