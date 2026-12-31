// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.aloha.core.datastore.FocusBefore
import social.aloha.core.datastore.FocusPreferences
import social.aloha.core.datastore.NotificationPreferences
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.model.Digest
import social.aloha.core.testing.InMemoryDataStore

class FocusModeTest {
    private val store = InMemoryDataStore(emptyPreferences())
    private val reading = ReadingPreferences(store)
    private val notifications = NotificationPreferences(store)
    private val preferences = FocusPreferences(store)
    private val focus = FocusMode(reading, notifications, preferences)

    @Test
    fun `focus turns on the calm set, and off puts back what each was`() = runBlocking {
        // the reader had folded boosts already, and had no digest
        reading.setStyle(reading.style.first().copy(boostCarousel = true))
        focus.set(true)
        val calm = reading.style.first()
        assertTrue(preferences.holdsNumbers.first())
        assertFalse(calm.showTrends)
        assertTrue(calm.boostCarousel)
        assertEquals(Digest.Default, notifications.digest.first())
        assertTrue(focus.on.first())
        focus.set(false)
        val back = reading.style.first()
        assertFalse(preferences.holdsNumbers.first())
        assertTrue(back.showTrends)
        // chosen before, so still chosen
        assertTrue(back.boostCarousel)
        assertNull(notifications.digest.first())
        assertFalse(focus.on.first())
    }

    @Test
    fun `what the reader changes while focus is on stays as they changed it`() = runBlocking {
        // the trends were hidden before focus, and turned on in Reading while it was on
        reading.setStyle(reading.style.first().copy(showTrends = false))
        focus.set(true)
        reading.setStyle(reading.style.first().copy(showTrends = true))
        preferences.releaseNumbers()
        assertFalse(preferences.holdsNumbers.first())
        focus.set(false)
        assertTrue(reading.style.first().showTrends)
        // the next time focus holds the numbers again
        focus.set(true)
        assertTrue(preferences.holdsNumbers.first())
    }

    @Test
    fun `focus turned on by a version that stored the numbers as hidden gives them back`() = runBlocking {
        store.edit { it[booleanPreferencesKey("reading_show_counts")] = false }
        preferences.remember(FocusBefore(carousel = false, trends = true, digest = false, counts = true))
        assertTrue(preferences.holdsNumbers.first())
        focus.set(false)
        assertEquals(true, reading.countsOnDevice.first())
    }
}
