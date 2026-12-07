// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import kotlinx.serialization.json.JsonElement
import social.aloha.core.model.BlueskyFeed
import social.aloha.core.model.BlueskyHandle
import social.aloha.core.model.BlueskyIdentity
import social.aloha.core.model.BlueskyPerson
import social.aloha.core.model.BlueskyStarterPack
import social.aloha.core.model.BlueskyTrend
import social.aloha.core.model.ModerationList
import social.aloha.core.model.StarterPackFollow
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Authentication
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.decoding.ListOrMemberSerializer
import social.aloha.core.network.dto.AccountInfoDto
import social.aloha.core.network.dto.BlueskyFeedDto
import social.aloha.core.network.dto.BlueskyFeedEnvelopeDto
import social.aloha.core.network.dto.BlueskyIdentityDto
import social.aloha.core.network.dto.BlueskyPersonDto
import social.aloha.core.network.dto.BlueskyStarterPackEnvelopeDto
import social.aloha.core.network.dto.BlueskyTrendDto
import social.aloha.core.network.dto.ModerationListDto
import social.aloha.core.network.dto.PublishBlocksDto
import social.aloha.core.network.dto.StarterPackFollowDto
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.repeatedQuery
import social.aloha.core.network.request

private val SESSION = Authentication.NextcloudSession
private const val BASE = "api/v1/social/bluesky"

private fun Boolean.asFlag(): String = if (this) "1" else "0"

private fun form(vararg items: Pair<String, String>): Body = Body.Form(items.map { QueryItem(it.first, it.second) })

/**
 * Aloha Social's bridge to Bluesky, the routes the reader can use from an app: every one takes the
 * Nextcloud session, answers 404 while the server has Bluesky off and 403 `account-not-set-up` with a
 * `setup_url` where the reader's account is not set up. Moving an account, recovery, labelers and
 * Bluesky app passwords stay on the web, as several need a password confirmation an app password
 * cannot give.
 */
public object BlueskyEndpoints {
    public fun feeds(): ApiRequest<List<BlueskyFeed>> = feedList(Endpoint("$BASE/feeds", authentication = SESSION))

    public fun suggestedFeeds(): ApiRequest<List<BlueskyFeed>> =
        feedList(Endpoint("$BASE/feeds/suggested", authentication = SESSION))

    /** Keeps [feed], a bsky.app address or an `at://` URI; 422 with the reason where it cannot be read. */
    public fun addFeed(feed: String): ApiRequest<BlueskyFeed?> = request(
        Endpoint("$BASE/feeds", HttpMethod.POST, body = form("feed" to feed), authentication = SESSION),
        BlueskyFeedEnvelopeDto.serializer(),
    ) { it.feed?.toDomain() }

    public fun removeFeed(uri: String): ApiRequest<JsonElement> = request(
        Endpoint("$BASE/feeds", HttpMethod.DELETE, query = listOf(QueryItem("uri", uri)), authentication = SESSION),
        JsonElement.serializer(),
    ) { it }

    /** The reader's identity on Bluesky; 404 where it is not published there. */
    public fun identity(): ApiRequest<BlueskyIdentity> = identity(Endpoint("$BASE/identity", authentication = SESSION))

    /** Switches the reader's presence on Bluesky; off signs every Bluesky app out. */
    public fun setActive(active: Boolean): ApiRequest<BlueskyIdentity> = identity(
        Endpoint("$BASE/state", HttpMethod.POST, body = form("active" to active.asFlag()), authentication = SESSION),
    )

    public fun setPublishBlocks(publish: Boolean): ApiRequest<Boolean> = request(
        Endpoint(
            "$BASE/publish-blocks",
            HttpMethod.POST,
            body = form("publish" to publish.asFlag()),
            authentication = SESSION,
        ),
        PublishBlocksDto.serializer(),
    ) { it.publishBlocks }

    /** A handle on the reader's own domain; it needs a password confirmation, so an app password gets 403. */
    public fun setHandle(handle: String): ApiRequest<BlueskyIdentity> = identity(
        Endpoint("$BASE/handle", HttpMethod.POST, body = form("handle" to handle), authentication = SESSION),
    )

    /** Back to the handle the server assigned. */
    public fun clearHandle(): ApiRequest<BlueskyIdentity> =
        identity(Endpoint("$BASE/handle", HttpMethod.DELETE, authentication = SESSION))

