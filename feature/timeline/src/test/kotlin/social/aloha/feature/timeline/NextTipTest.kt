// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextTipTest {
    @Test
    fun `tips come one at a time, each gone once put away`() {
        assertEquals(GestureTip.LongPress, nextTip(emptySet(), swipes = true))
        assertEquals(GestureTip.Swipe, nextTip(setOf("tip_longpress"), swipes = true))
        assertNull(nextTip(setOf("tip_longpress", "tip_swipe"), swipes = true))
    }

    @Test
    fun `swiping is told only once a swipe does something`() {
        assertNull(nextTip(setOf("tip_longpress"), swipes = false))
    }
}
