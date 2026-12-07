// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.nextcloud

import java.io.File
import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.ImportJob
import social.aloha.core.model.MigrationListKind
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.ImportEndpoints

/** Lists brought in from another server, which Aloha Social works through in the background. */
public class AccountImports @Inject constructor(private val clients: ClientFactory) {
    /** The imports [reader] asked for, newest first. */
    public suspend fun all(reader: SignedInAccount): Answer<List<ImportJob>> =
        clients.answer(reader, ImportEndpoints.all())

    /** Takes finished import [id] off the list, answering with what is left. */
    public suspend fun dismiss(reader: SignedInAccount, id: String): Answer<List<ImportJob>> =
        clients.answer(reader, ImportEndpoints.dismiss(id))

    /** Queues the list of [kind] that [csv] holds. */
    public suspend fun queue(reader: SignedInAccount, kind: MigrationListKind, csv: File): Answer<ImportJob> =
        clients.answer(reader, ImportEndpoints.list(kind, csv, "${kind.wire}.csv"))
}
