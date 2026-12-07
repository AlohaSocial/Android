// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.model.BlueskyHandle
import social.aloha.core.model.NotificationKind
import social.aloha.core.model.TimelineSource
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Authentication
import social.aloha.core.network.Body
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem

private fun <T> ApiRequest<T>.value(body: String): T = decoder.decode(AlohaJson, body).value

private fun ApiRequest<*>.form(): List<QueryItem> = (endpoint.body as? Body.Form)?.fields.orEmpty()

class BlueskyEndpointsTest {
    @Test
    fun `every bridge route goes out on the Nextcloud session`() {
        val requests = listOf(
            BlueskyEndpoints.feeds(),
            BlueskyEndpoints.addFeed("at://x"),
            BlueskyEndpoints.removeFeed("at://x"),
            BlueskyEndpoints.identity(),
            BlueskyEndpoints.setActive(true),
            BlueskyEndpoints.setPublishBlocks(false),
            BlueskyEndpoints.setHandle("ada.example"),
            BlueskyEndpoints.clearHandle(),
            BlueskyEndpoints.followFrom("ada.bsky.social"),
            BlueskyDiscoveryEndpoints.trends(),
            BlueskyDiscoveryEndpoints.suggestions(),
            BlueskyDiscoveryEndpoints.starterPack("at://p"),
            BlueskyDiscoveryEndpoints.followStarterPack("at://p", listOf("did:a"), feeds = true),
            ModerationListEndpoints.list(),
            TimelineEndpoints.timeline(TimelineSource.Bluesky("at://f")),
        )
        requests.forEach { assertEquals(Authentication.NextcloudSession, it.endpoint.authentication, it.endpoint.path) }
    }

    @Test
    fun `a feed is removed and a list unsubscribed by query, since Nextcloud reads no DELETE body`() {
        val feed = BlueskyEndpoints.removeFeed("at://f").endpoint
        assertEquals(HttpMethod.DELETE, feed.method)
        assertEquals(listOf(QueryItem("uri", "at://f")), feed.query)
        assertEquals(listOf(QueryItem("uri", "at://l")), ModerationListEndpoints.unsubscribe("at://l").endpoint.query)
    }

    @Test
    fun `switches go as 1 or 0, and a starter pack's people as dids and feeds once`() {
        assertEquals(listOf(QueryItem("active", "0")), BlueskyEndpoints.setActive(false).form())
        val follow =
            BlueskyDiscoveryEndpoints.followStarterPack("at://p", listOf("did:a", "did:b"), feeds = false).form()
        assertEquals(
            listOf(
                QueryItem("pack", "at://p"),
                QueryItem("dids[]", "did:a"),
                QueryItem("dids[]", "did:b"),
                QueryItem("feeds", "0"),
            ),
            follow,
        )
    }

    @Test
    fun `a Bluesky feed reads as a timeline of its own route, by feed`() {
        val endpoint = TimelineEndpoints.timeline(TimelineSource.Bluesky("at://f")).endpoint
        assertEquals("api/v1/timelines/bluesky", endpoint.path)
        assertEquals("at://f", endpoint.query.first { it.name == "feed" }.value)
    }

    @Test
    fun `feeds decode wrapped, with lists told apart and ones without an address dropped`() {
        val feeds = BlueskyEndpoints.feeds().value(
            """{"feeds":[{"uri":"at://a","type":"feed","name":"Cats","creator":"ada.bsky.social","pinned":true},""" +
                """{"uri":"at://b","type":"list","name":""},{"name":"none"}]}""",
        )
        assertEquals(listOf("at://a", "at://b"), feeds.map { it.uri })
        assertTrue(feeds[0].pinned)
        assertFalse(feeds[0].list)
        assertTrue(feeds[1].list)
        assertEquals("at://b", feeds[1].title)
    }

    @Test
    fun `an identity keeps its handles and leaves publish_blocks out where the answer does`() {
        val body = """{"handle":"ada.example","did":"did:plc:1","url":"https://bsky.app/profile/ada.example",""" +
            """"active":true,"assigned_handle":"ada.cloud.example","custom_handle":"ada.example",""" +
            """"custom_handle_broken":true}"""
        val identity = BlueskyEndpoints.setHandle("ada.example").value(body)
        assertEquals("ada.cloud.example", identity.assignedHandle)
        assertTrue(identity.customHandleBroken)
        assertNull(identity.publishBlocks)
        assertEquals(true, BlueskyEndpoints.identity().value("""{"handle":"a","publish_blocks":1}""").publishBlocks)
    }

    @Test
    fun `starter pack members decode as people or as accounts`() {
        val pack = BlueskyDiscoveryEndpoints.starterPack("at://p").value(
            """{"pack":{"uri":"at://p","name":"Cats","joined":"12",""" +
                """"creator":{"did":"did:c","handle":"c.bsky.social"},""" +
                """"members":[{"did":"did:a","handle":"a.bsky.social","name":"Ada"},""" +
                """{"id":"did:b","acct":"b.bsky.social","display_name":"Bea"},{"name":"nobody"}],""" +
                """"feeds":[{"uri":"at://f","type":"feed"}]}}""",
        )
        assertEquals(12, pack.joined)
        assertEquals(listOf("Ada", "Bea"), pack.members.map { it.displayName })
        assertEquals("did:b", pack.members[1].did)
        assertEquals("c.bsky.social", pack.creator?.handle)
        assertEquals(1, pack.feeds.size)
    }

    @Test
    fun `moderation lists decode bare, a block told from a mute`() {
        val lists = ModerationListEndpoints.list().value(
            """[{"uri":"at://l","name":"Spam","kind":"block","accounts":3},{"uri":"at://m","kind":"mute"}]""",
        )
        assertTrue(lists[0].block)
        assertFalse(lists[1].block)
        assertEquals("at://m", lists[1].name)
    }

    @Test
    fun `the bridge's other Bluesky kinds are known, and none groups`() {
        val kinds = listOf("repost_liked", "repost_reposted", "verified", "unverified").map {
            NotificationKind.fromWire("bluesky:$it")
        }
        assertEquals(
            listOf(
                NotificationKind.BlueskyRepostLiked,
                NotificationKind.BlueskyRepostReposted,
                NotificationKind.BlueskyVerified,
                NotificationKind.BlueskyUnverified,
            ),
            kinds,
        )
        assertFalse(kinds.any { it.groups })
    }

    @Test
    fun `a local account's page gives its Bluesky handle, or none`() {
        val handle = BlueskyDiscoveryEndpoints.handleOf("ada").value(
            """{"id":"1","bluesky":{"handle":"ada.cloud.example","did":"did:plc:1","active":false}}""",
        )
        assertEquals(BlueskyHandle("ada.cloud.example", "did:plc:1", null, false), handle)
        assertFalse(checkNotNull(handle).showable)
        assertNull(BlueskyDiscoveryEndpoints.handleOf("bob").value("""{"id":"2","bluesky":null}"""))
        assertEquals(Authentication.None, BlueskyDiscoveryEndpoints.handleOf("ada").endpoint.authentication)
    }
}
