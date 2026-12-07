// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.bluesky

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.BlueskyPerson
import social.aloha.core.model.BlueskyStarterPack
import social.aloha.core.model.BlueskyTrend
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.StarterPackFollow
import social.aloha.core.network.endpoints.BlueskyDiscoveryEndpoints

/** Who and what the bridge finds on Bluesky for the reader, and following a starter pack's people. */
public class BlueskyDiscovery @Inject constructor(private val clients: ClientFactory) {
    public suspend fun trends(reader: SignedInAccount): Answer<List<BlueskyTrend>> =
        clients.answer(reader, BlueskyDiscoveryEndpoints.trends())

    public suspend fun suggestions(reader: SignedInAccount): Answer<List<BlueskyPerson>> =
        clients.answer(reader, BlueskyDiscoveryEndpoints.suggestions())

    public suspend fun starterPack(reader: SignedInAccount, pack: String): Answer<BlueskyStarterPack> =
        clients.answer(reader, BlueskyDiscoveryEndpoints.starterPack(pack))

    /**
     * Follows every one of [dids] in [pack], [BlueskyDiscoveryEndpoints.FOLLOW_BATCH] at a time, keeping
     * the pack's feeds with the first batch; what was followed and what failed, or the first refusal.
     */
    public suspend fun followStarterPack(
        reader: SignedInAccount,
        pack: String,
        dids: List<String>,
    ): Answer<StarterPackFollow> {
        val followed = mutableListOf<String>()
        val failed = mutableListOf<String>()
        batches(dids).forEachIndexed { index, batch ->
            val request = BlueskyDiscoveryEndpoints.followStarterPack(pack, batch, feeds = index == 0)
            when (val answer = clients.answer(reader, request)) {
                is Answer.Got -> {
                    followed += answer.value.followed
                    failed += answer.value.failed
                }

                is Answer.Missed -> if (followed.isEmpty()) return answer else failed += batch
            }
        }
        return Answer.Got(StarterPackFollow(followed, failed))
    }

    public companion object {
        /** [dids] in the batches the server takes. */
        public fun batches(dids: List<String>): List<List<String>> =
            dids.chunked(BlueskyDiscoveryEndpoints.FOLLOW_BATCH)
    }
}
