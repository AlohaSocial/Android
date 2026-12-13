// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import social.aloha.core.data.server.ServerSwitches
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class OnServerBackupTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val store = ViewModelStore()
    private val asked = CopyOnWriteArrayList<String>()
    private var offered = true
    private var refuseChanges = false
    private var enabled = false

    /** How many more answers say a backup is running. */
    private val runningFor = AtomicInteger(0)

    /** How many more asks for the state fail while a backup is running. */
    private val failedPolls = AtomicInteger(0)

    /** How many more first asks for the state fail. */
    private val failedLoads = AtomicInteger(0)

    /** Whether the next change is answered late. */
    private val slowNextChange = AtomicBoolean(false)

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                asked += "${request.method} $path"
                val backup = offered && (path.endsWith("/social/backup") || path.endsWith("/social/backup/run"))
                return when {
                    !backup -> MockResponse.Builder().code(404).body("{}").build()

                    request.method != "GET" && refuseChanges -> MockResponse.Builder().code(500).body("{}").build()

                    request.method == "GET" && runningFor.get() == 0 && failedLoads.getAndDecrement() > 0 ->
                        MockResponse.Builder().code(500).body("{}").build()

                    request.method == "GET" && runningFor.get() > 0 && failedPolls.getAndDecrement() > 0 ->
                        MockResponse.Builder().code(500).body("{}").build()

                    else -> answer(request)
                }
            }
        }
        start()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        if (request.method == "PATCH") enabled = request.body?.utf8().orEmpty().contains("enabled=1")
        if (request.method == "POST") runningFor.set(2)
        val running = runningFor.getAndUpdate { maxOf(it - 1, 0) } > 0
        return MockResponse.Builder()
            .body(
                """{"enabled": $enabled, "frequency": "weekly", "folder": "Aloha Social Backup", "keep": 4,
                "last_backup_at": null, "last_error": null, "next_backup_at": null, "running": $running}""",
            )
            .addHeader("content-type", "application/json")
            .apply {
                if (request.method == "PATCH" && slowNextChange.getAndSet(false)) headersDelay(SLOW, MILLISECONDS)
            }
            .build()
    }

    @After
    fun close() {
        store.clear()
        fixture.close()
        server.close()
    }

    private fun open(): OnServerViewModel = runBlocking {
        val capabilities = ServerCapabilities.minimal(server.url("/").toString())
            .copy(softwareName = "nextcloud-social", softwareVersion = "0.26.302")
        fixture.signIn(server.url("/"), capabilities)
        OnServerViewModel(fixture.accounts, ServerSwitches(fixture.clients))
            .also {
                it.backupPollMillis = 10
                store.put("on-server", it)
            }
    }

    @Test
    fun `a server without the backup routes shows no backup rows`() = runBlocking {
        offered = false
        val viewModel = open()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.social == true } }
        withTimeout(WAIT_MILLIS) { while (asked.none { it.endsWith("/social/backup") }) delay(10) }
        assertNull(viewModel.state.value.backup)
    }

    @Test
    fun `a failed first ask for the backup state is tried again`() = runBlocking {
        failedLoads.set(2)
        val viewModel = open()
        val shown = withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup != null } }
        assertFalse(shown.failed)
        assertTrue(failedLoads.get() < 0)
    }

    @Test
    fun `turning backups on shows what the server holds, and a refused change says so`() = runBlocking {
        val viewModel = open()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup != null } }
        viewModel.onBackup(true)
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup?.enabled == true } }
        assertTrue("PATCH /api/v1/social/backup" in asked.map { it.substringAfter("index.php/apps/social/") })
        refuseChanges = true
        viewModel.onBackup(false)
        val failed = withTimeout(WAIT_MILLIS) { viewModel.state.first { it.failed } }
        assertEquals(true, failed.backup?.enabled)
    }

    @Test
    fun `a backup started now is asked after until it is done`() = runBlocking {
        val viewModel = open()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup != null } }
        viewModel.onRunBackup()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup?.running == true } }
        val done = withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup?.running == false } }
        assertFalse(done.failed)
        assertTrue(asked.count { it.endsWith("/social/backup") && it.startsWith("GET") } >= 2)
    }

    @Test
    fun `a slower earlier change does not undo a later one`() = runBlocking {
        val viewModel = open()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup != null } }
        slowNextChange.set(true)
        viewModel.onBackup(true)
        withTimeout(WAIT_MILLIS) { while (asked.count { it.startsWith("PATCH") } < 1) delay(10) }
        viewModel.onBackup(false)
        withTimeout(WAIT_MILLIS) { while (asked.count { it.startsWith("PATCH") } < 2) delay(10) }
        Thread.sleep(SLOW * 2)
        assertEquals(false, viewModel.state.value.backup?.enabled)
    }

    @Test
    fun `a failed ask while a backup runs is tried again until it is done`() = runBlocking {
        val viewModel = open()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup != null } }
        failedPolls.set(1)
        viewModel.onRunBackup()
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup?.running == true } }
        val done = withTimeout(WAIT_MILLIS) { viewModel.state.first { it.backup?.running == false } }
        assertFalse(done.failed)
        assertTrue(failedPolls.get() < 0)
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
        const val SLOW = 400L
    }
}
