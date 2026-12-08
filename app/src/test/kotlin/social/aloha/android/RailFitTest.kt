// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RailFitTest {
    @Test
    fun `seven destinations leave a short window for the bar, five keep the rail`() {
        assertFalse(railFits(7, 480.dp))
        assertTrue(railFits(5, 480.dp))
        assertTrue(railFits(7, 701.dp))
    }
}
