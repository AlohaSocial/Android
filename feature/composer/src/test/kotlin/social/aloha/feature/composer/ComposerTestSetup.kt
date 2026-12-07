// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import java.net.URLDecoder
import java.time.Clock
import java.util.Optional
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.NewAccount
import social.aloha.core.data.RemoteLookup
import social.aloha.core.data.compose.ComposeRepository
import social.aloha.core.data.compose.MediaRepository
import social.aloha.core.data.compose.Outbox
import social.aloha.core.data.compose.PostSender
import social.aloha.core.data.compose.ScheduledPosts
import social.aloha.core.data.compose.SyncedDrafts
import social.aloha.core.data.stories.Stories
import social.aloha.core.data.timeline.StatusInteractions
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.data.timeline.TimelineRepository
import social.aloha.core.database.AccountsDatabase
import social.aloha.core.database.CacheDatabase
import social.aloha.core.database.OutboxDatabase
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.datastore.IntelligencePreferences
import social.aloha.core.datastore.TokenVault
import social.aloha.core.datastore.VaultKey
import social.aloha.core.intelligence.Intelligence
import social.aloha.core.model.AccessToken
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.ServerLimits
import social.aloha.core.model.Writing
import social.aloha.core.navigation.ComposerKey
import social.aloha.core.network.RateLimiter
import social.aloha.core.sync.MediaUploads
import social.aloha.core.sync.PollCountdown
import social.aloha.core.sync.PostQueue
import social.aloha.core.testing.FakeSecretCipher
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.MockCredentials
import social.aloha.core.testing.NumberedTimeline

/** What [Posts] answers for a post a review rule holds: a 422 with `held_for_review`, as Social does. */
internal const val HELD = -422

private const val HELD_BODY = """{"error":"This post is waiting for a moderator to look at it.",""" +
    """"held_for_review":true,"reason":"first_post",""" +
    """"held_post":{"id":"7","reason":"first_post","text":"Hi","media_count":0}}"""

/**
 * A server that takes posts as a script says: each `POST /statuses` answers with the next outcome
 * (a status numbered in order, a 500, a 422, or a hold for review on [HELD], which a scheduled post
 * gets too), and remembers what was sent and under which key.
 * An idempotency key it has seen answers with the post it made then, as Aloha Social does.
 */
internal class Posts(private val script: MutableList<Int>) : Dispatcher() {
    val sent = CopyOnWriteArrayList<Pair<String?, Map<String, String>>>()

    /** The edits sent, as the JSON they are. */
    val edits = CopyOnWriteArrayList<JsonObject>()
    val stories = CopyOnWriteArrayList<Map<String, String>>()
    val deleted = CopyOnWriteArrayList<String>()
    private val made = HashMap<String, String>()
    private var next = 0
    private val template = JsonObject(NumberedTimeline.homeTemplate() + ("reblog" to JsonNull))

    fun status(id: String, visibility: String = "public", mentions: List<Pair<String, String>> = emptyList()) =
        JsonObject(
            template + ("id" to JsonPrimitive(id)) + ("visibility" to JsonPrimitive(visibility)) +
                ("mentions" to JsonArray(mentions.map { (mid, acct) -> mention(mid, acct) })),
        )

    /**
     * The id the reader's own post serves its picture by; empty as Aloha Social 0.26.279 to 0.26.298
     * left it after an edit.
     */
    @Volatile var pictureId = "m1"

    /** The event the reader's own post is, as Aloha Social 0.26.279 renders one; null for none. */
    @Volatile var event: JsonObject? = null

    /** The reader's own post [id], with a described picture, and its source [text] as a delete answers. */
    fun own(id: String, text: String?): JsonObject {
        val picture = JsonObject(
            mapOf(
                "id" to JsonPrimitive(pictureId),
                "type" to JsonPrimitive("image"),
                "url" to JsonPrimitive("https://example.test/beach.jpg"),
                "description" to JsonPrimitive("Old words"),
            ),
        )
        return JsonObject(
            status(id) + ("visibility" to JsonPrimitive("unlisted")) +
                ("text" to (text?.let(::JsonPrimitive) ?: JsonNull)) +
                ("media_attachments" to JsonArray(listOf(picture))) + ("event" to (event ?: JsonNull)),
        )
    }

    private fun mention(id: String, acct: String) = JsonObject(
        mapOf("id" to JsonPrimitive(id), "username" to JsonPrimitive(acct), "acct" to JsonPrimitive(acct)),
    )

    var parent: JsonObject? = null

