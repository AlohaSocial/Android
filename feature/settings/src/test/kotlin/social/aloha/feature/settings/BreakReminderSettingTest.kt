// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import social.aloha.core.data.wellbeing.BreakReminderSetting
import social.aloha.core.datastore.AccountSettings
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BreakReminderSettingTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val store = ViewModelStore()

    @Volatile private var refuse = false

    @Volatile private var kept = 45

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.url.encodedPath.endsWith("/preferences") ->
                    json(200, """{"wellbeing:break_reminder_minutes":$kept}""")

                refuse -> json(422, """{"error":"no"}""")

                else -> {
                    kept = Regex("\\d+").find(request.body?.utf8().orEmpty())?.value?.toInt() ?: kept
                    json(200, """{"minutes":$kept}""")
                }
            }
        }
        start()
    }

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build()

    @After
    fun close() {
        store.clear()
        fixture.close()
        server.close()
    }

    private val settings = AccountSettingsStore(InMemoryDataStore(emptyMap<String, AccountSettings>()))
    private val setting = BreakReminderSetting(fixture.clients, settings)
    private var readerId = ""

    private fun open(): BreakReminderSettingViewModel = runBlocking {
        val base = server.url("/")
        readerId = fixture.signIn(
            base,
            ServerCapabilities.minimal(base.toString()).copy(softwareName = "nextcloud-social"),
        ).id
        BreakReminderSettingViewModel(fixture.accounts, setting).also { store.put("break-reminder", it) }
    }

    @Test
    fun `the usual lengths are offered in order, and one set elsewhere joins them in its place`() {
        assertEquals(listOf(0, 15, 30, 45, 60, 90, 120), breakReminderChoices(30))
        assertEquals(listOf(0, 15, 20, 30, 45, 60, 90, 120), breakReminderChoices(20))
        assertEquals(listOf(0, 15, 30, 45, 60, 90, 120, 240), breakReminderChoices(240))
    }

    @Test
    fun `the server's length shows, and a choice it takes stays`() = runBlocking {
        val viewModel = open()
        val watching = launch(Dispatchers.Unconfined) { viewModel.state.collect {} }
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.minutes == 45 } }
        viewModel.choose(90)
        // the state is combined from several flows, so it is waited for rather than read at once: a slow
        // runner had not combined the optimistic 90 yet when the next line ran
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.minutes == 90 } }
        // the optimistic 90 and the kept 90 are the same state, so this waits on the server rather than a change
        withTimeout(WAIT_MILLIS) { while (kept != 90) delay(10) }
        withTimeout(WAIT_MILLIS) { setting.minutes(readerId).first { it == 90 } }
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it == BreakReminderState(minutes = 90, failed = false) } }
        watching.cancel()
    }

    @Test
    fun `a choice the server refuses shows at once, then goes back with a word`() = runBlocking {
        val viewModel = open()
        val watching = launch(Dispatchers.Unconfined) { viewModel.state.collect {} }
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it.minutes == 45 } }
        refuse = true
        viewModel.choose(15)
        assertEquals(15, viewModel.state.value.minutes)
        val after = withTimeout(WAIT_MILLIS) { viewModel.state.first { it.failed } }
        assertEquals(45, after.minutes)
        watching.cancel()
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
