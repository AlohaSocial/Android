// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.nextcloud

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.ImportJob
import social.aloha.core.model.MigrationAnnouncement
import social.aloha.core.model.MoveInCandidate
import social.aloha.core.model.MoveStatus
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.MigrationEndpoints

/** Moving the account here from another server, and where it stands after moving away. */
public class AccountMove @Inject constructor(private val clients: ClientFactory) {
    public suspend fun status(reader: SignedInAccount): Answer<MoveStatus> =
        clients.answer(reader, MigrationEndpoints.moveStatus())

    /** What to paste into the old server's "move to" box. */
    public suspend fun announcement(reader: SignedInAccount): Answer<MigrationAnnouncement> =
        clients.answer(reader, MigrationEndpoints.announcement())

    /** The other accounts that are also this one, which followers may be moved from. */
    public suspend fun aliases(reader: SignedInAccount): Answer<List<String>> =
        clients.answer(reader, MigrationEndpoints.aliases())

    public suspend fun addAlias(reader: SignedInAccount, alias: String): Answer<List<String>> =
        clients.answer(reader, MigrationEndpoints.addAlias(alias))

    public suspend fun removeAlias(reader: SignedInAccount, alias: String): Answer<List<String>> =
        clients.answer(reader, MigrationEndpoints.removeAlias(alias))

    public suspend fun inspect(reader: SignedInAccount, handle: String): Answer<MoveInCandidate> =
        clients.answer(reader, MigrationEndpoints.inspectMoveIn(handle))

    /** Queues moving here from [handle], following its follows and copying its posts as asked. */
    public suspend fun moveIn(
        reader: SignedInAccount,
        handle: String,
        follows: Boolean,
        posts: Boolean,
    ): Answer<ImportJob> = clients.answer(reader, MigrationEndpoints.moveIn(handle, follows, posts))
}
