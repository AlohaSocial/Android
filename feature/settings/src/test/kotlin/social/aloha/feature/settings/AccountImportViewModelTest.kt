// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.io.File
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.nextcloud.AccountImports
import social.aloha.core.model.MigrationListKind
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

private const val DONE = """{"imports": [{"id": 4, "kind": "follows", "status": "done", "total": 3, "done": 3}]}"""

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AccountImportViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fixture = SignedInFixture(context)
    private val store = ViewModelStore()
    private val asked = CopyOnWriteArrayList<String>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += "${request.method} ${request.url.encodedPath}"
                val response = when {
                    request.method == "GET" -> MockResponse.Builder().body(DONE)

                    request.method == "DELETE" -> MockResponse.Builder().body("""{"imports": []}""")

                    request.url.encodedPath.endsWith("/bookmarks") -> MockResponse.Builder().code(409)
                        .body("""{"error": "an import of this kind is already running", "code": "import-running"}""")

                    else -> MockResponse.Builder().code(413)
                        .body("""{"error": "too large", "code": "file-too-large"}""")
                }
                return response.addHeader("content-type", "application/json").build()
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

    private fun open(): AccountImportViewModel = runBlocking {
        val capabilities = ServerCapabilities.minimal(server.url("/").toString())
            .copy(softwareName = "nextcloud-social", softwareVersion = "0.26.220")
        val reader = fixture.signIn(server.url("/"), capabilities)
        AccountImportViewModel(reader.id, fixture.accounts, AccountImports(fixture.clients), context)
            .also { store.put("imports", it) }
    }

    private fun csv(): String =
        Uri.fromFile(File.createTempFile("list", ".csv").apply { writeText("a@b.example\n") }).toString()

    @Test
    fun `the imports are listed, and a finished one dismissed leaves the list`() = runBlocking {
        val viewModel = open()
        val state = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.status == PageStatus.Ready } }
        assertEquals(listOf("4"), state.jobs.map { it.id })
        viewModel.onDismiss("4")
        withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.jobs.isEmpty() } }
        assertEquals("DELETE /api/v1/migration/imports/4", asked.last())
    }

    @Test
    fun `a refused upload says why`() = runBlocking {
        val viewModel = open()
        withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.status == PageStatus.Ready } }
        viewModel.onImport(MigrationListKind.Bookmarks, csv())
        val running = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.notice != null } }
        assertEquals(ImportNotice.AlreadyRunning, running.notice)
        viewModel.onNoticeShown()
        viewModel.onImport(MigrationListKind.DomainBlocks, csv())
        val large = withTimeout(WAIT_MILLIS) { viewModel.uiState.first { it.notice != null } }
        assertEquals(ImportNotice.TooLarge, large.notice)
        assertEquals("POST /api/v1/migration/domain_blocks", asked.last())
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
