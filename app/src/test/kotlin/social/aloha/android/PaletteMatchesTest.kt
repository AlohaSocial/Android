// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import org.junit.Assert.assertEquals
import org.junit.Test
import social.aloha.core.designsystem.AlohaIcons

class PaletteMatchesTest {
    private val commands = listOf("Home", "Notifications", "New post", "Switch to kai@aloha.example")
        .map { PaletteCommand(it, AlohaIcons.Home) {} }

    @Test
    fun `a blank query offers everything, in order`() {
        assertEquals(commands, paletteMatches(commands, "  "))
    }

    @Test
    fun `a query keeps what holds it, ignoring case`() {
        assertEquals(listOf("Notifications", "New post"), paletteMatches(commands, "N").map { it.label }.take(2))
        assertEquals(listOf("Switch to kai@aloha.example"), paletteMatches(commands, "KAI").map { it.label })
    }
}
