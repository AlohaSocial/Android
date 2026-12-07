// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.sync.PushSubscriptions
import social.aloha.core.data.sync.SyncSettings
import social.aloha.core.data.sync.TimelineSignals
import social.aloha.core.data.sync.UserStream
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.datastore.NotificationPreferences
import social.aloha.core.datastore.PushRefusals
import social.aloha.core.model.PollFrequency
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.streaming.StreamEvent
import social.aloha.core.network.streaming.StreamListener
import social.aloha.core.network.streaming.StreamSocket
import social.aloha.core.network.streaming.UserSockets
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.SignedInFixture

/** Answers the unread count with the next of [answers]: a count, or a 429 waiting that many seconds. */
private class Counts(private val answers: MutableList<Answer>) : Dispatcher() {
    sealed interface Answer {
        data class Count(val count: Int) : Answer

        data class Limited(val retryAfterSeconds: Int) : Answer
    }

    val asked = CopyOnWriteArrayList<String>()

    override fun dispatch(request: RecordedRequest): MockResponse {
        asked += request.url.encodedPath
        return when (val answer = answers.removeFirstOrNull() ?: Answer.Count(0)) {
            is Answer.Count -> json(200, """{"count":${answer.count}}""")

            is Answer.Limited -> MockResponse.Builder().code(429)
                .addHeader("Retry-After", answer.retryAfterSeconds.toString()).body("{}").build()
        }
    }

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build()
}

