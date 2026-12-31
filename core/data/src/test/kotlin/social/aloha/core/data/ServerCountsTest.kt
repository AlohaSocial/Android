// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.datastore.AccountSettings
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.FocusPreferences
import social.aloha.core.datastore.NotificationPreferences
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.SignedInAccount
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
class ServerCountsTest {
    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val social = MockWebServer().apply { start() }
    private val mastodon = MockWebServer().apply { start() }
    private val device = InMemoryDataStore(emptyPreferences())
    private val reading = ReadingPreferences(device)
    private val focusPreferences = FocusPreferences(device)
    private val focus = FocusMode(reading, NotificationPreferences(device), focusPreferences)
    private val stored = FailingOnce(InMemoryDataStore(emptyMap<String, AccountSettings>()))
    private val settings = AccountSettingsStore(stored)
    private val scope = CoroutineScope(Job() + Dispatchers.IO)
    private val online = MutableStateFlow(true)
    private val counts = ServerCounts(fixture.accounts, fixture.clients, reading, settings, focusPreferences, scope)

    @After
    fun close() {
        scope.cancel()
        fixture.close()
        social.close()
        mastodon.close()
    }

    private fun answer(code: Int, body: String = "{}") = social.enqueue(
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build(),
    )

    private suspend fun aloha(remoteId: String = "6"): SignedInAccount {
        val base = social.url("/")
        val capabilities = ServerCapabilities.minimal(base.toString()).copy(softwareName = "nextcloud-social")
        return inUse(fixture.signIn(base, capabilities, remoteId))
    }

    private suspend fun elsewhere(): SignedInAccount = inUse(fixture.signIn(mastodon.url("/"), remoteId = "7"))

    /** [account] once it is the account in use, which the stored list says a moment after sign-in. */
    private suspend fun inUse(account: SignedInAccount): SignedInAccount = withTimeout(10.seconds) {
        fixture.accounts.activeOnceRead.first { it?.id == account.id }
        account
    }

    private fun requests(): List<RecordedRequest> = List(social.requestCount) { social.takeRequest() }

    private suspend fun awaitShown(shown: Boolean) = withTimeout(10.seconds) { counts.shown.first { it == shown } }

    @Test
    fun `signing in reads the server's setting and never writes it`() = runBlocking<Unit> {
        answer(200, """{"hide":false}""")
        counts.start(online)
        aloha()
        awaitShown(true)
        // the new account and its coming into use can each ask
        val asked = requests().map { "${it.method} ${it.url.encodedPath}" }
        assertEquals(listOf("GET /api/v1/social/counts"), asked.distinct())
    }

    @Test
    fun `the numbers are hidden until the server says otherwise, and a failed read keeps what was known`() =
        runBlocking<Unit> {
            aloha()
            answer(500)
            counts.refresh()
            assertFalse(counts.shown.first())
            answer(200, """{"hide":false}""")
            counts.refresh()
            assertTrue(counts.shown.first())
            answer(500)
            counts.refresh()
            answer(200, "{}")
            counts.refresh()
            assertTrue(counts.shown.first())
            answer(200, """{"hide":true}""")
            counts.refresh()
            assertFalse(counts.shown.first())
            assertEquals(listOf("GET"), requests().map { it.method }.distinct())
        }

    @Test
    fun `values stored without the person's choice are never written`() = runBlocking<Unit> {
        val account = aloha()
        // what earlier versions stored: the device's switch, and what each server was last told
        device.edit { it[booleanPreferencesKey("reading_show_counts")] = true }
        settings.update(account.id) { it.copy(countsHidden = false) }
        reading.setStyle(reading.style.first().copy(compact = true))
        answer(200, """{"hide":true}""")
        counts.refresh()
        assertFalse(counts.shown.first())
        assertEquals(listOf("GET"), requests().map { it.method })
    }

