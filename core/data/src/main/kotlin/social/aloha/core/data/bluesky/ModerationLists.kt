// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.bluesky

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.ModerationList
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.ModerationListEndpoints

/** The shared Bluesky lists whose accounts the reader mutes or blocks, which the server keeps in step. */
public class ModerationLists @Inject constructor(private val clients: ClientFactory) {
    public suspend fun list(reader: SignedInAccount): Answer<List<ModerationList>> =
        clients.answer(reader, ModerationListEndpoints.list())

    public suspend fun subscribe(reader: SignedInAccount, url: String, block: Boolean): Answer<ModerationList?> =
        clients.answer(reader, ModerationListEndpoints.subscribe(url, block))

    public suspend fun unsubscribe(reader: SignedInAccount, uri: String): Answer<List<ModerationList>> =
        clients.answer(reader, ModerationListEndpoints.unsubscribe(uri))
}
