// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.model.AllowedInteractions
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.ModerationWarning
import social.aloha.core.model.NotificationKind
import social.aloha.core.model.ReplyApproval
import social.aloha.core.model.SeveranceEvent
import social.aloha.core.model.Status
import social.aloha.core.model.StatusArticle
import social.aloha.core.model.StatusEvent
import social.aloha.core.model.TaggedPerson
import social.aloha.core.model.TimelineSource
import social.aloha.core.model.Visibility
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.Decoded
import social.aloha.core.network.endpoints.AccountEndpoints
import social.aloha.core.network.endpoints.InstanceEndpoints
import social.aloha.core.network.endpoints.NotificationEndpoints
import social.aloha.core.network.endpoints.NotificationFilteringEndpoints
import social.aloha.core.network.endpoints.ServerSwitchEndpoints
import social.aloha.core.network.endpoints.StatusEndpoints
import social.aloha.core.network.endpoints.TimelineEndpoints

private fun <T> ApiRequest<T>.decode(body: String): Decoded<T> = decoder.decode(AlohaJson, body)

private const val ACCOUNT = """{"id": 1790000000000000001, "username": "alice", "acct": "alice", "avatar": ""}"""

private fun status(extra: String = "", id: String = "1"): String =
    """{"id": "$id", "created_at": "2026-09-28T10:00:00.000Z", "account": $ACCOUNT, "visibility": "public" $extra}"""

private fun media(json: String) = status(""", "media_attachments": [$json]""")

class DtoDecodingTest {
    private fun decodeStatus(json: String): Status = StatusEndpoints.status("1").decode(json).value

    @Test
    fun `a reply the conversation's author hid says so in the context asked with hidden replies`() {
        val request = StatusEndpoints.context("1", withHidden = true)
        assertEquals("true", request.endpoint.query.single { it.name == "with_hidden" }.value)
        assertTrue(StatusEndpoints.context("1").endpoint.query.isEmpty())
        val reply = status(""", "hidden_by_author": true, "can_hide": true""", id = "2")
        val context = request.decode("""{"ancestors": [${status()}], "descendants": [$reply]}""").value
        assertEquals(true, context.descendants.single().hiddenByAuthor)
        assertEquals(true, context.descendants.single().canHide)
        assertNull(context.ancestors.single().hiddenByAuthor)
    }

    @Test
    fun `a post says whether it was made with AI, and the switch that hides such posts reads hide`() {
        assertEquals(true, decodeStatus(status(""", "ai_generated": true""")).aiGenerated)
        assertNull(decodeStatus(status()).aiGenerated)
        assertTrue(ServerSwitchEndpoints.aiContentHidden().decode("""{"hide": true}""").value)
        assertFalse(ServerSwitchEndpoints.hideAiContent(false).decode("""{"hide": false}""").value)
    }

    @Test
    fun `who may send direct messages reads from, and an unknown answer is none of the choices`() {
        val asked = ServerSwitchEndpoints.directMessages()
        assertEquals(DirectMessagesFrom.Following, asked.decode("""{"from": "following"}""").value)
        assertNull(asked.decode("""{"from": "mutuals"}""").value)
        val change = ServerSwitchEndpoints.allowDirectMessages(DirectMessagesFrom.NoOne).endpoint.body
        assertEquals("none", (change as Body.Form).fields.single { it.name == "from" }.value)
    }

    @Test
    fun `the policy carries Aloha Social's notice, and the allowed senders are accounts`() {
        val policy = NotificationFilteringEndpoints.policy(v2 = true)
        assertTrue(policy.decode("""{"for_new_accounts": "filter", "notice": true}""").value.notice)
        assertFalse(policy.decode("""{}""").value.notice)
        assertEquals("alice", NotificationFilteringEndpoints.allowed().decode("[$ACCOUNT]").value.single().acct)
    }

    @Test
    fun `a reply's approval and what the author's server allows are read, and silence allows`() {
        val extra = """, "reply_approval": {"policy": "", "state": "pending"},
            "interaction_policy": {"like": false}"""
        val status = decodeStatus(status(extra))
        assertEquals(ReplyApproval.Pending, status.replyApproval)
        assertEquals(AllowedInteractions(like = false), status.allowed)
        assertNull(decodeStatus(status()).allowed)
    }

