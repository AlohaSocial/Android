// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SettingFoundTest {
    private val terms = listOf("Haptic feedback", "Notification sounds")

    @Test
    fun `a blank query or the title itself lists the section with nothing beside it`() {
        assertEquals("", settingFound(" ", "Sound", terms))
        assertEquals("", settingFound("SOUND", "Sound", terms))
    }

    @Test
    fun `a row's title finds its section and is shown beside it, accents and case aside`() {
        assertEquals("Haptic feedback", settingFound("haptic", "Sound", terms))
        assertEquals("Notification sounds", settingFound("notificátion", "Sound", terms))
    }

    @Test
    fun `nothing matching leaves the section out`() {
        assertNull(settingFound("theme", "Sound", terms))
    }
}
