// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing

/**
 * The first screen, before the first account: what the app is, and three ways to start. An account the person
 * has, a server with free accounts, or a server of their own. Someone adding a further account skips it.
 *
 * @param onHostServer opens the documentation for running a server, in the browser.
 */
@Composable
internal fun WelcomeScreen(
    onHaveAccount: () -> Unit,
    onFindServer: () -> Unit,
    onHostServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.welcome_headline)
    Surface(modifier = modifier.fillMaxSize().semantics { paneTitle = title }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(AlohaSpacing.l),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
            ) {
                Icon(
                    AlohaIcons.VisibilityPublic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ICON),
                )
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.welcome_client),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.welcome_explanation),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = AlohaSpacing.s),
                )
                Choice(
                    AlohaIcons.Profile,
                    stringResource(R.string.welcome_have_account),
                    stringResource(R.string.welcome_have_account_detail),
                    onHaveAccount,
                )
                Choice(
                    AlohaIcons.Search,
                    stringResource(R.string.welcome_find),
                    stringResource(R.string.welcome_find_detail),
                    onFindServer,
                )
                Choice(
                    AlohaIcons.Home,
                    stringResource(R.string.welcome_host),
                    stringResource(R.string.welcome_host_detail),
                    onHostServer,
                    leadsOut = true,
                )
            }
        }
    }
}

/** One way to start: the whole card is the button. With [leadsOut] it opens the browser, and shows so. */
@Composable
private fun Choice(icon: ImageVector, title: String, detail: String, onClick: () -> Unit, leadsOut: Boolean = false) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().semantics { role = Role.Button }) {
        Row(
            Modifier.fillMaxWidth().padding(AlohaSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (leadsOut) {
                Icon(
                    AlohaIcons.NewWindow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(LEADS_OUT),
                )
            }
        }
    }
}

private val ICON = 56.dp
private val LEADS_OUT = 18.dp