    @Test
    fun `an account with an empty avatar has none, and a numeric id keeps every digit`() {
        val account = decodeStatus(status()).account
        assertNull(account.avatar)
        assertEquals("1790000000000000001", account.id)
    }

    @Test
    fun `what quoting a post comes to for the reader is read from quote_approval, and a stray shape is ignored`() {
        val approval = """, "quote_approval": {"automatic": [], "manual": ["public"], "current_user": "manual"}"""
        assertEquals("manual", decodeStatus(status(approval)).quoteApproval)
        assertEquals(null, decodeStatus(status(""", "quote_approval": "public"""")).quoteApproval)
    }

    @Test
    fun `a placeholder header is no header, a picture the account set is kept`() {
        fun account(json: String) = decodeStatus("""{"id": "1", "account": {"id": "2", "username": "alice", $json}}""")
            .account
        val placeholder = "https://cloud.example/apps-extra/social/img/header-missing.png"
        assertNull(account(""""header": "$placeholder", "header_default": true""").header)
        val chosen = "https://cloud.example/index.php/apps/social/media/02aa6a9a.png"
        assertEquals(chosen, account(""""header": "$chosen", "header_default": false""").header)
        assertNull(account(""""header": "https://mastodon.example/headers/original/missing.png"""").header)
        val uploadedAsMissing = "https://pleroma.example/media/5f1c/missing.png"
        assertEquals(uploadedAsMissing, account(""""header": "$uploadedAsMissing"""").header)
    }

    @Test
    fun `an avatar the server stands in with is marked, and one without the flag is the account's own`() {
        fun account(json: String) = decodeStatus("""{"id": "1", "account": {"id": "2", "username": "alice", $json}}""")
            .account
        val route = "https://cloud.example/index.php/avatar/alice/128"
        val generated = account(""""avatar": "$route", "avatar_default": true""")
        assertEquals(route, generated.avatar)
        assertTrue(generated.avatarDefault)
        assertFalse(account(""""avatar": "https://mastodon.example/a.png"""").avatarDefault)
    }

    @Test
    fun `a small avatar is drawn where the server sends one, the avatar where it does not`() {
        fun account(json: String) = decodeStatus("""{"id": "1", "account": {"id": "2", "username": "alice", $json}}""")
            .account
        val original = "https://cloud.example/index.php/apps/social/media/1b2c.jpeg"
        val thumbnail = "https://cloud.example/index.php/apps/social/media/1b2c-resized.webp"
        val social = account(""""avatar": "$original", "avatar_static": "$original", "avatar_small": "$thumbnail"""")
        assertEquals(original, social.avatar)
        assertEquals(thumbnail, social.smallAvatar)
        val mastodon = account(""""avatar": "https://mastodon.example/a.png"""")
        assertNull(mastodon.avatarSmall)
        assertEquals("https://mastodon.example/a.png", mastodon.smallAvatar)
        assertNull(account(""""avatar": "", "avatar_small": """"").smallAvatar)
    }

    @Test
    fun `hidden followers and following are read at the top and in source, and an account without them says nothing`() {
        val credentials = AccountEndpoints.verifyCredentials().decode(
            """{"id": "1", "username": "alice", "hide_collections": true,
                "source": {"privacy": "public", "hide_collections": true}}""",
        ).value
        assertEquals(true, credentials.hideCollections)
        assertEquals(true, credentials.source?.hideCollections)
        val embedded = decodeStatus(status()).account
        assertNull(embedded.hideCollections)
        val mastodonRemote = decodeStatus("""{"id": "1", "account": {"id": "2", "hide_collections": null}}""").account
        assertNull(mastodonRemote.hideCollections)
    }

    @Test
    fun `an account without acct falls back to its username`() {
        val s = decodeStatus("""{"id": "1", "account": {"id": "2", "username": "bob", "avatar": null}}""")
        assertEquals("bob", s.account.acct)
        assertNull(s.account.avatar)
    }

    @Test
    fun `nextcloud social's null reblog, empty reactions and null place decode as absent`() {
        val s = decodeStatus(status(""", "reblog": null, "reactions": [], "place": null"""))
        assertNull(s.reblog)
        assertEquals(emptyList<Any>(), s.reactions)
        assertNull(s.place)
    }

    @Test
    fun `the people tagged in a photo decode as accounts or bare handles`() {
        val s = decodeStatus(
            status(""", "tagged_people": [{"id": "7", "acct": "ana@cloud.example", "display_name": "Ana"}, "ben"]"""),
        )
        assertEquals(listOf(TaggedPerson("7", "ana@cloud.example", "Ana"), TaggedPerson("ben", "ben")), s.taggedPeople)
        assertEquals(emptyList<TaggedPerson>(), decodeStatus(status()).taggedPeople)
    }

    @Test
    fun `a long-form post carries its title, and a blank or malformed one is absent`() {
        val s = decodeStatus(status(""", "article": {"title": "On tides", "type": "Page"}"""))
        assertEquals(StatusArticle("On tides", "Page"), s.article)
        assertNull(decodeStatus(status()).article)
        assertNull(decodeStatus(status(""", "article": null""")).article)
        assertNull(decodeStatus(status(""", "article": {"title": "", "type": "Article"}""")).article)
        assertNull(decodeStatus(status(""", "article": {"title": "  ", "type": "Article"}""")).article)
        assertNull(decodeStatus(status(""", "article": "On tides"""")).article)
        assertEquals(StatusArticle("On tides"), decodeStatus(status(""", "article": {"title": "On tides"}""")).article)
    }

    @Test
    fun `an event post carries when and where, and a start the app cannot read is left out`() {
        val s = decodeStatus(
            status(
                """, "event": {"name": "Harbour clean-up", "start_time": "2026-11-02T18:00:00Z",""" +
                    """ "end_time": null, "location": "Pier 4"}""",
            ),
        )
        assertEquals(StatusEvent("Harbour clean-up", Instant.parse("2026-11-02T18:00:00Z"), null, "Pier 4"), s.event)
        assertNull(decodeStatus(status()).event)
        val unread = decodeStatus(status(""", "event": {"name": "Later", "start_time": "soon", "location": ""}"""))
        assertEquals(StatusEvent("Later", null, null, ""), unread.event)
    }

    @Test
    fun `an event's status is read, and one the app does not know is left out`() {
        fun eventStatus(value: String): StatusEvent.Status? = decodeStatus(
            status(""", "event": {"name": "x", "start_time": null, "location": "", "status": "$value"}"""),
        ).event?.status
        assertEquals(StatusEvent.Status.Cancelled, eventStatus("cancelled"))
        assertEquals(StatusEvent.Status.Tentative, eventStatus("tentative"))
        assertEquals(StatusEvent.Status.Confirmed, eventStatus("confirmed"))
        assertNull(eventStatus("postponed"))
    }

    @Test
    fun `an event's sign-up page is read trimmed, and an empty or odd one is none`() {
        fun participation(json: String): String? = decodeStatus(
            status(""", "event": {"name": "x", "location": "", "participation_url": $json}"""),
        ).event?.participationUrl
        assertEquals(
            "https://mobilizon.example/events/1/join",
            participation("\"https://mobilizon.example/events/1/join\""),
        )
        assertEquals("https://mobilizon.example/join", participation("\" https://mobilizon.example/join \""))
        assertNull(participation("\"\""))
        // a value that is no string drops the link, not the event
        val odd = decodeStatus(status(""", "event": {"name": "x", "location": "", "participation_url": []}"""))
        assertEquals("x", odd.event?.name)
        assertNull(odd.event?.participationUrl)
        assertNull(decodeStatus(status(""", "event": {"name": "x", "location": ""}""")).event?.participationUrl)
    }

    @Test
    fun `media meta from a fork as an empty array leaves the dimensions absent`() {
        val s = decodeStatus(media("""{"id": 5, "type": "video", "url": "https://x/v.mp4", "meta": []}"""))
        val attachment = s.mediaAttachments.single()
        assertEquals(AttachmentKind.Video, attachment.type)
        assertNull(attachment.meta)
        assertNull(attachment.aspectRatio)
    }

    @Test
    fun `an empty original from a server without ffmpeg defers classification and is not a failure`() {
        val json = media("""{"id": "5", "type": "video", "meta": {"original": [], "focus": {"x": 0.1, "y": -0.2}}}""")
        val decoded = StatusEndpoints.status("1").decode(json)
        assertTrue(decoded.failures.isEmpty())
        val meta = decoded.value.mediaAttachments.single().meta
        assertNotNull(meta)
        assertNull(meta?.original)
        assertEquals(0.1, meta?.focus?.x)
    }

    @Test
    fun `unknown enum values decode rather than fail and visibility fails closed`() {
        val json = media("""{"id": "5", "type": "hologram"}""").replace("\"public\"", "\"local_only\"")
        val s = decodeStatus(json)
        assertEquals(AttachmentKind.Unknown, s.mediaAttachments.single().type)
        assertEquals(Visibility.Unknown, s.visibility)
        assertEquals(Visibility.Unknown, decodeStatus("""{"id": "1", "account": $ACCOUNT}""").visibility)
    }

    @Test
    fun `a quote decodes from the wrapper and from the bare status`() {
        val wrapper = """{"state": "accepted", "quoted_status": ${status(id = "9")}}"""
        val wrapped = decodeStatus(status(""", "quote": $wrapper"""))
        assertEquals("accepted", wrapped.quote?.state)
        assertEquals("9", wrapped.quotedStatus?.id)
        val bare = decodeStatus(status(""", "quote": ${status(id = "8")}"""))
        assertNull(bare.quote?.state)
        assertEquals("8", bare.quotedStatus?.id)
        assertNull(decodeStatus(status(""", "quote": "nonsense"""")).quote)
    }

    @Test
    fun `a malformed status drops from its page but still counts toward the raw count`() {
        val page = "[${status()}, {\"id\": \"2\"}, ${status(id = "3")}]"
        val decoded = TimelineEndpoints.timeline(TimelineSource.Home).decode(page)
        assertEquals(listOf("1", "3"), decoded.value.map { it.id })
        assertEquals(3, decoded.rawCount)
        assertEquals(listOf(1), decoded.failures.map { it.index })
    }

    @Test
    fun `a malformed nested attachment is dropped and recorded without failing the status`() {
        val json = status(""", "media_attachments": [{"type": "image"}, {"id": "6", "type": "image"}]""")
        val decoded = StatusEndpoints.status("1").decode(json)
        assertEquals(listOf("6"), decoded.value.mediaAttachments.map { it.id })
        assertEquals(1, decoded.failures.size)
    }

    @Test
    fun `a video status carries PeerTube's labelled facts and chapters in either form`() {
        val video = """, "video": {"views": "12", "category": {"id": 3, "label": "Travels"}, "licence": "CC-BY",
            "download": 0, "chapters": [{"start": 0, "title": "Intro"}, {"start": "1:02", "title": "Middle"},
            {"start": "soon", "title": "x"}]}"""
        val details = decodeStatus(status(video)).video
        assertEquals(12, details?.views)
        assertEquals("Travels", details?.category)
        assertEquals("CC-BY", details?.licence)
        assertEquals(false, details?.download)
        assertEquals(listOf(0.0, 62.0), details?.chapters?.map { it.start })
    }

    @Test
    fun `a card of an empty object is no card`() {
        assertNull(StatusEndpoints.card("1").decode("{}").value)
        val card = StatusEndpoints.card("1").decode("""{"url": "https://a.test", "title": "Title"}""").value
        assertEquals("Title", card?.title)
    }

    @Test
    fun `live feeds a server disables are not offered, and a server that says nothing keeps them`() {
        val social = """{"domain":"mastodon.social","configuration":{"timelines_access":
            {"live_feeds":{"local":"disabled","remote":"disabled"},"hashtag_feeds":{"local":"public"}}}}"""
        val members = """{"domain":"m.test","configuration":
            {"timelines_access":{"live_feeds":{"local":"authenticated"}}}}"""
        val older = """{"domain":"cloud.test","configuration":{}}"""
        InstanceEndpoints.v2().decode(social).value.let {
            assertFalse(it.localFeed)
            assertFalse(it.federatedFeed)
        }
        InstanceEndpoints.v2().decode(members).value.let {
            assertTrue(it.localFeed)
            assertTrue(it.federatedFeed)
        }
        assertTrue(InstanceEndpoints.v2().decode(older).value.localFeed)
    }

    @Test
    fun `both spellings of the streaming url are read`() {
        val modern = """{"domain":"m.test","configuration":{"urls":{"streaming":"wss://m.test/s"}}}"""
        val legacy = """{"domain":"m.test","configuration":{"urls":{"streaming_api":"wss://m.test/s"}}}"""
        assertTrue(InstanceEndpoints.v2().decode(modern).value.hasStreaming)
        assertTrue(InstanceEndpoints.v2().decode(legacy).value.hasStreaming)
    }

    @Test
    fun `an empty urls object and an empty vapid key mean no streaming and no push`() {
        val body = """{"domain":"cloud.test","configuration":{"urls":{},"vapid":{"public_key":""}}}"""
        val instance = InstanceEndpoints.v2().decode(body).value
        assertFalse(instance.hasStreaming)
        assertFalse(instance.hasWebPush)
    }

    @Test
    fun `v1 and v2 produce the same limits, including a video ceiling beyond 2 GiB`() {
        val configuration = """"configuration":{"statuses":{"max_characters":5000,"max_media_attachments":4},
            "media_attachments":{"image_size_limit":10485760,"video_size_limit":2147483648}}"""
        val v1 = InstanceEndpoints.v1().decode("""{"uri":"cloud.test",$configuration}""").value
        val v2 = InstanceEndpoints.v2().decode("""{"domain":"cloud.test",$configuration}""").value
        assertEquals(v1.limits, v2.limits)
        assertEquals(10L * 1024 * 1024, v2.limits.imageSizeLimit)
        assertEquals(2048L * 1024 * 1024, v2.limits.sizeLimit("video/mp4"))
        assertEquals(5000, v2.limits.maxStatusCharacters)
    }

    @Test
    fun `a user count of 0, which a server hiding its counts sends, is no count`() {
        val v1 = InstanceEndpoints.v1()
        val hidden = """{"uri":"x","stats":{"user_count":0,"status_count":0,"domain_count":3}}"""
        assertNull(v1.decode(hidden).value.userCount)
        assertEquals(12, v1.decode("""{"uri":"x","stats":{"user_count":12}}""").value.userCount)
        val v2 = InstanceEndpoints.v2()
        assertNull(v2.decode("""{"domain":"x","usage":{"users":{"active_month":0}}}""").value.userCount)
        assertEquals(7, v2.decode("""{"domain":"x","usage":{"users":{"active_month":7}}}""").value.userCount)
        assertNull(v2.decode("""{"domain":"x"}""").value.userCount)
    }

    @Test
    fun `the sign-up is read from both versions, and only v2 names its page`() {
        val v1 = InstanceEndpoints.v1().decode("""{"uri":"x","registrations":true,"approval_required":true}""").value
        assertTrue(v1.registrationsEnabled)
        assertTrue(v1.approvalRequired)
        assertNull(v1.registrationsUrl)
        assertFalse(InstanceEndpoints.v1().decode("""{"uri":"x"}""").value.registrationsEnabled)
        val v2 = InstanceEndpoints.v2()
        val open = """{"domain":"x","registrations":{"enabled":true,"approval_required":false,""" +
            """"url":"https://x/apps/social/signup"}}"""
        v2.decode(open).value.let {
            assertTrue(it.registrationsEnabled)
            assertFalse(it.approvalRequired)
            assertEquals("https://x/apps/social/signup", it.registrationsUrl)
        }
        val closed = """{"domain":"x","registrations":{"enabled":false,"approval_required":true,"url":null}}"""
        v2.decode(closed).value.let {
            assertFalse(it.registrationsEnabled)
            assertTrue(it.approvalRequired)
            assertNull(it.registrationsUrl)
        }
        assertNull(v2.decode("""{"domain":"x","registrations":{"enabled":true}}""").value.registrationsUrl)
        assertNull(v2.decode("""{"domain":"x"}""").value.registrationsUrl)
    }

    @Test
    fun `one odd configuration block leaves only its own limits at the defaults`() {
        val body = """{"domain":"x","configuration":{"statuses":[],"polls":{"max_options":8}}}"""
        val instance = InstanceEndpoints.v2().decode(body).value
        assertEquals(500, instance.limits.maxStatusCharacters)
        assertEquals(8, instance.limits.maxPollOptions)
    }

    @Test
    fun `grouped notifications count their groups as the page`() {
        val first = """{"group_key": "favourite-1", "notifications_count": 2, "type": "favourite",
            "most_recent_notification_id": 7, "sample_account_ids": [1790000000000000001]}"""
        val second = """{"group_key": "x", "type": "story:react", "most_recent_notification_id": "8"}"""
        val body = """{"accounts": [$ACCOUNT], "statuses": [], "notification_groups": [$first, $second]}"""
        val decoded = NotificationEndpoints.grouped().decode(body)
        val groups = decoded.value.notificationGroups
        assertEquals(2, decoded.rawCount)
        assertEquals("7", groups[0].mostRecentNotificationId)
        assertEquals(listOf("1790000000000000001"), groups[0].sampleAccountIds)
        assertEquals(NotificationKind.Unknown, groups[1].type)
        assertNotNull(decoded.value.account("1790000000000000001"))
    }

    @Test
    fun `someone joining Bluesky with the reader's starter pack names who, and no post`() {
        val body = """[{"id": "9", "type": "bluesky:starterpack_joined", "created_at": "2026-10-20T10:00:00.000Z",
            "status": null, "account": $ACCOUNT}]"""
        val notification = NotificationEndpoints.flat().decode(body).value.single()
        assertEquals(NotificationKind.StarterPackJoined, notification.type)
        assertEquals("1790000000000000001", notification.account.id)
        assertNull(notification.status)
        assertFalse(notification.type.groups)
    }

    @Test
    fun `a group says why follows were cut, and what a moderator warned about`() {
        val severed = """{"group_key": "s", "type": "severed_relationships", "most_recent_notification_id": "9",
            "event": {"id": "1", "type": "domain_block", "target_name": "spam.example"}}"""
        val warned = """{"group_key": "w", "type": "moderation_warning", "most_recent_notification_id": "10",
            "moderation_warning": {"id": "4", "action": "silence", "text": "Use content warnings."}}"""
        val body = """{"accounts": [], "statuses": [], "notification_groups": [$severed, $warned]}"""
        val groups = NotificationEndpoints.grouped().decode(body).value.notificationGroups
        assertEquals(SeveranceEvent("domain_block", "spam.example"), groups[0].severance)
        assertEquals(ModerationWarning("4", "silence", "Use content warnings."), groups[1].warning)
    }

    @Test
    fun `a relationship that does not mention reblogs shows them`() {
        val json = """{"id": 3, "following": "true"}"""
        val relationship = AlohaJson.decodeFromString(RelationshipDto.serializer(), json).toDomain()
        assertTrue(relationship.showingReblogs)
        assertTrue(relationship.following)
    }

    @Test
    fun `the nextcloud theme is read from the OCS envelope and normalised`() {
        val theming = """{"name": "Cloud", "color": "#0082C9", "color-element-dark": "abc", "color-text": 12}"""
        val body = """{"ocs": {"meta": {}, "data": {"capabilities": {"core": {}, "theming": $theming}}}}"""
        val theme = AlohaJson.decodeFromString(OcsCapabilitiesDto.serializer(), body).theming?.toDomain()
        assertEquals("Cloud", theme?.name)
        assertEquals("#0082c9", theme?.colourHex)
        assertEquals("#aabbcc", theme?.elementDarkHex)
        assertNull(theme?.textHex)
        val broken = AlohaJson.decodeFromString(OcsCapabilitiesDto.serializer(), """{"ocs": {"data": []}}""")
        assertNull(broken.theming)
    }

    @Test
    fun `markers are an object keyed by timeline and empty for a new account`() {
        val json = """{"home": {"last_read_id": 1790637085797595891, "version": 2}}"""
        val set = AlohaJson.decodeFromString(MarkerSetDto.serializer(), json).toDomain()
        assertEquals("1790637085797595891", set.home?.lastReadId)
        assertNull(set.notifications)
        assertNull(AlohaJson.decodeFromString(MarkerSetDto.serializer(), "{}").toDomain().home)
    }
}
