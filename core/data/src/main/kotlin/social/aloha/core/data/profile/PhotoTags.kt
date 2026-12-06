// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.profile

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.data.map
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.TaggedPerson
import social.aloha.core.network.endpoints.CountRefresh
import social.aloha.core.network.endpoints.ProfileEndpoints
import social.aloha.core.network.endpoints.StatusEndpoints

/** The people named in the reader's own photos, read and saved as the server takes them. */
public class PhotoTags @Inject constructor(
    private val clients: ClientFactory,
    private val statuses: StatusRepository,
) {
    /** Who is named in post [statusId] now: the stored copy's people, else the server's. */
    public suspend fun taggedPeople(reader: SignedInAccount, statusId: String): Answer<List<TaggedPerson>> =
        statuses.get(reader.id, statusId)?.let { Answer.Got(it.displayed.taggedPeople) }
            ?: clients.answer(reader, StatusEndpoints.status(statusId, CountRefresh.Skipped))
                .map { it.displayed.taggedPeople }

    /**
     * Names [handles] in the reader's own photo [statusId], the whole list it ends up naming: anyone left out is
     * untagged. Answers with the people the server could name, and keeps them on the stored post.
     */
    public suspend fun tagPeople(
        reader: SignedInAccount,
        statusId: String,
        handles: List<String>,
    ): Answer<List<TaggedPerson>> {
        val answer = clients.answer(reader, ProfileEndpoints.tagPeople(statusId, handles))
        if (answer is Answer.Got) {
            val stored = statuses.get(reader.id, statusId)
            if (stored != null) statuses.save(reader.id, stored.copy(taggedPeople = answer.value))
        }
        return answer
    }
}
