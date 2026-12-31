// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.model.SwipeAction
import social.aloha.core.model.Writing

class AppPreferencesTest {
    private class Memory(initial: Preferences) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    @Test
    fun `replies to public posts are public until the writer chooses otherwise, and a stored choice stays`() = runTest {
        val key = booleanPreferencesKey("quiet_public_replies")
        val store = Memory(emptyPreferences())
        val preferences = AppPreferences(store)
        assertFalse(preferences.writing.first().quietReplies)
        // another setting saved leaves this one unchosen
        preferences.setWriting(Writing(numberThreads = true))
        assertNull(store.data.first()[key])
        preferences.setWriting(Writing(quietReplies = true))
        assertTrue(preferences.writing.first().quietReplies)
        preferences.setWriting(Writing(quietReplies = false))
        assertEquals(false, store.data.first()[key])
        assertTrue(AppPreferences(Memory(mutablePreferencesOf(key to true))).writing.first().quietReplies)
    }

    @Test
    fun `no swipe acts on a post until one is chosen`() = runTest {
        val preferences = AppPreferences(Memory(emptyPreferences()))
        assertEquals(SwipeAction.None, preferences.swipeTowardsEnd.first())
        assertEquals(SwipeAction.None, preferences.swipeTowardsStart.first())
        preferences.setSwipeTowardsEnd(SwipeAction.Reply)
        preferences.setSwipeTowardsStart(SwipeAction.Boost)
        assertEquals(SwipeAction.Reply, preferences.swipeTowardsEnd.first())
        assertEquals(SwipeAction.Boost, preferences.swipeTowardsStart.first())
    }

    @Test
    fun `a choice a later build wrote, which this one does not know, reads as the default`() = runTest {
        val stored = mutablePreferencesOf(stringPreferencesKey("swipe_towards_end") to "Translate")
        assertEquals(SwipeAction.None, AppPreferences(Memory(stored)).swipeTowardsEnd.first())
    }
}