    /** Holds the edited post's source back until counted down, as a slow server would. */
    @Volatile var sourceHeld: CountDownLatch? = null

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        return when {
            request.method == "POST" && path.endsWith("/statuses") -> post(request)

            path.endsWith("/statuses/p") -> json(parent.toString())

            path.endsWith("/search") -> json("""{"accounts":[],"hashtags":[],"statuses":[$parent]}""")

            path.endsWith("/statuses/mine/source") || path.endsWith("/statuses/gone/source") -> {
                sourceHeld?.await(HELD_SECONDS, TimeUnit.SECONDS)
                json("""{"id":"x","text":"As I wrote it","spoiler_text":""}""")
            }

            request.method == "PUT" && path.endsWith("/statuses/mine") -> {
                edits += Json.parseToJsonElement(request.body?.utf8().orEmpty()).jsonObject
                json(own("mine", null).toString())
            }

            path.endsWith("/statuses/mine") -> json(own("mine", null).toString())

            request.method == "DELETE" && path.endsWith("/statuses/gone") -> {
                deleted += "gone"
                json(own("gone", "Written again").toString())
            }

            path.endsWith("/statuses/gone") -> json(own("gone", null).toString())

            path.endsWith("/custom_emojis") -> json("[]")

            path.endsWith("/preferences") -> json("{}")

            path.endsWith("/gifs") -> gifs(request.url.queryParameter("offset")?.toInt() ?: 0)

            path.endsWith("/media/from-gif") -> media(request, "slug")

            path.endsWith("/media/from-file") -> fromFile(request)

            else -> story(request)
        }
    }

    /** A story shared, remembered; anything else is not here. */
    private fun story(request: RecordedRequest): MockResponse {
        if (request.method != "POST" || !request.url.encodedPath.endsWith("/api/v1/stories")) {
            return MockResponse.Builder().code(404).body("{}").build()
        }
        stories += form(request)
        return json("{}")
    }

    // two pages of forty and a last of five, the way the library pages
    private fun gifs(offset: Int): MockResponse {
        val count = if (offset < GIFS - GIFS % PAGE) PAGE else GIFS % PAGE
        val gifs = (offset until offset + count).joinToString(",") { """{"slug":"g$it","title":"GIF $it"}""" }
        return json("""{"gifs":[$gifs],"total":$GIFS,"attribution":"Library"}""")
    }

    /** Media the server makes itself, named by what was asked for; a path it has no file at is a 422. */

    // a Nextcloud file attached as Social answers since 0.26.215: only the Nextcloud session reads the
    // files, a bearer token being a 403, and that session passes its CSRF check only as an OCS request
    private fun fromFile(request: RecordedRequest): MockResponse = when {
        request.headers["Authorization"]?.startsWith(
            "Basic ",
        ) != true -> MockResponse.Builder().code(403).body("{}").build()

        request.headers["OCS-APIRequest"] != "true" -> MockResponse.Builder().code(401).body("{}").build()

        else -> media(request, "path")
    }

    private fun media(request: RecordedRequest, field: String): MockResponse {
        val asked = form(request)[field].orEmpty()
        if (asked == "missing.jpg") return MockResponse.Builder().code(422).body("""{"error":"not found"}""").build()
        return json("""{"id":"m-$asked","type":"image","url":"https://example.test/$asked"}""")
    }

    private fun form(request: RecordedRequest) =
        request.body?.utf8().orEmpty().split('&').filter { '=' in it }.associate {
            val (k, v) = it.split('=', limit = 2)
            URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
        }

    private fun post(request: RecordedRequest): MockResponse {
        val key = request.headers["Idempotency-Key"]
        val form = form(request)
        sent += key to form
        val at = form["scheduled_at"]
        val known = key?.let { made[it] }
        return when {
            at != null && script.firstOrNull() != HELD -> json(
                """{"id":"later","scheduled_at":"$at","params":{"text":"${form["status"]}"}}""",
            )

            known != null -> json(status(known).toString())

            else -> scripted(key)
        }
    }

    private fun scripted(key: String?): MockResponse = when (script.removeFirstOrNull() ?: 200) {
        200 -> {
            val id = "s${++next}"
            key?.let { made[it] = id }
            json(status(id).toString())
        }

        422 -> MockResponse.Builder().code(422).body("""{"error":"a post may not be longer"}""").build()

        HELD -> MockResponse.Builder().code(422).body(HELD_BODY).build()

        else -> MockResponse.Builder().code(500).body("{}").build()
    }

    private fun json(body: String) =
        MockResponse.Builder().code(200).body(body).addHeader("content-type", "application/json").build()

    private companion object {
        const val GIFS = 85
        const val PAGE = 40
        const val HELD_SECONDS = 10L
    }
}

