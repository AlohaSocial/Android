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

/** Which of Home's cards each account put away, and in which period: a day, a week, as the card names it. */
@Singleton
public class HomeCardPreferences @Inject constructor(@AppStore private val store: DataStore<Preferences>) {
    /** The period [card] was last put away in for [accountId], or null when it never was. */
    public fun dismissed(accountId: String, card: String): Flow<String?> = store.data.map { it[key(accountId, card)] }

    public suspend fun dismiss(accountId: String, card: String, period: String) {
        store.edit { it[key(accountId, card)] = period }
    }

    private fun key(accountId: String, card: String) = stringPreferencesKey("home_card_${card}_$accountId")
}
