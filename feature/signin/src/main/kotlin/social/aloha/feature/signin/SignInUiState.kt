// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.runtime.Immutable
import social.aloha.core.data.SignInProblem
import social.aloha.core.data.TriedAddress

/** What the sign-in screen shows. Everything in it is already worded for display. */
@Immutable
internal data class SignInUiState(
    val server: String = "",
    val manualApiAddress: String = "",
    val showManualApiAddress: Boolean = false,
    val step: SignInStep = SignInStep.EnterServer,
    /** The administrator instructions were just copied; cleared by the next step. */
    val copied: Boolean = false,
    /** The KeyChain alias chosen as the client certificate for this server, if any. */
    val clientCertificate: String? = null,
    /** What the server being typed says about itself; null while the text cannot be an address. */
    val preview: ServerPreview? = null,
    /** An invite link found on the clipboard, offered once. */
    val invite: String? = null,
    /** The browser is out for the server's sign-up page rather than its sign-in page. */
    val creatingAccount: Boolean = false,
)

/** The server being typed, looked up as it is typed. */
@Immutable
internal sealed interface ServerPreview {
    data class Loading(val host: String) : ServerPreview

    data class Shown(val card: InstanceCard) : ServerPreview
}

@Immutable
internal sealed interface SignInStep {
    /** Typing the server; [problem] once the text was refused. */
    data class EnterServerWith(val problem: AddressProblem?) : SignInStep

    data object Probing : SignInStep

    data class Instance(val card: InstanceCard) : SignInStep

    /** The browser tab is open; the app waits for the callback. */
    data object WaitingForBrowser : SignInStep

    /** The code came back and the account is being set up. */
    data object Finishing : SignInStep

    data class Failed(val failure: SignInFailure) : SignInStep

    data class UntrustedCertificate(val certificate: CertificateSummary) : SignInStep

    companion object {
        val EnterServer: SignInStep = EnterServerWith(problem = null)
    }
}

/** Why typed text was refused before anything was sent. */
internal enum class AddressProblem {
    /** It cannot be a server address. */
    NotAnAddress,

    /** It asks for `http://`, which only debug builds accept. */
    NotSecure,
}

@Immutable
internal data class InstanceCard(
    val title: String,
    val domain: String,
    val description: String,
    val userCount: Int?,
    val rules: List<String>,
    val isNextcloudSocial: Boolean,
    /** The languages the server says it speaks, as codes. */
    val languages: List<String> = emptyList(),
    /** Where Create an account leads; null while the server takes no new accounts or names no page. */
    val signUp: SignUp? = null,
)

/**
 * A server's sign-up page.
 *
 * @property continuesSignIn Aloha Social's `/signup` takes the app's authorization request as `return` and
 *   signs the new account in; elsewhere the page opens plainly.
 * @property approvalRequired an administrator approves each new account first.
 */
@Immutable
internal data class SignUp(val page: String, val continuesSignIn: Boolean, val approvalRequired: Boolean)

@Immutable
internal sealed interface SignInFailure {
    /** No candidate API base answered; [tried] is what was tried, in order. */
    data class NothingAnswered(val tried: List<TriedAddress>) : SignInFailure

    /** A step answered with a problem other than an untrusted certificate, which has its own step. */
    data class Problem(val problem: SignInProblem) : SignInFailure

    /** An account was to be created on [server], which takes no new people. */
    data class SignUpClosed(val server: String) : SignInFailure
}

@Immutable
internal data class CertificateSummary(
    val host: String,
    val subject: String,
    val issuer: String,
    val validUntil: String,
    val sha256: String,
)
