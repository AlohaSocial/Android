// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WatchPreferencesTest {
    private class Memory(initial: Preferences) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    @Test
    fun `the watch's replies keep their order, and none set is the watch's own`() = runTest {
        val preferences = WatchPreferences(Memory(emptyPreferences()))
        assertEquals(null, preferences.replies.first())
        preferences.setReplies(listOf("On my way", "👍", "Thanks, see you"))
        assertEquals(listOf("On my way", "👍", "Thanks, see you"), preferences.replies.first())
        preferences.setReplies(null)
        assertEquals(null, preferences.replies.first())
    }

    @Test
    fun `a change starts from the stored answers, or from the defaults while none are stored`() = runTest {
        val preferences = WatchPreferences(Memory(emptyPreferences()))
        assertEquals(listOf("Yes", "No", "Soon"), preferences.changeReplies(listOf("Yes", "No")) { it + "Soon" })
        assertEquals(listOf("Yes", "Soon"), preferences.changeReplies(listOf("Other")) { it - "No" })
        assertEquals(listOf("Yes", "Soon"), preferences.replies.first())
    }
}
