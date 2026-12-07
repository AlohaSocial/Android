// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import social.aloha.core.model.Account
import social.aloha.core.model.Conversation
import social.aloha.core.model.Status
import social.aloha.core.model.Tag
import social.aloha.core.model.TimelineFilters
import social.aloha.core.model.TimelineSource
import social.aloha.core.model.UnreadCount
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Authentication
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.dto.AccountDto
import social.aloha.core.network.dto.ConversationDto
import social.aloha.core.network.dto.NotificationDto
import social.aloha.core.network.dto.StatusDto
import social.aloha.core.network.dto.UnreadCountDto
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.flagQuery
import social.aloha.core.network.listRequest
import social.aloha.core.network.queryOf
import social.aloha.core.network.repeatedQuery
import social.aloha.core.network.request
import social.aloha.core.network.unitRequest

public object TimelineEndpoints {
    /**
     * A page of [source]. The [filters] are Aloha Social's narrowings; `only_short` wins over
     * `only_video`, and that over `only_media`, since every short is a video and every video is media.
     * An account's posts take only its [TimelineFilters.mediaType], in place of `only_media`.
     */
    public fun timeline(
        source: TimelineSource,
        filters: TimelineFilters = TimelineFilters.None,
        limit: Int = Paging.DEFAULT_LIMIT,
        anchor: PageAnchor = PageAnchor.Cold,
    ): ApiRequest<List<Status>> {
        val page = Paging.pageItems(limit, anchor)
        if (source == TimelineSource.Notified) return notified(page)
        val items = when (source) {
            is TimelineSource.Account ->
                page + flagQuery(
                    "exclude_replies",
                    !source.includeReplies,
                ) + flagQuery("only_media", source.onlyMedia && filters.mediaType == null) +
                    queryOf("media_type", filters.mediaType) + queryOf("tagged", source.tagged)

            is TimelineSource.Hashtag -> page + tagItems(source) + filterItems(filters)

            is TimelineSource.Link -> page + QueryItem("url", source.url)

            is TimelineSource.Bluesky -> page + QueryItem("feed", source.uri)

            else -> page + flagQuery("local", source == TimelineSource.Local || source is TimelineSource.Remote) +
                filterItems(filters)
        }
        val auth = if (source is TimelineSource.Bluesky) Authentication.NextcloudSession else Authentication.Bearer
        val endpoint = Endpoint(path(source), query = items, authentication = auth)
        return listRequest(endpoint, StatusDto.serializer()) { it.toDomain() }
    }

    /** The posts that notified the reader because they asked to hear of their author's every post. */
    private fun notified(page: List<QueryItem>): ApiRequest<List<Status>> = listRequest(
        Endpoint("api/v1/notifications", query = page + repeatedQuery("types", listOf("status"))),
        NotificationDto.serializer(),
    ) { it.status?.toDomain() }

    private fun tagItems(source: TimelineSource.Hashtag): List<QueryItem> =
        repeatedQuery("any", source.any) + repeatedQuery("all", source.all) + repeatedQuery("none", source.none) +
            flagQuery("local", source.localOnly)

    /** Sources with a route of their own rather than a `{timeline}` segment. */
    private val ownRoutes: Map<TimelineSource, String> = mapOf(
        TimelineSource.Bookmarks to "api/v1/bookmarks",
        TimelineSource.Favourites to "api/v1/favourites/",
        TimelineSource.Trending to "api/v1/trends/statuses",
    )

    private fun path(source: TimelineSource): String = when (source) {
        is TimelineSource.List -> "api/v1/timelines/list/${source.id}"
        is TimelineSource.Place -> "api/v1/places/${source.id}/statuses"
        is TimelineSource.Link -> "api/v1/timelines/link"
        is TimelineSource.Bluesky -> "api/v1/timelines/bluesky"
        is TimelineSource.Hashtag -> "api/v1/timelines/tag/${Tag.normalise(source.name) ?: source.name}"
        is TimelineSource.Account -> "api/v1/accounts/${source.id}/statuses"
        is TimelineSource.Remote -> "api/v1/timelines/public/"
        else -> ownRoutes[source] ?: "api/v1/timelines/${source.pathSegment}/"
    }

    private fun filterItems(filters: TimelineFilters): List<QueryItem> = when {
        filters.onlyShort -> flagQuery("only_short", true)
        filters.onlyVideo -> flagQuery("only_video", true)
        filters.mediaType != null -> queryOf("media_type", filters.mediaType)
        else -> flagQuery("only_media", filters.onlyMedia) + flagQuery("only_news", filters.onlyNews)
    }

    public fun conversations(
        limit: Int = Paging.DEFAULT_LIMIT,
        anchor: PageAnchor = PageAnchor.Cold,
    ): ApiRequest<List<Conversation>> = listRequest(
        Endpoint("api/v1/conversations", query = Paging.pageItems(limit, anchor)),
        ConversationDto.serializer(),
    ) {
        it.toDomain()
    }

    public fun markConversationRead(id: String): ApiRequest<Conversation> =
        request(Endpoint("api/v1/conversations/$id/read", HttpMethod.POST), ConversationDto.serializer()) {
            it.toDomain()
        }

    /** Marks every conversation read. */
    public fun markAllConversationsRead(): ApiRequest<Unit> =
        unitRequest(Endpoint("api/v1/conversations/read_all", HttpMethod.POST))

    /** Takes a conversation off the list; its messages are not deleted, and a later message brings it back. */
    public fun deleteConversation(id: String): ApiRequest<Unit> =
        unitRequest(Endpoint("api/v1/conversations/$id", HttpMethod.DELETE))

    /** How many conversations have something unread. */
    public fun conversationsUnreadCount(): ApiRequest<UnreadCount> =
        request(Endpoint("api/v1/conversations/unread_count"), UnreadCountDto.serializer()) { it.toDomain() }

    /**
     * The people a direct message can be started with: mutual follows, which is who Pixelfed's composer
     * offers. The rest of Pixelfed's `direct/thread` family is deliberately not used: it is a second
     * representation of the same direct statuses the Mastodon routes read and write.
     */
    public fun directMessageMutuals(): ApiRequest<List<Account>> =
        listRequest(Endpoint("api/v1.1/direct/compose/mutuals"), AccountDto.serializer()) { it.toDomain() }
}
