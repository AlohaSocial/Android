// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import social.aloha.core.model.TimelineSource

class TimelineSignalsTest {
    @Test
    fun `a timeline shown in two places stays watched until both left`() {
        val signals = TimelineSignals()
        val tag = "1" to TimelineSource.Hashtag("kotlin")
        signals.noteWatched(tag, on = true)
        signals.noteWatched(tag, on = true)
        signals.noteWatched(tag, on = false)
        assertEquals(setOf(tag), signals.watched.value)
        signals.noteWatched(tag, on = false)
        assertEquals(emptySet<Pair<String, TimelineSource>>(), signals.watched.value)
    }
}
