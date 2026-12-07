// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.testing

import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import java.io.Closeable
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import social.aloha.core.data.AccountOrder
import social.aloha.core.data.AccountRemoval
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.NewAccount
import social.aloha.core.data.SignInCoordinator
import social.aloha.core.data.TokenRefresh
import social.aloha.core.data.compose.ComposeRepository
import social.aloha.core.data.compose.Outbox
import social.aloha.core.data.compose.PostSender
import social.aloha.core.data.compose.ScheduledPosts
import social.aloha.core.data.compose.SyncedDrafts
import social.aloha.core.data.nextcloud.NextcloudConnection
import social.aloha.core.data.notifications.NotificationsRepository
import social.aloha.core.data.notifications.RaisedNotifications
import social.aloha.core.data.photos.Collections
import social.aloha.core.data.profile.OwnProfile
import social.aloha.core.data.sync.UnreadCounts
import social.aloha.core.data.sync.WidgetUpdates
import social.aloha.core.data.timeline.CacheSweeper
import social.aloha.core.data.timeline.FilterRepository
import social.aloha.core.data.timeline.StatusInteractions
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.data.timeline.TimelineRepository
import social.aloha.core.data.video.WatchPositions
import social.aloha.core.database.AccountsDatabase
import social.aloha.core.database.CacheDatabase
import social.aloha.core.database.OutboxDatabase
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.datastore.TokenVault
import social.aloha.core.datastore.VaultKey
import social.aloha.core.datastore.WidgetFeedStore
import social.aloha.core.model.AccessToken
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.RateLimiter
import social.aloha.core.network.capabilities.CapabilityDetector
import social.aloha.core.network.oauth.OAuthClient
import social.aloha.core.network.oauth.OAuthIdentity

/**
 * An account repository on an in-memory database and the clients it hands out, for a test that needs
 * a signed-in reader and a server to talk to, reading the time from [clock]. [close] releases both.
 */
