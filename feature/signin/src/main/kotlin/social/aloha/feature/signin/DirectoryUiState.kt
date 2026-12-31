// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.runtime.Immutable
import java.time.Instant
import social.aloha.core.data.directory.DirectoryServer

/** What the list of the Aloha Directory shows. */
@Immutable
internal data class DirectoryUiState(
    val content: DirectoryContent = DirectoryContent.Loading,
    /** Only servers that work with Bluesky are shown. */
    val blueskyOnly: Boolean = false,
    /** The domain of the server whose details are open. */
    val open: String? = null,
    /** What the open server said when it was chosen; null until it is. */
    val check: ServerCheck? = null,
)

@Immutable
internal sealed interface DirectoryContent {
    data object Loading : DirectoryContent

    /** There is no list to show; [offline] when the directory could not be reached at all. */
    data class Failed(val offline: Boolean) : DirectoryContent

    /** The [servers] in the order shown; [asOf] when the list was made, where it may be out of date. */
    data class Listed(val servers: List<DirectoryServer>, val asOf: Instant? = null) : DirectoryContent
}

/** What a chosen server answered to whether it still takes new accounts. */
@Immutable
internal sealed interface ServerCheck {
    data object Checking : ServerCheck

    /** It does; [signUp] is its sign-up page, null where it names none on its own host. */
    data class Open(val signUp: SignUp?) : ServerCheck

    data object Closed : ServerCheck

    data object NoAnswer : ServerCheck
}

/** What the list itself can be asked for; the ViewModel implements it. */
@Immutable
internal interface DirectoryActions {
    fun onTryAgain()

    fun onBlueskyOnly(only: Boolean)

    /** Opens the details of the server at [domain], or closes them. */
    fun onToggle(domain: String)

    /** Asks the server at [domain] whether it still takes new accounts. */
    fun onChoose(domain: String)
}

/** Where the list leads. */
@Immutable
internal class DirectoryExits(
    val onBack: () -> Unit,
    /** Opens a page in the browser. */
    val onPage: (url: String) -> Unit,
    /** To the sign-in screen, for a server's address to be typed. */
    val onEnterAddress: () -> Unit,
    /** To the sign-in at a server the person has an account on. */
    val onSignIn: (domain: String) -> Unit,
    /** To the sign-up page of the server chosen. */
    val onCreateAccount: () -> Unit,
)
