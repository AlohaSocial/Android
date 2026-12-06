// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import social.aloha.core.model.StatusPlace

class DraftPlaceTest {
    private fun draft(place: StatusPlace) =
        DraftPost(segments = listOf(DraftSegment("one", key = "a"), DraftSegment("two", key = "b")), place = place)

    @Test
    fun `a known place goes by its id, a new one by its name, and only with the opening post`() {
        val known = draft(StatusPlace("p1", "Kona")).statusPost(0, null)
        assertEquals("p1", known.placeId)
        assertNull(known.placeName)
        val new = draft(StatusPlace("", "Hilo")).statusPost(0, null)
        assertNull(new.placeId)
        assertEquals("Hilo", new.placeName)
        val reply = draft(StatusPlace("p1", "Kona")).statusPost(1, "x")
        assertNull(reply.placeId)
        assertNull(reply.placeName)
    }
}