    @Test
    fun `the switch is written to its own account's server, and each account keeps its own`() = runBlocking<Unit> {
        val other = aloha("8")
        val account = aloha()
        answer(200, """{"hide":false}""")
        assertTrue(counts.choose(account, show = true))
        val sent = social.takeRequest()
        assertEquals("PATCH", sent.method)
        assertEquals("hide=0", sent.body?.utf8())
        assertEquals(1, social.requestCount)
        assertTrue(counts.shown.first())
        assertNull(settings.settings(account.id).first().countsToSend)
        assertFalse(counts.chosen(other).first())
    }

    @Test
    fun `a choice made offline shows at once and is sent once a network is back`() = runBlocking<Unit> {
        val account = aloha()
        online.value = false
        counts.start(online)
        answer(503)
        assertTrue(counts.choose(account, show = true))
        assertTrue(counts.shown.first())
        assertEquals("PATCH", social.takeRequest(10, TimeUnit.SECONDS)?.method)

        answer(200, """{"hide":false}""")
        online.value = true
        val again = social.takeRequest(10, TimeUnit.SECONDS)
        assertEquals("PATCH", again?.method)
        assertEquals("hide=0", again?.body?.utf8())
        withTimeout(10.seconds) { settings.settings(account.id).first { it.countsToSend == null } }
        assertTrue(counts.shown.first())
    }

    @Test
    fun `a choice waiting to be sent is not undone by what the server said before it`() = runBlocking<Unit> {
        val account = aloha()
        settings.update(account.id) { it.copy(countsHidden = true, countsToSend = false) }
        answer(500)
        counts.refresh()
        assertTrue(counts.shown.first())
        assertEquals(listOf("PATCH"), requests().map { it.method })
    }

    @Test
    fun `a choice the server refuses goes back to what the server last said`() = runBlocking<Unit> {
        val account = aloha()
        answer(422, """{"error":"no"}""")
        assertFalse(counts.choose(account, show = true))
        assertFalse(counts.shown.first())
        assertNull(settings.settings(account.id).first().countsToSend)
    }

    @Test
    fun `an Aloha Social without the setting leaves the choice on this device`() = runBlocking<Unit> {
        val account = aloha()
        answer(404)
        assertTrue(counts.choose(account, show = true))
        assertTrue(counts.shown.first())
        assertNull(settings.settings(account.id).first().countsToSend)
    }

    @Test
    fun `focus mode hides the numbers here and tells no server`() = runBlocking<Unit> {
        val account = aloha()
        settings.update(account.id) { it.copy(countsHidden = false) }
        focus.set(true)
        assertFalse(counts.shown.first())
        answer(200, """{"hide":false}""")
        counts.refresh()
        assertFalse(counts.shown.first())
        focus.set(false)
        assertTrue(counts.shown.first())
        assertEquals(listOf("GET"), requests().map { it.method })
    }

    @Test
    fun `the numbers turned on in Reading while focus is on show at once and stay`() = runBlocking<Unit> {
        val account = aloha()
        focus.set(true)
        answer(200, """{"hide":false}""")
        counts.choose(account, show = true)
        assertTrue(counts.shown.first())
        focus.set(false)
        assertTrue(counts.shown.first())
    }

    @Test
    fun `another server is never asked, hides the numbers until the person chooses and keeps the choice here`() =
        runBlocking<Unit> {
            val account = elsewhere()
            counts.refresh()
            assertFalse(counts.shown.first())
            // the device's switch as an earlier version stored it
            reading.showCountsOnDevice()
            assertTrue(counts.shown.first())
            assertTrue(counts.choose(account, show = false))
            assertFalse(counts.shown.first())
            assertEquals(0, mastodon.requestCount)
        }

    @Test
    fun `storage that fails once does not stop the setting being read`() = runBlocking<Unit> {
        stored.failing = true
        answer(200, """{"hide":false}""")
        answer(200, """{"hide":false}""")
        counts.start(online)
        aloha()
        awaitShown(true)
    }
}

/** Stores in memory, but throws an [IOException] on the first write once [failing] is set. */
private class FailingOnce<T>(private val inner: InMemoryDataStore<T>) : DataStore<T> by inner {
    @Volatile var failing = false

    override suspend fun updateData(transform: suspend (t: T) -> T): T {
        if (failing) {
            failing = false
            throw IOException("disk full")
        }
        return inner.updateData(transform)
    }
}
