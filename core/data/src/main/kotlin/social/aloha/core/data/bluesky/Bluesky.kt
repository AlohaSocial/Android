// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.bluesky

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.data.map
import social.aloha.core.model.BlueskyAvailability
import social.aloha.core.model.BlueskyFeed
import social.aloha.core.model.BlueskyIdentity
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.endpoints.BlueskyEndpoints

/**
 * The server's bridge to Bluesky, for the reader. Every route takes the Nextcloud session; whether
 * they can be used at all is found out by reading the kept feeds, once per account until asked again.
 */
@Singleton
public class Bluesky @Inject constructor(private val clients: ClientFactory) {
    private val known = MutableStateFlow<Map<String, BlueskyAvailability>>(emptyMap())

    /** What the last probe of [reader] found; [BlueskyAvailability.Unknown] before the first. */
    public fun availability(reader: SignedInAccount): Flow<BlueskyAvailability> =
        known.map { it[reader.id] ?: BlueskyAvailability.Unknown }

    /** Finds out again whether [reader] can use Bluesky; a failed probe keeps what was known. */
    public suspend fun probe(reader: SignedInAccount): BlueskyAvailability {
        val found = if (reader.nextcloudConnected) {
            availabilityOf(clients.answer(reader, BlueskyEndpoints.feeds()))
        } else {
            BlueskyAvailability.NeedsNextcloud
        }
        known.update { all ->
            if (found == BlueskyAvailability.Unknown && reader.id in all) all else all + (reader.id to found)
        }
        return known.value[reader.id] ?: found
    }

    public suspend fun feeds(reader: SignedInAccount): Answer<List<BlueskyFeed>> =
        clients.answer(reader, BlueskyEndpoints.feeds())

    public suspend fun suggestedFeeds(reader: SignedInAccount): Answer<List<BlueskyFeed>> =
        clients.answer(reader, BlueskyEndpoints.suggestedFeeds())

    public suspend fun addFeed(reader: SignedInAccount, feed: String): Answer<BlueskyFeed?> =
        clients.answer(reader, BlueskyEndpoints.addFeed(feed))

    public suspend fun removeFeed(reader: SignedInAccount, uri: String): Answer<Unit> =
        clients.answer(reader, BlueskyEndpoints.removeFeed(uri)).map {}

    public suspend fun identity(reader: SignedInAccount): Answer<BlueskyIdentity> =
        clients.answer(reader, BlueskyEndpoints.identity())

    public suspend fun setActive(reader: SignedInAccount, active: Boolean): Answer<BlueskyIdentity> =
        clients.answer(reader, BlueskyEndpoints.setActive(active))

    public suspend fun setPublishBlocks(reader: SignedInAccount, publish: Boolean): Answer<Boolean> =
        clients.answer(reader, BlueskyEndpoints.setPublishBlocks(publish))

    public suspend fun setHandle(reader: SignedInAccount, handle: String): Answer<BlueskyIdentity> =
        clients.answer(reader, BlueskyEndpoints.setHandle(handle))

    public suspend fun clearHandle(reader: SignedInAccount): Answer<BlueskyIdentity> =
        clients.answer(reader, BlueskyEndpoints.clearHandle())

    public suspend fun followFrom(reader: SignedInAccount, account: String): Answer<Unit> =
        clients.answer(reader, BlueskyEndpoints.followFrom(account)).map {}

    public companion object {
        /** What reading the kept feeds says about Bluesky: refused, off, or there. */
        public fun availabilityOf(answer: Answer<*>): BlueskyAvailability = when (answer) {
            is Answer.Got -> BlueskyAvailability.Available
            is Answer.Missed -> availabilityOf(answer.error)
        }

        private fun availabilityOf(error: ApiError): BlueskyAvailability = when (error) {
            is ApiError.Forbidden -> if (error.refusal?.code == NOT_SET_UP) {
                BlueskyAvailability.NotSetUp(error.refusal?.fields?.get("setup_url"))
            } else {
                BlueskyAvailability.Off
            }

            ApiError.NotFound -> BlueskyAvailability.Off

            is ApiError.Unauthorised -> BlueskyAvailability.NeedsNextcloud

            is ApiError.Server -> BlueskyAvailability.Available

            is ApiError.Transport, is ApiError.RateLimited -> BlueskyAvailability.Unknown

            else -> BlueskyAvailability.Off
        }

        private const val NOT_SET_UP = "account-not-set-up"
    }
}
