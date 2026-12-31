// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import social.aloha.core.model.LogArea
import social.aloha.core.network.RateLimiter
import social.aloha.core.network.di.IoDispatcher
import timber.log.Timber

/** The servers of the Aloha Directory. */
public interface ServerDirectory {
    /**
     * Asks the directory for its list of servers. Called only when somebody opens the screen that shows it: the
     * request says no more than that this app asks.
     */
    public suspend fun load(): DirectoryAnswer
}

public sealed interface DirectoryAnswer {
    /**
     * A verified list, [servers] in no order.
     *
     * @property asOf when the list was made, where it may be out of date: it expired, or no newer one came.
     */
    public data class Listed(val servers: List<DirectoryServer>, val asOf: Instant?) : DirectoryAnswer

    /** The directory could not be reached, and no list is kept that still counts. */
    public data object Unreachable : DirectoryAnswer

    /** What the directory answered is no list this app can trust, and none is kept that still counts. */
    public data object Refused : DirectoryAnswer
}

/** The Aloha Directory's root keys, by their id, which vouch for the keys its lists are signed with. */
internal val ALOHA_ROOTS = mapOf("aloha-root-2026" to "ZO7uwcJAyHOrjodIZ3YkovSB5XbcX4num7El5qkBe0o")

/**
 * [ServerDirectory] over the signed lists: `keys.json`, signed by a pinned root key, and `servers.json`, signed by a
 * key of that set.
 *
 * The last list accepted is kept as it came, signatures included, and verified anew each time it is used. So it
 * counts only while a key that signed it does, and with it goes its serial, which no older list may come below: a
 * list signed with a stolen key cannot hold back the lists that follow once the key is revoked.
 */
@Singleton
public class SignedServerDirectory internal constructor(
    rootKeys: Map<String, String>,
    private val fetcher: ListFetcher,
    ed25519: Ed25519Verifier,
    private val folder: File,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
) : ServerDirectory {
    @Inject
    public constructor(
        @ApplicationContext context: Context,
        http: OkHttpClient,
        rateLimiter: RateLimiter,
        ed25519: Ed25519Verifier,
        clock: Clock,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(
        ALOHA_ROOTS,
        ListFetcher(ListFetcher.ALOHA_LISTS, http, rateLimiter, io),
        ed25519,
        File(context.noBackupFilesDir, FOLDER),
        clock,
        io,
    )

    private val verifier = ListVerifier(ed25519)
    private val roots = rootKeys.mapValues { (_, key) -> ListVerifier.publicKey(key) }
    private val lock = Mutex()

    override suspend fun load(): DirectoryAnswer = lock.withLock {
        withContext(io) {
            val outcome = refresh(anew = false).let { if (it.trouble == Trouble.Refused) refresh(anew = true) else it }
            val now = clock.instant()
            val list = outcome.list ?: keptServers(keptKeys()?.trusted(now).orEmpty())
            when {
                list != null && !list.head.tooOld(now) -> DirectoryAnswer.Listed(
                    list.servers,
                    asOf = list.head.issuedAt.takeIf { outcome.list == null || list.head.expiresAt < now },
                )

                outcome.trouble == Trouble.Offline -> DirectoryAnswer.Unreachable

                else -> DirectoryAnswer.Refused
            }
        }
    }

    /**
     * Fetches both lists and keeps what verifies. With [anew] no cache answers, for a second try after a refusal: a
     * key may have changed while a cache held the older list.
     */
    private suspend fun refresh(anew: Boolean): Outcome = try {
        val listKeys = refreshKeys(anew).trusted(clock.instant())
        val kept = keptServers(listKeys)
        // without a key left that counts, there is no list to ask for
        if (listKeys.isEmpty()) throw ListRefusedException("every list key was revoked or ran out")
        val fetched = fetcher.fetch(SERVERS, anew)
        val list = verifier.serverList(fetched, listKeys)
        list.head.requireAcceptable(kept?.head, clock.instant())
        write(SERVERS, fetched)
        Outcome(list)
    } catch (e: ListRefusedException) {
        Timber.tag(LogArea.Network.name).w("The directory's list was refused: %s", e.message)
        Outcome(trouble = Trouble.Refused)
    } catch (e: NotFetchedException) {
        Outcome(trouble = e.trouble)
    }

    private suspend fun refreshKeys(anew: Boolean): KeySet {
        val kept = keptKeys()
        val fetched = fetcher.fetch(KEYS, anew)
        val keys = verifier.keySet(fetched, roots)
        keys.head.requireAcceptable(kept?.head, clock.instant())
        write(KEYS, fetched)
        return keys
    }

    private fun keptKeys(): KeySet? = kept(KEYS) { verifier.keySet(it, roots) }

    private fun keptServers(listKeys: Map<String, ByteArray>): ServerList? =
        kept(SERVERS) { verifier.serverList(it, listKeys) }

    /** The list kept under [name], opened by [open]; one that no longer verifies is dropped, its serial with it. */
    private fun <T> kept(name: String, open: (ByteArray) -> T): T? {
        val file = file(name)
        val envelope = try {
            file.readFully()
        } catch (_: IOException) {
            return null
        }
        return try {
            open(envelope)
        } catch (_: ListRefusedException) {
            file.delete()
            null
        }
    }

    private fun write(name: String, envelope: ByteArray) {
        val file = file(name)
        try {
            folder.mkdirs()
            val out = file.startWrite()
            try {
                out.write(envelope)
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Timber.tag(LogArea.Network.name).w("The directory's list was not kept: %s", e.javaClass.simpleName)
        }
    }

    private fun file(name: String) = AtomicFile(File(folder, "$name.json"))

    /** How fetching the lists went: the new [list], or the [trouble]. */
    private class Outcome(val list: ServerList? = null, val trouble: Trouble? = null)

    private companion object {
        const val FOLDER = "directory"
        const val KEYS = "keys"
        const val SERVERS = "servers"
    }
}
