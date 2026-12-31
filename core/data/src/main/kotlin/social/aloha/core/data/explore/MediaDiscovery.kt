// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.explore

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.data.map
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.model.ContentClassifier
import social.aloha.core.model.ContentKind
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.Status
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.endpoints.DiscoverMedia
import social.aloha.core.network.endpoints.DiscoveryEndpoints

/** Trending photos: those on the reader's server, and those only [elsewhere] on the servers it knows. */
public data class TrendingPhotos(val here: List<Status> = emptyList(), val elsewhere: List<Status> = emptyList()) {
    val isEmpty: Boolean get() = here.isEmpty() && elsewhere.isEmpty()
}

/**
 * The trending posts with photos or videos. Aloha Social narrows them to one kind; a server without that
 * route is asked for Pixelfed's trending posts, and one without those for Mastodon's, of which only the
 * posts of the kind asked for are kept. They are stored, so a tap opens them at once.
 */
@Singleton
public class MediaDiscovery @Inject constructor(
    private val clients: ClientFactory,
    private val statuses: StatusRepository,
) {
    /** Trending photos; a failure only where neither this server's nor the others' could be read. */
    public suspend fun photos(reader: SignedInAccount): Answer<TrendingPhotos> = coroutineScope {
        val here = async { trending(reader, DiscoverMedia.Images, PHOTOS) }
        val elsewhere = async { clients.answer(reader, DiscoveryEndpoints.networkTrendingPosts()).only(PHOTOS) }
        val local = here.await()
        val shown = local.orEmpty().mapTo(mutableSetOf()) { it.id }
        val photos = TrendingPhotos(local.orEmpty(), elsewhere.await().orEmpty().filter { it.id !in shown })
        statuses.saveAll(reader.id, photos.here + photos.elsewhere)
        if (photos.isEmpty && local is Answer.Missed) local else Answer.Got(photos)
    }

    /** Trending videos, short ones among them. */
    public suspend fun videos(reader: SignedInAccount): Answer<List<Status>> {
        val answer = trending(reader, DiscoverMedia.Videos, VIDEOS)
        statuses.saveAll(reader.id, answer.orEmpty())
        return answer
    }

    private suspend fun trending(
        reader: SignedInAccount,
        media: DiscoverMedia,
        kinds: Set<ContentKind>,
    ): Answer<List<Status>> {
        val routes = listOf<() -> ApiRequest<List<Status>>>(
            { DiscoveryEndpoints.discoverPosts(media) },
            { DiscoveryEndpoints.trendingPosts() },
            { DiscoveryEndpoints.trendingStatuses() },
        )
        var answer: Answer<List<Status>> = Answer.Missed(ApiError.NotFound)
        for (route in routes) {
            answer = clients.answer(reader, route())
            // only a route the server does not have is worth asking another for
            if ((answer as? Answer.Missed)?.error != ApiError.NotFound) break
        }
        return answer.only(kinds)
    }

    private fun Answer<List<Status>>.only(kinds: Set<ContentKind>): Answer<List<Status>> =
        map { posts -> posts.filter { ContentClassifier.classify(it) in kinds }.distinctBy { it.id } }

    private companion object {
        val PHOTOS = setOf(ContentKind.Photo)
        val VIDEOS = setOf(ContentKind.Video, ContentKind.Short, ContentKind.Undetermined)
    }
}

private fun <T> Answer<List<T>>.orEmpty(): List<T> = (this as? Answer.Got)?.value.orEmpty()