public class SignedInFixture(private val context: Context, public val clock: Clock = Clock.systemUTC()) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database = Room.inMemoryDatabaseBuilder(context, AccountsDatabase::class.java).build()

    public val vault: TokenVault = TokenVault(InMemoryDataStore(ByteArray(0)), FakeSecretCipher(), Dispatchers.IO)

    public val preferences: AppPreferences = AppPreferences(InMemoryDataStore(emptyPreferences()))

    public val accounts: AccountRepository = AccountRepository(
        database.accountDao(),
        vault,
        preferences,
        clock,
        scope,
    )

    public val order: AccountOrder = AccountOrder(database.accountOrderDao())

    /** Renews the tokens of these accounts that have a refresh token. */
    public val tokens: TokenRefresh =
        TokenRefresh(
            accounts,
            vault,
            OAuthClient(OkHttpClient(), RateLimiter(nowMillis = clock::millis), Dispatchers.IO),
        )

    public val clients: ClientFactory =
        ClientFactory(OkHttpClient(), RateLimiter(nowMillis = clock::millis), Dispatchers.IO, accounts, tokens)

    /** Sign-in and a moderator's second authorisation, over the same accounts and vault. */
    public val coordinator: SignInCoordinator by lazy {
        val http = OkHttpClient()
        val limiter = RateLimiter(nowMillis = clock::millis)
        SignInCoordinator(
            accounts,
            vault,
            OAuthClient(http, limiter, Dispatchers.IO),
            CapabilityDetector(http, limiter, Dispatchers.IO) { clock.instant() },
            { OAuthIdentity.SCHEME_REDIRECT },
            clients,
        )
    }

    /** What the widgets would show, in memory. */
    public val widgets: WidgetUpdates = WidgetUpdates(context, WidgetFeedStore(InMemoryDataStore(emptyMap())))

    public val unread: UnreadCounts = UnreadCounts(widgets)

    /** The filters of these accounts, in the in-memory cache. */
    public val filters: FilterRepository by lazy { FilterRepository(cache.value.filterDao(), clients) }

    /** The notifications of these accounts, with [filters] applied. */
    public val notifications: NotificationsRepository by lazy {
        NotificationsRepository(clients, unread, widgets, filters, clock)
    }

    /** The Nextcloud connection of these accounts, on the same database and vault. */
    public val nextcloud: NextcloudConnection by lazy {
        NextcloudConnection(clients, accounts, database.accountDao(), vault)
    }

    /** The outbox on the same database. */
    private val outboxDatabase = Room.inMemoryDatabaseBuilder(context, OutboxDatabase::class.java).build()

    public val outbox: Outbox = Outbox(outboxDatabase.outboxDao(), clock)

    /** The outbox as draft sync sees it. */
    public val syncedDrafts: SyncedDrafts = SyncedDrafts(outboxDatabase.outboxDao(), outboxDatabase.syncedDraftDao())

    private val cache = lazy { Room.inMemoryDatabaseBuilder(context, CacheDatabase::class.java).build() }

    /** Which notifications were raised, beside the accounts. */
    public val raised: RaisedNotifications = RaisedNotifications(database.raisedDao())

    /** The stored posts, in the in-memory cache. */
    public val statuses: StatusRepository by lazy { StatusRepository(cache.value.statusDao(), clock) }

    /** The timelines of these accounts, on the in-memory cache, their posts stored in [statuses]. */
    public val timelines: TimelineRepository by lazy {
        TimelineRepository(cache.value.timelineDao(), statuses, clients, accounts, clock, Dispatchers.IO)
    }

    /** Watch positions, on the in-memory cache, reported as of [at]. */
    public fun watchPositions(at: Clock = clock): WatchPositions =
        WatchPositions(clients, cache.value.watchPositionDao(), statuses, at)

    /** The reader's collections, their posts stored in [statuses]. */
    public val collections: Collections by lazy { Collections(clients, statuses) }

    public val ownProfile: OwnProfile by lazy { OwnProfile(clients, database.accountDao()) }

    /** What sends posts, storing what the server made in an in-memory cache. */
    public val sender: PostSender by lazy {
        val statuses = StatusRepository(cache.value.statusDao(), clock)
        val timelines =
            TimelineRepository(cache.value.timelineDao(), statuses, clients, accounts, clock, Dispatchers.IO)
        val compose =
            ComposeRepository(
                clients,
                statuses,
                timelines,
                AccountSettingsStore(InMemoryDataStore(emptyMap())),
                clock,
                scope,
            )
        PostSender(compose, ScheduledPosts(clients), StatusInteractions(statuses, clients))
    }

    /** Signing out and deleting, over the same accounts, caches and Nextcloud connection. */
    public val removal: AccountRemoval by lazy {
        AccountRemoval(
            accounts,
            OAuthClient(OkHttpClient(), RateLimiter(nowMillis = clock::millis), Dispatchers.IO),
            CacheSweeper(cache.value.statusDao(), cache.value.cacheAccountDao(), clock),
            AccountSettingsStore(InMemoryDataStore(emptyMap())),
            outbox,
            nextcloud,
            widgets,
            raised,
            clients,
            tokens,
        )
    }

    /** Connects [accountId] to its Nextcloud with the app password [basic], as Login Flow v2 would. */
    public suspend fun connectNextcloud(accountId: String, basic: String) {
        vault.put(VaultKey.AppPassword(accountId), basic)
        database.accountDao().setNextcloudConnected(accountId, connected = true)
    }

    /** Signs `@alice` in on the server at [apiBase], with the token the mock server accepts. */
    public suspend fun signIn(
        apiBase: HttpUrl,
        capabilities: ServerCapabilities = ServerCapabilities.minimal(apiBase.toString()),
        remoteId: String = "6",
    ): SignedInAccount = accounts.signedIn(
        NewAccount(apiBase.host, remoteId, "alice", "Alice", null, null, capabilities, profilePending = false),
        AccessToken(MockCredentials.ACCESS_TOKEN, ""),
    )

    override fun close() {
        scope.cancel()
        database.close()
        outboxDatabase.close()
        if (cache.isInitialized()) cache.value.close()
    }
}
