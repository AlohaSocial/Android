// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What focus mode changed, as it was before: the boosts folded, the trends, and a digest.
 *
 * @property counts the device's numbers, where focus mode was turned on by a version that stored them as hidden;
 *   null otherwise, as the numbers are held by [FocusPreferences.holdsNumbers] and stored nowhere else.
 */
public data class FocusBefore(
    val carousel: Boolean,
    val trends: Boolean,
    val digest: Boolean,
    val counts: Boolean? = null,
)

/** Whether this device is in focus mode, and what it is to go back to once it is not. */
public class FocusPreferences(private val store: DataStore<Preferences>) {
    /** What to go back to; null while focus mode is off. */
    public val before: Flow<FocusBefore?> = store.data.map {
        if (it[ON] != true) {
            null
        } else {
            FocusBefore(it[CAROUSEL] ?: false, it[TRENDS] ?: true, it[DIGEST] ?: false, it[COUNTS])
        }
    }

    /** Whether focus mode hides the numbers now, until it ends or the reader turns them on ([releaseNumbers]). */
    public val holdsNumbers: Flow<Boolean> =
        store.data.map { it[ON] == true && it[RELEASED] != true }.distinctUntilChanged()

    /** The reader chose about the numbers themselves, so focus mode no longer hides them. */
    public suspend fun releaseNumbers() {
        store.edit { if (it[ON] == true) it[RELEASED] = true }
    }

    public suspend fun remember(before: FocusBefore?) {
        store.edit {
            it[ON] = before != null
            it.remove(RELEASED)
            it.remove(COUNTS)
            if (before != null) {
                before.counts?.let { shown -> it[COUNTS] = shown }
                it[CAROUSEL] = before.carousel
                it[TRENDS] = before.trends
                it[DIGEST] = before.digest
            }
        }
    }

    private companion object {
        val ON = booleanPreferencesKey("focus_on")
        val RELEASED = booleanPreferencesKey("focus_numbers_released")
        val COUNTS = booleanPreferencesKey("focus_before_counts")
        val CAROUSEL = booleanPreferencesKey("focus_before_carousel")
        val TRENDS = booleanPreferencesKey("focus_before_trends")
        val DIGEST = booleanPreferencesKey("focus_before_digest")
    }
}
