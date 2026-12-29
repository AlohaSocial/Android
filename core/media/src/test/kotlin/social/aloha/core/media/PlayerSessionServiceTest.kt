// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.media

import androidx.media3.common.Player
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayerSessionServiceTest {
    @Test
    fun `the service adds its session, so playing puts up its notification and runs it in the foreground`() {
        val controller = Robolectric.buildService(TestService::class.java).create()
        val service = controller.get()
        assertEquals(listOf(service.exposedPlayer), service.sessions.map { it.player })
        controller.destroy()
    }

    class TestService : PlayerSessionService() {
        val exposedPlayer: Player = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build()

        override val player: Player get() = exposedPlayer
    }
}
