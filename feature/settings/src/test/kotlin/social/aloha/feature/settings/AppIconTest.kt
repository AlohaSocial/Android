// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AppIconTest {
    @Test
    fun `untouched, the app's own icon shows`() {
        assertEquals(AppIcon.Aloha, currentIcon { COMPONENT_ENABLED_STATE_DEFAULT })
    }

    @Test
    fun `a picked icon shows once the others are disabled`() {
        val states = mapOf(
            AppIcon.Aloha to COMPONENT_ENABLED_STATE_DISABLED,
            AppIcon.Grape to COMPONENT_ENABLED_STATE_ENABLED,
        )
        assertEquals(AppIcon.Grape, currentIcon { states[it] ?: COMPONENT_ENABLED_STATE_DEFAULT })
    }
}
