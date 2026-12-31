// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.aloha.core.model.FeedMode
import social.aloha.core.navigation.AudioKey
import social.aloha.core.navigation.DiscoverKey
import social.aloha.core.navigation.HomeKey
import social.aloha.core.navigation.MessagesKey
import social.aloha.core.navigation.NewsKey
import social.aloha.core.navigation.NotificationsKey
import social.aloha.core.navigation.PhotosKey
import social.aloha.core.navigation.ShortsKey
import social.aloha.core.navigation.ThreadKey
import social.aloha.core.navigation.VideoKey

class DestinationsTest {
    private val modes = ModeNavigation(
        wide = listOf(FeedMode.Photos, FeedMode.Video, FeedMode.Shorts, FeedMode.News, FeedMode.Audio),
        phone = listOf(FeedMode.Photos, FeedMode.Video, FeedMode.Shorts),
    )
    private val phone = suite(411.dp, 890.dp)
    private val tablet = suite(1280.dp, 800.dp)

    private fun suite(width: Dp, height: Dp) =
        suiteFor(WindowAdaptiveInfo(sizeClass(width, height), Posture()), height, modes)

    private fun sizeClass(width: Dp, height: Dp) =
        WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(width.value, height.value)

    private val Suite.keys get() = destinations.map { it.key }

    @Test
    fun `a phone's bar holds My Feed, the feeds chosen, and Discover`() {
        assertTrue(phone.type.isBar)
        assertEquals(listOf(HomeKey, PhotosKey, VideoKey, ShortsKey, DiscoverKey), phone.keys)
        assertFalse(NotificationsKey in phone)
        assertFalse(MessagesKey in phone)
    }

    @Test
    fun `a wide window holds every place, in the web's order`() {
        assertFalse(tablet.type.isBar)
        assertEquals(
            listOf(
                HomeKey, PhotosKey, VideoKey, ShortsKey, NewsKey, AudioKey, NotificationsKey, MessagesKey, DiscoverKey,
            ),
            tablet.keys,
        )
    }

    @Test
    fun `a window too short for every place keeps a rail of the bar's own`() {
        val short = suite(890.dp, 500.dp)
        assertFalse(short.type.isBar)
        assertEquals(phone.keys, short.keys)
    }

    @Test
    fun `Activities opened over a feed keeps the feed selected in a bar, and is selected itself in a rail`() {
        val stack = listOf<NavKey>(PhotosKey, NotificationsKey, ThreadKey("r", "1"))
        assertEquals(PhotosKey, phone.current(stack))
        assertEquals(NotificationsKey, tablet.current(stack))
        // so tapping the feed goes back to it, rather than scrolling it to the top unseen
        assertFalse(stack.isAt(PhotosKey))
        assertTrue(stack.isAt(NotificationsKey))
        assertNull(phone.current(listOf(NotificationsKey)))
    }

    @Test
    fun `a main place takes the stack for itself, one no bar shows with My Feed under it`() {
        val stack = mutableListOf<NavKey>(HomeKey, ThreadKey("r", "1"))
        stack.switchTo(DiscoverKey, modes)
        assertEquals(listOf(DiscoverKey), stack)
        stack.switchTo(MessagesKey, modes)
        assertEquals(listOf(HomeKey, MessagesKey), stack)
    }

    @Test
    fun `leaving the last screen shows My Feed rather than nothing`() {
        val alone = mutableListOf<NavKey>(NotificationsKey)
        alone.leave(NotificationsKey)
        assertEquals(listOf(HomeKey), alone)
        val over = mutableListOf<NavKey>(PhotosKey, NotificationsKey)
        over.leave(NotificationsKey)
        assertEquals(listOf(PhotosKey), over)
    }
}
