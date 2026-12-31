// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.runtime.Immutable
import social.aloha.core.model.DirectoryServer

/** What someone looking for a server can do; the entry owns the browser and the way back. */
@Immutable
internal interface FindServerActions {
    fun onTryAgain()

    fun onOpen(server: DirectoryServer)

    fun onCreateAccount(server: DirectoryServer)

    /** Opens [url], a page of the directory or of a server, in the browser. */
    fun onOpenPage(url: String)

    fun onOpenDirectory()

    fun onOpenMastodonServers()

    /** From a server to the list, from the list to where it was opened. */
    fun onBack()
}
