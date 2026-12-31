// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import social.aloha.core.data.directory.DirectoryServer
import social.aloha.core.data.directory.Joining
import social.aloha.core.data.directory.Places
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing

/** One server of the directory; tapped, it opens who runs it, its pages, and the way in. */
@Composable
internal fun ServerCard(
    server: DirectoryServer,
    suggested: Boolean,
    open: Boolean,
    check: ServerCheck?,
    actions: DirectoryActions,
    exits: DirectoryExits,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        ServerSummary(server, suggested, open) { actions.onToggle(server.domain) }
        if (open) {
            Column(
                Modifier.fillMaxWidth().padding(start = AlohaSpacing.m, end = AlohaSpacing.m, bottom = AlohaSpacing.m),
                verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs),
            ) {
                ServerPages(server, exits)
                if (server.joinable) {
                    WayIn(server.domain, check, actions, exits)
                } else {
                    Text(stringResource(R.string.directory_not_joinable), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ServerSummary(server: DirectoryServer, suggested: Boolean, open: Boolean, onToggle: () -> Unit) {
    val status = stringResource(if (open) R.string.signin_expanded else R.string.signin_collapsed)
    Column(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics {
                stateDescription = status
                val toggle = {
                    onToggle()
                    true
                }
                if (open) collapse(action = toggle) else expand(action = toggle)
            }
            .padding(AlohaSpacing.m),
        verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs),
    ) {
        if (suggested) {
            Text(
                stringResource(R.string.directory_suggested),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Initial(server.name)
            Column(Modifier.weight(1f)) {
                Text(server.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    server.domain,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(if (open) AlohaIcons.ExpandLess else AlohaIcons.ExpandMore, contentDescription = null)
        }
        if (server.description.isNotEmpty()) {
            Text(
                server.description,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (open) Int.MAX_VALUE else DESCRIPTION_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ServerFacts(server)
    }
}

/** How to join, Bluesky, the languages and the country, each in words. */
@Composable
private fun ServerFacts(server: DirectoryServer) {
    Text(joiningText(server), style = MaterialTheme.typography.labelLarge)
    Text(
        stringResource(if (server.bluesky) R.string.directory_bluesky else R.string.directory_no_bluesky),
        style = MaterialTheme.typography.labelLarge,
    )
    val facts = listOfNotNull(
        languageNames(server.languages)?.let { stringResource(R.string.signin_languages, it) },
        server.country?.let(::countryName)?.let { stringResource(R.string.directory_country, it) },
    )
    facts.forEach {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun joiningText(server: DirectoryServer): String {
    val joining = when (server.joining) {
        Joining.Open -> R.string.directory_join_open
        Joining.Approval -> R.string.directory_join_approval
        Joining.Closed -> R.string.directory_join_closed
        Joining.Unavailable -> R.string.directory_join_unavailable
    }
    val places = when (server.places) {
        Places.Plenty -> R.string.directory_places_plenty
        Places.Some -> R.string.directory_places_some
        Places.Few -> R.string.directory_places_few
        Places.Full -> R.string.directory_places_full
        null -> null
    }
    return when {
        // a full server is only that, however it takes accounts otherwise
        server.places == Places.Full && server.joining != Joining.Unavailable ->
            stringResource(R.string.directory_places_full)

        !server.joinable || places == null -> stringResource(joining)

        else -> stringResource(R.string.directory_join_and_places, stringResource(joining), stringResource(places))
    }
}

/** The server's initial in a circle, for the eye alone. */
@Composable
private fun Initial(name: String) {
    Box(
        Modifier.size(INITIAL).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.substring(0, name.offsetByCodePoints(0, 1)).uppercase(LocalLocale.current.platformLocale),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun ServerPages(server: DirectoryServer, exits: DirectoryExits) {
    server.operator?.let {
        Text(stringResource(R.string.directory_operator, it), style = MaterialTheme.typography.bodyMedium)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        server.termsUrl?.let {
            TextButton(onClick = { exits.onPage(it) }) { Text(stringResource(R.string.directory_terms)) }
        }
        server.privacyUrl?.let {
            TextButton(onClick = { exits.onPage(it) }) { Text(stringResource(R.string.directory_privacy)) }
        }
    }
}

/** Choosing the server at [domain], and what it answered: an account to create, or why there is none. */
@Composable
private fun WayIn(domain: String, check: ServerCheck?, actions: DirectoryActions, exits: DirectoryExits) {
    when (check) {
        null -> Button(onClick = { actions.onChoose(domain) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.directory_choose))
        }

        ServerCheck.Checking -> StatusMessage(stringResource(R.string.directory_checking))

        is ServerCheck.Open -> JoinOrSignIn(domain, check.signUp, exits)

        ServerCheck.Closed -> Said(stringResource(R.string.directory_closed_now, domain))

        ServerCheck.NoAnswer -> {
            Said(stringResource(R.string.directory_no_answer, domain))
            TextButton(onClick = { actions.onChoose(domain) }) { Text(stringResource(R.string.signin_try_again)) }
        }
    }
}

@Composable
private fun JoinOrSignIn(domain: String, signUp: SignUp?, exits: DirectoryExits) {
    if (signUp == null) {
        Said(stringResource(R.string.directory_no_sign_up_page, domain))
    } else {
        Said(stringResource(R.string.directory_open_now, domain))
        Button(onClick = exits.onCreateAccount, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.signin_create_account))
        }
        if (signUp.approvalRequired) ApprovalNote(signUp)
    }
    OutlinedButton(onClick = { exits.onSignIn(domain) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.directory_have_account))
    }
}

/** What the server answered, announced when it appears. */
@Composable
private fun Said(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The country with the ISO 3166 [code] as the reader's language names it; null for none it knows. */
internal fun countryName(code: String): String? =
    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault()).takeIf { it != code }

private const val DESCRIPTION_LINES = 3
private val INITIAL = 40.dp
