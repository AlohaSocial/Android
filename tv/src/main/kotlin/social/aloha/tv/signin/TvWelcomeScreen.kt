// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.tv.signin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import social.aloha.core.network.directory.ServerDirectory
import social.aloha.tv.R
import social.aloha.tv.TvInsets
import social.aloha.tv.tap

/** A page for the phone: a TV has no browser to open it in. */
private enum class PhonePage(val url: String) {
    FindServer(ServerDirectory.WEBSITE),
    HostServer("https://aloha.social/docs/admin/"),
}

/**
 * The TV's first screen: what the app is, and three ways to start. Signing in happens here; the servers with
 * free accounts and the documentation for running a server open on the phone, from a QR code.
 */
@Composable
internal fun TvWelcomeScreen(onSignIn: () -> Unit) {
    var page by rememberSaveable { mutableStateOf<PhonePage?>(null) }
    BackHandler(enabled = page != null) { page = null }
    Column(
        Modifier.fillMaxSize().padding(horizontal = TvInsets.horizontal, vertical = TvInsets.vertical),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            stringResource(R.string.tv_welcome_headline),
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.tv_welcome_client), style = MaterialTheme.typography.titleLarge)
        page?.let { OnPhone(it, onBack = { page = null }) } ?: Choices(onSignIn, onPage = { page = it })
    }
}

@Composable
private fun Choices(onSignIn: () -> Unit, onPage: (PhonePage) -> Unit) {
    val focus = remember { FocusRequester() }
    Text(
        stringResource(R.string.tv_welcome_explanation),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.widthIn(max = 640.dp),
    )
    Column(Modifier.widthIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onSignIn,
            modifier = Modifier.fillMaxWidth().focusRequester(focus).tap(onSignIn),
        ) { Text(stringResource(R.string.tv_welcome_have_account)) }
        for (page in PhonePage.entries) {
            OutlinedButton(onClick = { onPage(page) }, modifier = Modifier.fillMaxWidth().tap { onPage(page) }) {
                Text(stringResource(page.title()))
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun OnPhone(page: PhonePage, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(
                stringResource(page.title()),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(
                    when (page) {
                        PhonePage.FindServer -> R.string.tv_welcome_find_scan
                        PhonePage.HostServer -> R.string.tv_welcome_host_scan
                    },
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(page.url, style = MaterialTheme.typography.titleMedium)
            Button(onClick = onBack, modifier = Modifier.focusRequester(focus).tap(onBack)) {
                Text(stringResource(R.string.tv_welcome_back))
            }
        }
        PageCode(page.url, stringResource(R.string.tv_welcome_qr_described, page.url))
    }
    LaunchedEffect(page) { focus.requestFocus() }
}

private fun PhonePage.title(): Int = when (this) {
    PhonePage.FindServer -> R.string.tv_welcome_find
    PhonePage.HostServer -> R.string.tv_welcome_host
}
