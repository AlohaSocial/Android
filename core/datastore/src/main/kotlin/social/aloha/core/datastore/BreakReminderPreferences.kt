// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import social.aloha.core.model.BreakReminderRecord

/** The break reminder's count, kept so that quitting and reopening the app soon after does not reset it. */
public class BreakReminderPreferences @Inject constructor(@param:AppStore private val store: DataStore<Preferences>) {
    /** What was kept last; an empty record before anything was. */
    public suspend fun read(): BreakReminderRecord {
        val preferences = store.data.first()
        return BreakReminderRecord(
            accumulatedSeconds = preferences[SECONDS] ?: 0,
            lastForeground = preferences[LAST_FOREGROUND]?.let(Instant::ofEpochMilli),
        )
    }

    /** Keeps [record], both of its values in one write. */
    public suspend fun write(record: BreakReminderRecord) {
        store.edit {
            it[SECONDS] = record.accumulatedSeconds
            val last = record.lastForeground
            if (last == null) it.remove(LAST_FOREGROUND) else it[LAST_FOREGROUND] = last.toEpochMilli()
        }
    }

    private companion object {
        val SECONDS = longPreferencesKey("break_reminder_seconds")
        val LAST_FOREGROUND = longPreferencesKey("break_reminder_last_foreground")
    }
}
