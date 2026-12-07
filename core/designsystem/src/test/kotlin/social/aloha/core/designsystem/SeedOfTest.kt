// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.designsystem

import com.materialkolor.hct.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeedOfTest {
    @Test
    fun `a picture's strongest colour seeds the theme`() {
        val coral = 0xFFE8604C.toInt()
        val pixels = IntArray(900) { if (it < 700) coral else 0xFF202020.toInt() }
        val seed = checkNotNull(seedOf(pixels))
        assertEquals(Hct.fromInt(coral).hue, Hct.fromInt(seed).hue, HUE_TOLERANCE)
    }

    @Test
    fun `a grey picture seeds nothing`() {
        assertNull(seedOf(IntArray(900) { 0xFF808080.toInt() }))
    }
}

private const val HUE_TOLERANCE = 10.0
