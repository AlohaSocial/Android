// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.security.KeyChain
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ReportDrawn
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import social.aloha.core.model.DirectoryServer
import social.aloha.core.network.directory.ServerDirectory

private enum class Page { Welcome, SignIn, FindServer }

/**
 * Where a person without an account starts: a welcome before the first account, with three ways on, then sign-in
 * or the servers with free accounts. The terms come once per version, before anything but the welcome. Signing in
 * makes an account active, and the app leaves this screen by itself.
 *
 * @param onCancel given when an account is being added beside others: the screen offers a way back.
 * @param welcome before the first account only; signing in again or adding one goes straight to the server.
 */
@Composable
public fun SignInEntry(
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
    welcome: Boolean = onCancel == null,
) {
    onCancel?.let { BackHandler(onBack = it) }
    // signed out, the first screen is the whole app: it is fully drawn once it shows
    ReportDrawn()
    val terms: TermsViewModel = hiltViewModel()
    val signIn: SignInViewModel = hiltViewModel()
    val accepted by terms.accepted.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val context = LocalContext.current
    // the pages opened from the first one; Back closes the last of them
    val first = if (welcome) Page.Welcome else Page.SignIn
    var opened by rememberSaveable { mutableStateOf(emptyList<Page>()) }
    BackHandler(enabled = opened.isNotEmpty()) { opened = opened.dropLast(1) }
    val page = opened.lastOrNull() ?: first
    when {
        page == Page.Welcome -> WelcomeScreen(
            onHaveAccount = { opened = listOf(Page.SignIn) },
            onFindServer = { opened = listOf(Page.FindServer) },
            onHostServer = { openInBrowser(context, HOST_SERVER) },
            modifier = modifier,
        )

        accepted == null -> Unit

        accepted == false -> TermsScreen(
            onAccept = terms::accept,
            onDecline = { activity?.finish() },
            modifier = modifier,
        )

        page == Page.FindServer -> FindServerRoute(
            onCreateAccount = {
                signIn.createAccount(it.domain)
                opened = if (first == Page.SignIn) emptyList() else listOf(Page.SignIn)
            },
            onBack = { opened = opened.dropLast(1) },
            modifier = modifier,
        )

        else -> SignInRoute(signIn, modifier, onCancel, onFindServer = { opened = opened + Page.FindServer })
    }
}

@Composable
private fun FindServerRoute(onCreateAccount: (DirectoryServer) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val viewModel: FindServerViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val createAccount by rememberUpdatedState(onCreateAccount)
    val leave by rememberUpdatedState(onBack)
    LaunchedEffect(viewModel) { viewModel.onShown() }
    val actions = remember(viewModel, context) {
        object : FindServerActions {
            override fun onTryAgain() = viewModel.onTryAgain()

            override fun onOpen(server: DirectoryServer) = viewModel.onOpen(server)

            override fun onCreateAccount(server: DirectoryServer) {
                viewModel.onClose()
                createAccount(server)
            }

            override fun onOpenPage(url: String) = openInBrowser(context, url)

            override fun onOpenDirectory() = openInBrowser(context, ServerDirectory.WEBSITE)

            override fun onOpenMastodonServers() = openInBrowser(context, MASTODON_SERVERS)

            override fun onBack() = if (viewModel.uiState.value.opened != null) viewModel.onClose() else leave()
        }
    }
    BackHandler(onBack = actions::onBack)
    FindServerScreen(state, actions, modifier)
}

@Composable
private fun SignInRoute(
    viewModel: SignInViewModel,
    modifier: Modifier,
    onCancel: (() -> Unit)?,
    onFindServer: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val browserUrl by viewModel.pendingBrowserUrl.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val instructions by rememberUpdatedState(
        stringResource(R.string.signin_admin_instructions, state.server.trim(), WEB_SERVER_RULES),
    )

    // the clipboard answers only a window with focus
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) inviteOnClipboard(context)?.let(viewModel::onInviteFound) }
    LaunchedEffect(browserUrl) {
        browserUrl?.let {
            openInBrowser(context, it)
            viewModel.onBrowserOpened()
        }
    }
    val actions = remember(viewModel, context) {
        object : SignInActions by viewModel {
            override fun onCopyInstructions() {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("instructions", instructions)))
                    viewModel.onCopyInstructions()
                }
            }

            override fun onChooseClientCertificate() {
                val host = viewModel.clientCertificateHost() ?: return
                val activity = context.findActivity() ?: return
                // the callback arrives on a binder thread; the ViewModel hands the write to I/O
                KeyChain.choosePrivateKeyAlias(activity, { alias ->
                    viewModel.onClientCertificateChosen(host, alias)
                }, null, null, host, -1, null)
            }
        }
    }
    SignInScreen(state, actions, onFindServer, modifier, onCancel)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * A Custom Tab shares the browser's Nextcloud session, so single sign-on and two-factor prompts work
 * as they do on the web; without a Custom Tabs browser the default browser opens the page.
 */
private fun openInBrowser(context: Context, url: String) {
    val uri = url.toUri()
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Servers that take new accounts, kept by the Mastodon project. */
private const val MASTODON_SERVERS = "https://joinmastodon.org/servers"

/** How to run an Aloha Social server. */
private const val HOST_SERVER = "https://aloha.social/docs/admin/"

/** The web-server rules that ship with Aloha Social, with notes on proxies and the Authorization header. */
private const val WEB_SERVER_RULES = "https://github.com/AlohaSocial/social/tree/master/contrib/webserver"
