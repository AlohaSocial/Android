// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import social.aloha.core.model.BreakReminderClock
import social.aloha.core.model.NotificationsFrom
import social.aloha.core.model.PollFrequency
import social.aloha.core.model.TimelineSource

/**
 * One account's reading settings. Every field has a default, so a file written before a field existed
 * reads as that default. A file from a later build reads too: a field this build does not know is
 * dropped at the next write, and a choice it does not know reads as the default. A file that cannot be
 * read at all is replaced by defaults for every account.
 *
 * @property homeSource what the home screen showed last: the people followed, this server, or everyone.
 * @property modeSources the same choice per media mode, by the mode's key; without one, the people
 *   followed.
 * @property recentTags the hashtags this account used last, newest first, offered first when writing.
 * @property recentFilePaths the Nextcloud files this account attached last, by path, newest first.
 * @property recentSearches what this account searched for last, newest first, until cleared.
 * @property tagGroups this account's tag groups, by name: hashtags read together as one timeline.
 * @property hideStrangers the local and federated timelines show only the accounts this account follows.
 * @property pollFrequency how often this account's server is asked what is new while the app is open.
 */
@Serializable
public data class AccountSettings(
    val showBoosts: Boolean = true,
    val showReplies: Boolean = true,
    val homeSource: TimelineSource = TimelineSource.Home,
    val modeSources: Map<String, TimelineSource> = emptyMap(),
    val recentTags: List<String> = emptyList(),
    val recentFilePaths: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val tagGroups: Map<String, List<String>> = emptyMap(),
    val hideStrangers: Boolean = false,
    val pollFrequency: PollFrequency = PollFrequency.Normal,
    /** The reply nudges turned off on this account, by name. */
    val silencedNudges: Set<String> = emptySet(),
    /** Who this account was nudged about before a first reply, so as not to be again. */
    val nudgedAuthors: Set<String> = emptySet(),
    /** This account's own accent, where Appearance gives each account one, as `0xAARRGGBB`. */
    val accent: Int? = null,
    /** The feeds this account keeps on Home, in order; null until the reader changes the defaults. */
    val pinnedFeeds: List<PinnedFeedRecord>? = null,
    /** The kinds of feed whose first-visit explanation the reader put away, by their stored name. */
    val explainedFeeds: Set<String> = emptySet(),
    /** Whose notifications this account gets, on the device and in what its server pushes. */
    val notificationsFrom: NotificationsFrom = NotificationsFrom.Anyone,
    /**
     * Whether this account hides the popularity numbers: as its Aloha Social server last said, or as chosen on
     * this device where the server keeps no such setting. Null until either is known.
     */
    val countsHidden: Boolean? = null,
    /** The same as the person chose it on this device, until this account's server took it; null without one. */
    val countsToSend: Boolean? = null,
    /** Whether this phone handed the account to a watch with its token, so the watch hears of each renewed one. */
    val handedToWatch: Boolean = false,
    /** Whether this account's drafts are kept in step with its Nextcloud, once one is connected. */
    val syncsDrafts: Boolean = true,
    /**
     * After how many minutes of continuous use a break is suggested, 0 for never: the reader's choice on this
     * device, or as its Aloha Social server last said where the server keeps it.
     */
    val breakReminderMinutes: Int = BreakReminderClock.DEFAULT_MINUTES,
)

/**
 * Every account's [AccountSettings], in one typed file keyed by account id. The same idea as a Proto
 * DataStore, with kotlinx.serialization as the format the rest of the app already uses, so no protocol
 * buffer toolchain is needed. Removing an account removes its settings.
 */
public class AccountSettingsStore(private val store: DataStore<Map<String, AccountSettings>>) {
    public fun settings(accountId: String): Flow<AccountSettings> =
        store.data.map { it[accountId] ?: AccountSettings() }.distinctUntilChanged()

    /** [accountId]'s own accent as it changes; null without an account, or where it chose none. */
    public fun accent(accountId: String?): Flow<Int?> =
        accountId?.let { id -> settings(id).map { it.accent }.distinctUntilChanged() } ?: flowOf(null)

    public suspend fun update(accountId: String, change: (AccountSettings) -> AccountSettings) {
        store.updateData { all -> all + (accountId to change(all[accountId] ?: AccountSettings())) }
    }

    public suspend fun forget(accountId: String) {
        store.updateData { it - accountId }
    }
}

internal object AccountSettingsSerializer : Serializer<Map<String, AccountSettings>> {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }
    private val format = MapSerializer(String.serializer(), AccountSettings.serializer())

    override val defaultValue: Map<String, AccountSettings> = emptyMap()

    override suspend fun readFrom(input: InputStream): Map<String, AccountSettings> = try {
        json.decodeFromString(format, input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("unreadable account settings", e)
    }

    override suspend fun writeTo(t: Map<String, AccountSettings>, output: OutputStream) {
        output.write(json.encodeToString(format, t).encodeToByteArray())
    }
}
