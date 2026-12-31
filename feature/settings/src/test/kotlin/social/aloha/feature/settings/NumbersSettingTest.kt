// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.ServerCounts
import social.aloha.core.datastore.AccountSettings
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.FocusPreferences
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class NumbersSettingTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val store = ViewModelStore()
    private val scope = CoroutineScope(Job() + Dispatchers.IO)
    private val server = MockWebServer().apply { start() }
    private val device = InMemoryDataStore(emptyPreferences())
    private val counts = ServerCounts(
        fixture.accounts,
        fixture.clients,
        ReadingPreferences(device),
        AccountSettingsStore(InMemoryDataStore(emptyMap<String, AccountSettings>())),
        FocusPreferences(device),
        scope,
    )

    @After
    fun close() {
        store.clear()
        scope.cancel()
        fixture.close()
        server.close()
    }

    private suspend fun signIn(remoteId: String) {
        val base = server.url("/")
        val capabilities = ServerCapabilities.minimal(base.toString()).copy(softwareName = "nextcloud-social")
        val account = fixture.signIn(base, capabilities, remoteId)
        withTimeout(WAIT_MILLIS) { fixture.accounts.activeAccount.first { it?.id == account.id } }
    }

    private fun answer(code: Int, body: String) = server.enqueue(
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build(),
    )

    @Test
    fun `the switch names its account only among several, and says when the server refused it`() = runBlocking {
        signIn("6")
        val viewModel = NumbersSettingViewModel(fixture.accounts, counts).also { store.put("numbers", it) }
        val watching = launch(Dispatchers.Unconfined) { viewModel.state.collect {} }
        answer(200, """{"hide":false}""")
        viewModel.choose(true)
        assertNull(withTimeout(WAIT_MILLIS) { viewModel.state.first { it.shown } }.account)

        signIn("7")
        val other = withTimeout(WAIT_MILLIS) { viewModel.state.first { it.account != null } }
        assertEquals(fixture.accounts.activeAccount.value?.qualifiedHandle, other.account)
        answer(422, """{"error":"no"}""")
        viewModel.choose(true)
        assertFalse(withTimeout(WAIT_MILLIS) { viewModel.state.first { it.failed && !it.shown } }.shown)
        watching.cancel()
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
