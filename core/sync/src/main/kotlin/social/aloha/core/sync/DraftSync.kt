// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import android.content.Context
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import social.aloha.core.data.AccountRemovalListener
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.compose.Outbox
import social.aloha.core.data.compose.SyncedDrafts
import social.aloha.core.data.di.ApplicationScope
import social.aloha.core.data.sync.SyncSettings
import social.aloha.core.model.AccessToken
import social.aloha.core.model.LogArea
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.di.IoDispatcher
import social.aloha.core.nextcloud.NextcloudFiles
import timber.log.Timber

/** How the last draft sync of an account went, for Settings. */
public data class DraftSyncState(
    val syncing: Boolean = false,
    val lastSyncedAt: Instant? = null,
    val problem: DraftSyncProblem? = null,
)

public enum class DraftSyncProblem {
    /** Some drafts could not be synced; they are tried again. */
    Partly,

    /** The Nextcloud connection is no longer accepted, and is made again in Settings. */
    Expired,

    /** The Nextcloud could not be reached; everything is tried again. */
    Failed,
}

/**
 * Keeps each account's drafts in step with `Aloha Social/Drafts` in its own Nextcloud, where one is
 * connected and the account leaves its switch on: when the app comes to the front, in the background
 * refresh, and a moment after a draft is saved or deleted, so a composer saving at every pause makes one
 * sync, not ten. What this device last agreed with each Nextcloud about stays on the device, out of every
 * backup, and goes with the account.
 */
@Singleton
public class DraftSync @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val accounts: AccountRepository,
    private val settings: SyncSettings,
    private val files: NextcloudFiles,
    private val outbox: Outbox,
    private val drafts: SyncedDrafts,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @param:ApplicationScope private val scope: CoroutineScope,
) : AccountRemovalListener {
    private val watching = AtomicBoolean(false)
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val ledgerLock = Mutex()
    private val ledgerFile by lazy { AtomicFile(File(context.noBackupFilesDir, LEDGER_FILE)) }
    private val mutableStates = MutableStateFlow<Map<String, DraftSyncState>>(emptyMap())

    /** How each account's last sync went, by account id. */
    public val states: StateFlow<Map<String, DraftSyncState>> = mutableStates

    /**
     * The app came to the front: every account syncs, unless it did a moment ago, and from the first time
     * on a change to a draft is followed by a sync.
     */
    public fun onForeground() {
        if (watching.compareAndSet(false, true)) scope.launch { keepSynced() }
        scope.launch { syncAll(unless = AGAIN) }
    }

    /** Syncs every account that syncs its drafts, skipping one synced less than [unless] ago. */
    public suspend fun syncAll(unless: Duration = Duration.ZERO) {
        accounts.all().forEach { account ->
            val last = mutableStates.value[account.id]?.lastSyncedAt
            if (last == null || Duration.between(last, clock.instant()) >= unless) sync(account)
        }
    }

    /** Syncs [account]'s drafts, after one already under way; nothing when it does not sync them. */
    public suspend fun sync(account: SignedInAccount) {
        if (!syncs(account)) return
        locks.getOrPut(account.id) { Mutex() }.withLock { perform(account) }
    }

    /** Runs until cancelled, syncing an account a moment after its drafts last changed. */
    private suspend fun keepSynced(): Unit = coroutineScope {
        val waiting = ConcurrentHashMap<String, Job>()
        outbox.changes.collect { accountId ->
            waiting.remove(accountId)?.cancel()
            waiting[accountId] = launch {
                delay(SETTLE)
                waiting.remove(accountId)
                accounts.byId(accountId)?.let { sync(it) }
            }
        }
    }

    override suspend fun removed(account: SignedInAccount, token: AccessToken?) {
        mutableStates.update { it - account.id }
        updateLedgers { it - account.id }
    }

    private suspend fun syncs(account: SignedInAccount): Boolean =
        account.nextcloudConnected && !account.needsReauth && settings.syncsDrafts(account.id).first()

    private suspend fun perform(account: SignedInAccount) {
        val id = account.id
        mutableStates.update { it + (id to (it[id] ?: DraftSyncState()).copy(syncing = true)) }
        val synchronizer = DraftSynchronizer(NextcloudDraftFolder(files, account), drafts)
        val state = try {
            val outcome = synchronizer.sync(id, ledgers()[id] ?: DraftLedger(), drafts.held, clock.instant())
            updateLedgers { it + (id to outcome.ledger) }
            if (outcome.conflicts > 0) Timber.tag(LogArea.Sync.name).i("Draft sync kept %d copies", outcome.conflicts)
            DraftSyncState(
                lastSyncedAt = outcome.ledger.lastSyncedAt,
                problem = DraftSyncProblem.Partly.takeIf { outcome.failures > 0 },
            )
        } catch (e: DraftFolderFailure) {
            Timber.tag(LogArea.Sync.name).w("Draft sync failed: %s", e.error.javaClass.simpleName)
            val problem = if (e.error is ApiError.Unauthorised) DraftSyncProblem.Expired else DraftSyncProblem.Failed
            (mutableStates.value[id] ?: DraftSyncState()).copy(problem = problem)
        }
        mutableStates.update { it + (id to state.copy(syncing = false)) }
    }

    /** Every account's ledger; an unreadable file is an empty one, which costs a conflict copy at worst. */
    private suspend fun ledgers(): Map<String, DraftLedger> = withContext(io) {
        try {
            ledgerJson.decodeFromString(LEDGERS, ledgerFile.readFully().decodeToString())
        } catch (_: IOException) {
            emptyMap()
        } catch (_: SerializationException) {
            emptyMap()
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
    }

    private suspend fun updateLedgers(change: (Map<String, DraftLedger>) -> Map<String, DraftLedger>) {
        ledgerLock.withLock {
            val text = ledgerJson.encodeToString(LEDGERS, change(ledgers()))
            withContext(io) {
                val out = ledgerFile.startWrite()
                try {
                    out.write(text.encodeToByteArray())
                    ledgerFile.finishWrite(out)
                } catch (e: IOException) {
                    ledgerFile.failWrite(out)
                    Timber.tag(LogArea.Sync.name).w("Draft sync ledger not written: %s", e.javaClass.simpleName)
                }
            }
        }
    }

    private companion object {
        const val LEDGER_FILE = "draft_sync.json"
        val SETTLE = 2.seconds
        val AGAIN: Duration = Duration.ofMinutes(1)
        val LEDGERS = MapSerializer(String.serializer(), DraftLedger.serializer())
        val ledgerJson = Json { ignoreUnknownKeys = true }
    }
}
