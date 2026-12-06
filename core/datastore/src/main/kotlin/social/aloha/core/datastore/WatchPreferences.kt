// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What the phone sets for the watch app. */
@Singleton
public class WatchPreferences @Inject constructor(@AppStore private val store: DataStore<Preferences>) {
    /** The ready answers a watch offers beside voice and keyboard, in order; null for the watch's own. */
    public val replies: Flow<List<String>?> = store.data.map { prefs ->
        prefs[REPLIES]?.split('\n')?.filter { it.isNotEmpty() }
    }

    /** Sets the watch's ready answers; null goes back to the watch's own. */
    public suspend fun setReplies(replies: List<String>?) {
        store.edit { prefs ->
            if (replies == null) prefs.remove(REPLIES) else prefs[REPLIES] = replies.joinToString("\n")
        }
    }

    /**
     * Changes the stored answers by [change], starting from [defaults] while none are stored, inside the
     * store's own edit; answers what is stored then.
     */
    public suspend fun changeReplies(defaults: List<String>, change: (List<String>) -> List<String>): List<String> {
        var changed = defaults
        store.edit { prefs ->
            changed = change(prefs[REPLIES]?.split('\n')?.filter { it.isNotEmpty() } ?: defaults)
            prefs[REPLIES] = changed.joinToString("\n")
        }
        return changed
    }

    private companion object {
        val REPLIES = stringPreferencesKey("watch_replies")
    }
}