    /**
     * Follows whoever [account], a Bluesky handle or DID, follows, through the import queue (kind
     * `bluesky_follows`); 422 `import-in-progress` while one runs.
     */
    public fun followFrom(account: String): ApiRequest<JsonElement> = request(
        Endpoint("$BASE/follow-from", HttpMethod.POST, body = form("account" to account), authentication = SESSION),
        JsonElement.serializer(),
    ) { it }

    private fun feedList(endpoint: Endpoint): ApiRequest<List<BlueskyFeed>> =
        request(endpoint, ListOrMemberSerializer(BlueskyFeedDto.serializer(), "feeds")) { list ->
            list.mapNotNull { it.toDomain() }
        }

    private fun identity(endpoint: Endpoint): ApiRequest<BlueskyIdentity> =
        request(endpoint, BlueskyIdentityDto.serializer()) { it.toDomain() }
}

/** What the bridge finds on Bluesky for the reader: suggestions, trends and starter packs. */
public object BlueskyDiscoveryEndpoints {
    public fun trends(): ApiRequest<List<BlueskyTrend>> = request(
        Endpoint("$BASE/trends", authentication = SESSION),
        ListOrMemberSerializer(BlueskyTrendDto.serializer(), "trends"),
    ) { list -> list.mapNotNull { it.toDomain() } }

    public fun suggestions(): ApiRequest<List<BlueskyPerson>> = request(
        Endpoint("$BASE/suggestions", authentication = SESSION),
        ListOrMemberSerializer(BlueskyPersonDto.serializer(), "accounts"),
    ) { list -> list.mapNotNull { it.toDomain() } }

    /** A starter pack by its bsky.app address or `at://` URI. */
    public fun starterPack(pack: String): ApiRequest<BlueskyStarterPack> = request(
        Endpoint("$BASE/starter-pack", query = listOf(QueryItem("pack", pack)), authentication = SESSION),
        BlueskyStarterPackEnvelopeDto.serializer(),
    ) { it.pack.toDomain() }

    /** Follows [dids] of [pack], at most [FOLLOW_BATCH] at a time; [feeds] keeps the pack's feeds too. */
    public fun followStarterPack(pack: String, dids: List<String>, feeds: Boolean): ApiRequest<StarterPackFollow> =
        request(
            Endpoint(
                "$BASE/starter-pack/follow",
                HttpMethod.POST,
                body = Body.Form(
                    listOf(QueryItem("pack", pack)) + repeatedQuery("dids", dids) + QueryItem("feeds", feeds.asFlag()),
                ),
                authentication = SESSION,
            ),
            StarterPackFollowDto.serializer(),
        ) { it.toDomain() }

    /** Where local account [username] is on Bluesky, from the public account page; null where nowhere. */
    public fun handleOf(username: String): ApiRequest<BlueskyHandle?> = request(
        Endpoint("api/v1/account/$username/info", authentication = Authentication.None),
        AccountInfoDto.serializer(),
    ) { it.bluesky?.toDomain() }

    public const val FOLLOW_BATCH: Int = 25
}

/** The shared Bluesky lists whose accounts the reader mutes or blocks, kept in step by the server. */
public object ModerationListEndpoints {
    /** The shared Bluesky lists the reader mutes or blocks the accounts on. */
    public fun list(): ApiRequest<List<ModerationList>> =
        list(Endpoint("api/v1/social/moderation_lists", authentication = SESSION))

    /** Subscribes to the list at [url], muting or, where [block], blocking its accounts; 422 with the reason. */
    public fun subscribe(url: String, block: Boolean): ApiRequest<ModerationList?> = request(
        Endpoint(
            "api/v1/social/moderation_lists",
            HttpMethod.POST,
            body = form("url" to url, "kind" to if (block) "block" else "mute"),
            authentication = SESSION,
        ),
        ModerationListDto.serializer(),
    ) { it.toDomain() }

    /** Ends the subscription to [uri]; the lists left. */
    public fun unsubscribe(uri: String): ApiRequest<List<ModerationList>> = list(
        Endpoint(
            "api/v1/social/moderation_lists",
            HttpMethod.DELETE,
            query = listOf(QueryItem("uri", uri)),
            authentication = SESSION,
        ),
    )

    private fun list(endpoint: Endpoint): ApiRequest<List<ModerationList>> =
        request(endpoint, ListOrMemberSerializer(ModerationListDto.serializer(), "lists")) { list ->
            list.mapNotNull { it.toDomain() }
        }
}