@RunWith(RobolectricTestRunner::class)
class SyncEngineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fixture = SignedInFixture(context)
    private val answers = mutableListOf<Counts.Answer>()
    private val counts = Counts(answers)
    private val server = MockWebServer().apply {
        dispatcher = counts
        start()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val preferences = AppPreferences(InMemoryDataStore(emptyPreferences()))
    private val accountSettings = AccountSettingsStore(InMemoryDataStore(emptyMap()))
    private val settings = SyncSettings(
        accountSettings,
        preferences,
        NotificationPreferences(InMemoryDataStore(emptyPreferences())),
    )
    private val signals = TimelineSignals()
    private val unread = fixture.unread
    private val push = PushSubscriptions(
        fixture.clients,
        preferences,
        accountSettings,
        PushRefusals(InMemoryDataStore(emptyPreferences())),
    )
    private val heard = CopyOnWriteArrayList<Int>()

    // a server's streaming socket, opened by hand: the test says when it opens
    @Volatile
    private var streamListener: StreamListener? = null

    private val sockets = UserSockets { _, _, listener ->
        streamListener = listener
        StreamSocket { listener.onClosed(null) }
    }

    // what the listener answers: false for one that could not finish
    @Volatile private var settles = true
    private val stream = UserStream(fixture.accounts, sockets, fixture.statuses, fixture.filters, signals)
    private val engine = SyncEngine(
        fixture.accounts,
        fixture.clients,
        settings,
        signals,
        unread,
        push,
        PushRegistrar(context, fixture.accounts, push, fixture.nextcloud),
        fixture.widgets,
        object : DeviceConditions {
            override val online = MutableStateFlow(true)
            override val metered = false
            override val powerSave = false
        },
        setOf(
            PollListener { _, count ->
                heard += count
                settles
            },
        ),
        BackgroundRefresh(context, fixture.accounts, settings, push),
        DigestScheduler(context, settings, fixture.clock),
        stream,
        scope,
        fixture.clock,
    )

    private companion object {
        // long enough for a collector to run, short enough not to slow the suite
        val QUIET = 200.milliseconds
    }

    @After
    fun close() {
        scope.cancel()
        fixture.close()
        server.close()
    }

    /**
     * Signs in and waits until the account is the active one: the pace is the active account's only once the
     * engine sees it as active, which the repository's state flow says a moment after the sign-in.
     */
    private suspend fun signInActive(): SignedInAccount {
        val account = fixture.signIn(server.url("/"))
        withTimeout(5.seconds) { fixture.accounts.activeAccount.first { it?.id == account.id } }
        return account
    }

    @Test
    fun `the unread count is kept, and listeners hear it only when it moved`() = runBlocking {
        answers += listOf(Counts.Answer.Count(3), Counts.Answer.Count(3), Counts.Answer.Count(5))
        val account = fixture.signIn(server.url("/"))
        repeat(3) { engine.poll(account, PollScope.Full) }
        assertEquals(mapOf(account.id to 5), unread.all.value)
        assertEquals(listOf(3, 5), heard)
        assertEquals(List(3) { "/api/v1/notifications/unread_count" }, counts.asked)
    }

    @Test
    fun `a Social whose v2 count ignored the marker is asked v1, a later one v2`() = runBlocking {
        fun social(version: String) = ServerCapabilities.minimal(server.url("/").toString())
            .copy(softwareName = "nextcloud-social", softwareVersion = version, groupedNotifications = true)
        engine.poll(fixture.signIn(server.url("/"), social("0.26.275"), remoteId = "6"), PollScope.Full)
        engine.poll(fixture.signIn(server.url("/"), social("0.26.276"), remoteId = "7"), PollScope.Full)
        assertEquals(listOf("/api/v1/notifications/unread_count", "/api/v2/notifications/unread_count"), counts.asked)
    }

    @Test
    fun `a listener that could not finish is told again on the next poll, even if the count stays`() = runBlocking {
        answers += listOf(Counts.Answer.Count(2), Counts.Answer.Count(2), Counts.Answer.Count(2))
        val account = fixture.signIn(server.url("/"))
        settles = false
        engine.poll(account, PollScope.Full)
        settles = true
        engine.poll(account, PollScope.Full)
        engine.poll(account, PollScope.Full)
        assertEquals(listOf(2, 2), heard)
    }

    @Test
    fun `the background refresh leaves an account asked only by hand alone`() = runBlocking {
        val account = fixture.signIn(server.url("/"))
        settings.setPollFrequency(account.id, PollFrequency.Manual)
        engine.refreshInBackground()
        assertEquals(emptyList<String>(), counts.asked)
        settings.setPollFrequency(account.id, PollFrequency.Normal)
        engine.refreshInBackground()
        assertEquals(1, counts.asked.size)
    }

    @Test
    fun `a timeline on screen is told it is due, but not by a poll that asks for notifications alone`() = runBlocking {
        val account = fixture.signIn(server.url("/"))
        val due = CopyOnWriteArrayList<String>()
        val listening = launch(start = CoroutineStart.UNDISPATCHED) { signals.timelineDue.collect { due += it } }
        engine.poll(account, PollScope.Full)
        assertNull(withTimeoutOrNull(QUIET) { while (due.isEmpty()) yield() })
        signals.noteShown(account.id, isShown = true)
        engine.poll(account, PollScope.NotificationsOnly)
        engine.refreshInBackground()
        assertNull(withTimeoutOrNull(QUIET) { while (due.isEmpty()) yield() })
        engine.poll(account, PollScope.Full)
        withTimeout(5.seconds) { while (due.isEmpty()) yield() }
        listening.cancel()
        assertEquals(listOf(account.id), due)
    }

    @Test
    fun `an active account is asked again after thirty seconds, and a manual one never on a timer`() = runBlocking {
        val account = fixture.signIn(server.url("/"))
        val started = TimeSource.Monotonic.markNow()
        engine.poll(account, PollScope.Full)
        val wait = checkNotNull(engine.waitBeforeNext(account))
        // what is left of 30 s after however long a loaded run took to get here, never 60 s or 10 min
        val taken = started.elapsedNow()
        assertTrue("$wait after $taken", wait <= 30.seconds && wait >= 30.seconds - taken - 1.seconds)
        settings.setPollFrequency(account.id, PollFrequency.Manual)
        assertNull(engine.waitBeforeNext(account))
    }

    @Test
    fun `an account its server pushes to is polled every ten minutes, as a safety net`() = runBlocking {
        val account = fixture.signIn(server.url("/"))
        preferences.setPush(account.id, active = true)
        engine.poll(account, PollScope.Full)
        val wait = checkNotNull(engine.waitBeforeNext(account))
        assertTrue("$wait", wait > 9.minutes && wait <= 10.minutes)
    }

    @Test
    fun `an open stream slows its account to a five-minute safety net, and it closes in the background`() =
        runBlocking {
            val streamed = ServerCapabilities.minimal(
                server.url("/").toString(),
            ).copy(streamingUrl = "wss://stream.test")
            val account = fixture.signIn(server.url("/"), streamed)
            engine.setForeground(true)
            withTimeout(5.seconds) { while (streamListener == null) yield() }
            checkNotNull(streamListener).onOpen()
            withTimeout(5.seconds) { while (stream.openFor.value != account.id) yield() }
            engine.poll(account, PollScope.Full)
            val wait = checkNotNull(engine.waitBeforeNext(account))
            assertTrue("$wait", wait > 4.minutes && wait <= 5.minutes)
            engine.setForeground(false)
            withTimeout(5.seconds) { while (stream.openFor.value != null) yield() }
        }

    @Test
    fun `a notification on the stream asks for the count at once`() = runBlocking {
        val streamed = ServerCapabilities.minimal(server.url("/").toString()).copy(streamingUrl = "wss://stream.test")
        fixture.signIn(server.url("/"), streamed)
        engine.setForeground(true)
        withTimeout(5.seconds) { while (streamListener == null || server.requestCount == 0) yield() }
        checkNotNull(streamListener).onOpen()
        // the timed polls are minutes away now: a request is the stream's doing
        delay(QUIET)
        val before = server.requestCount
        checkNotNull(streamListener).onEvent(StreamEvent.Notified)
        withTimeout(5.seconds) { while (server.requestCount == before) yield() }
    }

    @Test
    fun `a 429 with Retry-After waits it out`() = runBlocking {
        answers += Counts.Answer.Limited(retryAfterSeconds = 120)
        val account = signInActive()
        assertNull(engine.poll(account, PollScope.Full))
        val held = checkNotNull(engine.waitBeforeNext(account))
        assertTrue("$held", held > 100.seconds && held <= 2.minutes)
    }

    @Test
    fun `a 429 without Retry-After halves the pace`() = runBlocking {
        val account = signInActive()
        engine.poll(account, PollScope.Full)
        engine.failed(account.id, ApiError.RateLimited(retryAfter = null))
        val slowed = checkNotNull(engine.waitBeforeNext(account))
        assertTrue("$slowed", slowed > 45.seconds && slowed <= 60.seconds)
    }

    @Test
    fun `an account that needs a new sign-in is not asked at all`() = runBlocking {
        val account = fixture.signIn(server.url("/"))
        fixture.accounts.markNeedsReauth(account.id)
        assertNull(engine.poll(checkNotNull(fixture.accounts.byId(account.id)), PollScope.Full))
        engine.refreshInBackground()
        assertEquals(emptyList<String>(), counts.asked)
    }
}
