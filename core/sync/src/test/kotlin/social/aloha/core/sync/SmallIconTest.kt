// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.model.NotificationKind

@RunWith(RobolectricTestRunner::class)
class SmallIconTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `each kind of notification has a status bar icon of its own that draws`() {
        val kinds = listOf(
            NotificationKind.Favourite,
            NotificationKind.Reblog,
            NotificationKind.Follow,
            NotificationKind.Mention,
            NotificationKind.Poll,
            NotificationKind.Update,
            NotificationKind.ModerationWarning,
        )
        val icons = kinds.map(::smallIcon)
        assertEquals(kinds.size, icons.toSet().size)
        icons.forEach { assertNotNull(ContextCompat.getDrawable(context, it)) }
    }

    @Test
    fun `someone joining Bluesky with the starter pack is told like a follow, on the follows channel`() {
        val kind = NotificationKind.StarterPackJoined
        assertEquals(smallIcon(NotificationKind.Follow), smallIcon(kind))
        assertEquals(NoticeChannel.Follows, NoticeChannel.of(kind))
        assertEquals(
            "Bob joined Bluesky through your starter pack",
            NotificationText.summary(context.resources, kind, "Bob", others = 0),
        )
    }

    @Test
    fun `a story reaction is told like a favourite, a story reply and a photo tag like a mention`() {
        assertEquals(NoticeChannel.Favourites, NoticeChannel.of(NotificationKind.StoryReaction))
        assertEquals(NoticeChannel.Mentions, NoticeChannel.of(NotificationKind.StoryComment))
        assertEquals(NoticeChannel.Mentions, NoticeChannel.of(NotificationKind.Tagged))
        assertEquals(smallIcon(NotificationKind.Mention), smallIcon(NotificationKind.Tagged))
        assertEquals(
            "Bob tagged you in a photo",
            NotificationText.summary(context.resources, NotificationKind.Tagged, "Bob", others = 0),
        )
    }

    @Test
    fun `a favorite and an answer to a short are told in the web's words`() {
        mapOf(
            NotificationKind.Favourite to "Bob favorited your post",
            NotificationKind.StoryReaction to "Bob reacted to your short",
            NotificationKind.StoryComment to "Bob replied to your short",
            NotificationKind.BlueskyRepostLiked to "Bob favorited your repost on Bluesky",
        ).forEach { (kind, told) ->
            assertEquals(told, NotificationText.summary(context.resources, kind, "Bob", others = 0))
        }
    }
}
