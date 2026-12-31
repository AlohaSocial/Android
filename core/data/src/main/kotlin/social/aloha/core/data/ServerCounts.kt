// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import social.aloha.core.data.di.ApplicationScope
import social.aloha.core.datastore.AccountSettings
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.datastore.FocusPreferences
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.endpoints.CountsEndpoints

/**
 * Whether each account shows the popularity numbers. Aloha Social keeps it for the person
 * (`/api/v1/social/counts`), hides them until they say otherwise and sends 0 for them meanwhile, so its
 * answer decides, read when an account comes into use and whenever the app does. It is written there only
 * when the person moves Reading's *Show the numbers* on this device: the choice is stored first and sent
 * until the server takes or refuses it. Any other server has no such setting, and the choice stays on this
 * device, hidden until made. Focus mode hides them here alone and tells no server.
 */
@Singleton
public class ServerCounts @Inject constructor(
    private val accounts: AccountRepository,
    private val clients: ClientFactory,
    private val reading: ReadingPreferences,
    private val settings: AccountSettingsStore,
    private val focus: FocusPreferences,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    // one request about an account's numbers at a time, so an answer read before a change never undoes it
    private val asking = ConcurrentHashMap<String, Mutex>()
    private val started = AtomicBoolean(false)
    private val returns = MutableStateFlow(0)

    /** Whether the account in use shows the numbers now; not without an account, nor in focus mode. */
    @OptIn(ExperimentalCoroutinesApi::class)
    public val shown: Flow<Boolean> = accounts.activeOnceRead
        .distinctUntilChangedBy { it?.id to it?.capabilities?.isNextcloudSocial }
        .flatMapLatest { account -> account?.let(::chosen) ?: flowOf(false) }
        .combine(focus.holdsNumbers) { shows, held -> shows && !held }
        .distinctUntilChanged()

    /** Whether [account] shows the numbers, focus mode aside. */
    internal fun chosen(account: SignedInAccount): Flow<Boolean> =
        combine(settings.settings(account.id), reading.countsOnDevice) { stored, onDevice ->
            val hidden = stored.countsToSend ?: stored.countsHidden
            when {
                hidden != null -> !hidden
                account.capabilities.isNextcloudSocial -> false
                else -> onDevice ?: false
            }
        }.distinctUntilChanged()

    /**
     * From now on, for the life of the process, reads the setting of the account in use and sends what was
     * chosen but not taken: on launch, when the accounts change or another comes into use, when the app comes
     * back ([onForeground]) and when a network does ([online]). A second start does nothing.
     */
    public fun start(online: Flow<Boolean>) {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            val signedIn = accounts.accounts
                .map { all -> all.map { Triple(it.id, it.capabilities.isNextcloudSocial, it.needsReauth) } }
                .distinctUntilChanged()
            val used = accounts.activeOnceRead.map { it?.id }.distinctUntilChanged()
            combine(signedIn, used, online.distinctUntilChanged(), returns) { _, _, up, _ -> up }
                .conflate()
                .onEach { up -> if (up) refresh() }
                // storage that failed is read again later, so a choice is still sent once it works
                .retryWhen { cause, attempt ->
                    (cause is IOException).also {
                        if (it) delay((FIRST_RETRY_MILLIS shl attempt.toInt().coerceAtMost(MAX_DOUBLINGS)))
                    }
                }
                .collect()
        }
    }

    /** The app came back into sight: another device may have changed the setting meanwhile. */
    public fun onForeground() {
        returns.update { it + 1 }
    }

    /** Sends every choice still to be sent, and reads the setting of the account in use where it has none. */
    internal suspend fun refresh() {
        val inUse = accounts.activeOnceRead.first()?.id
        for (account in accounts.all().filter { it.capabilities.isNextcloudSocial && !it.needsReauth }) {
            if (settings.settings(account.id).first().countsToSend != null) {
                send(account)
            } else if (account.id == inUse) {
                read(account)
            }
        }
    }

    /**
     * The person's own choice for [account], on this device at once and at its server where that keeps it; one
     * the server could not be told is sent later. False when the server refused it, and nothing changed.
     */
    public suspend fun choose(account: SignedInAccount, show: Boolean): Boolean {
        focus.releaseNumbers()
        if (!account.capabilities.isNextcloudSocial) {
            settings.update(account.id) { it.copy(countsHidden = !show) }
            return true
        }
        settings.update(account.id) { it.copy(countsToSend = !show) }
        // outlives the screen the choice was made on
        return scope.async { send(account) }.await()
    }

    /** What the server says, unless the person chose meanwhile; a failure keeps what was known. */
    private suspend fun read(account: SignedInAccount) = lock(account).withLock {
        val hidden = (clients.answer(account, CountsEndpoints.hidden()) as? Answer.Got)?.value ?: return@withLock
        settings.update(account.id) { if (it.countsToSend == null) it.copy(countsHidden = hidden) else it }
    }

    /** Sends the choice as stored now; false when the server refused it. */
    private suspend fun send(account: SignedInAccount): Boolean = lock(account).withLock {
        val hide = settings.settings(account.id).first().countsToSend ?: return@withLock true
        when (val answer = clients.answer(account, CountsEndpoints.hide(hide))) {
            is Answer.Got -> settle(account, hide) { it.copy(countsHidden = answer.value ?: hide) }

            is Answer.Missed -> when (answer.error) {
                // taken, with a body this app cannot read; or an Aloha Social from before the setting, where
                // the choice stays on this device
                is ApiError.Decoding, ApiError.NotFound -> settle(account, hide) { it.copy(countsHidden = hide) }

                is ApiError.Forbidden, is ApiError.Unprocessable -> {
                    settle(account, hide) { it }
                    return@withLock false
                }

                else -> Unit
            }
        }
        true
    }

    /** The choice [sent] is settled as [change] says; one made while it was under way still waits to be sent. */
    private suspend fun settle(account: SignedInAccount, sent: Boolean, change: (AccountSettings) -> AccountSettings) {
        // an account signed out meanwhile answers as not found and keeps no settings
        if (accounts.byId(account.id) == null) return
        settings.update(account.id) { stored ->
            change(stored).copy(countsToSend = stored.countsToSend.takeIf { it != sent })
        }
    }

    private fun lock(account: SignedInAccount): Mutex = asking.getOrPut(account.id) { Mutex() }

    private companion object {
        const val FIRST_RETRY_MILLIS = 2_000L
        const val MAX_DOUBLINGS = 5
    }
}