/** A composer against a mock server that records what it is sent, for the composer's tests. */
@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class ComposerTestSetup {
    protected val clock = Clock.systemUTC()
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    protected val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    protected val accountsDb = Room.inMemoryDatabaseBuilder(context, AccountsDatabase::class.java).build()
    protected val cache = Room.inMemoryDatabaseBuilder(context, CacheDatabase::class.java).build()
    private val vault = TokenVault(InMemoryDataStore(ByteArray(0)), FakeSecretCipher(), Dispatchers.IO)
    protected val accounts = AccountRepository(
        accountsDb.accountDao(),
        vault,
        AppPreferences(InMemoryDataStore(emptyPreferences())),
        clock,
        scope,
    )
    protected val clients =
        ClientFactory(OkHttpClient(), RateLimiter(nowMillis = clock::millis), Dispatchers.IO, accounts)
    protected val statuses = StatusRepository(cache.statusDao(), clock)
    protected val script = mutableListOf<Int>()
    protected val posts = Posts(script)
    protected val server = MockWebServer().apply {
        dispatcher = posts
        start()
    }

    // nothing clears the view models, so their work (a draft kept a moment later) is stopped here,
    // before the main dispatcher it runs on is taken away
    protected val opened = CopyOnWriteArrayList<ComposerViewModel>()

    @After
    fun close() {
        opened.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        scope.cancel()
        accountsDb.close()
        outboxDb.close()
        cache.close()
        server.close()
    }

    protected val outboxDb = Room.inMemoryDatabaseBuilder(context, OutboxDatabase::class.java).build()
    protected val outbox = Outbox(outboxDb.outboxDao(), clock)

    /** The on-device features as a build without them has them; a test about them sets its own. */
    protected var intelligence = Intelligence(context, Optional.empty(), Optional.empty())

    protected suspend fun open(
        writing: Writing = Writing(),
        key: (String) -> ComposerKey = { ComposerKey(it) },
        software: String = "nextcloud-social",
        version: String = "",
    ): ComposerViewModel {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val choices = IntelligencePreferences(InMemoryDataStore(emptyPreferences()))
        choices.update { it.copy(altText = true, rewrite = true, summary = true) }
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val apiBase = server.url("/")
        val capabilities = capabilities(apiBase.toString(), software, version)
        val account = accounts.signedIn(
            NewAccount(apiBase.host, "6", "alice", "Alice", null, null, capabilities, profilePending = false),
            AccessToken(MockCredentials.ACCESS_TOKEN, ""),
        )
        // connected to its Nextcloud, whose files a post attaches with the app password
        vault.put(VaultKey.AppPassword(account.id), "Basic YWxpY2U6YXBw")
        accountsDb.accountDao().setNextcloudConnected(account.id, connected = true)
        val timelines = TimelineRepository(cache.timelineDao(), statuses, clients, accounts, clock, Dispatchers.IO)
        val settings = AccountSettingsStore(InMemoryDataStore(emptyMap()))
        val compose = ComposeRepository(clients, statuses, timelines, settings, clock, scope)
        return ComposerViewModel(
            key(account.id),
            context,
            accounts,
            compose,
            PostSender(compose, ScheduledPosts(clients), StatusInteractions(statuses, clients)),
            outbox,
            SyncedDrafts(outboxDb.outboxDao(), outboxDb.syncedDraftDao()),
            PostQueue(context, outbox),
            StatusInteractions(statuses, clients),
            scope,
            RemoteLookup(clients, statuses),
            MediaUploads(context),
            MediaRepository(clients),
            AppPreferences(InMemoryDataStore(emptyPreferences())).also { it.setWriting(writing) },
            Stories(clients, clock),
            intelligence,
            choices,
            PollCountdown(context, clock),
        ).also(opened::add)
    }

    private fun capabilities(apiBase: String, software: String, version: String) =
        ServerCapabilities.minimal(apiBase).copy(
            softwareName = software,
            softwareVersion = version,
            limits = ServerLimits.MastodonDefaults.copy(maxStatusCharacters = 5000),
            stories = true,
        )

    protected suspend fun ComposerViewModel.await(predicate: (ComposerUiState) -> Boolean): ComposerUiState =
        withTimeout(10.seconds) { uiState.first(predicate) }

    // outside a composition nothing sends snapshot changes on; the test does, as a frame would
    protected fun ComposerViewModel.type(index: Int, text: String) {
        onText(index, TextFieldValue(text, TextRange(text.length)))
        Snapshot.sendApplyNotifications()
    }
}
