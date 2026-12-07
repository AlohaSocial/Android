// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.bluesky

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test
import social.aloha.core.data.Answer
import social.aloha.core.model.BlueskyAvailability
import social.aloha.core.network.ApiError
import social.aloha.core.network.Refusal

class BlueskyTest {
    private fun missed(error: ApiError) = Bluesky.availabilityOf(Answer.Missed(error))

    @Test
    fun `reading the feeds tells there, off, not set up and needing the Nextcloud apart`() {
        assertEquals(BlueskyAvailability.Available, Bluesky.availabilityOf(Answer.Got(emptyList<Any>())))
        assertEquals(BlueskyAvailability.Off, missed(ApiError.NotFound))
        val notSetUp = Refusal("account-not-set-up", mapOf("setup_url" to "https://cloud.example/apps/social/"))
        assertEquals(
            BlueskyAvailability.NotSetUp("https://cloud.example/apps/social/"),
            missed(ApiError.Forbidden("no", insufficientScope = false, refusal = notSetUp)),
        )
        assertEquals(BlueskyAvailability.NeedsNextcloud, missed(ApiError.Unauthorised(null)))
    }

    @Test
    fun `a server failure still means Bluesky is there, and no network means not known`() {
        assertEquals(BlueskyAvailability.Available, missed(ApiError.Server(500, null)))
        assertEquals(BlueskyAvailability.Unknown, missed(ApiError.Transport(IOException())))
        assertEquals(BlueskyAvailability.Unknown, missed(ApiError.RateLimited(null)))
    }

    @Test
    fun `a starter pack is followed twenty-five at a time`() {
        val batches = BlueskyDiscovery.batches((1..60).map { "did:$it" })
        assertEquals(listOf(25, 25, 10), batches.map { it.size })
        assertEquals("did:26", batches[1].first())
    }
}
