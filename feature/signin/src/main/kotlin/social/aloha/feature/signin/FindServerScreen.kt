// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.DirectoryServer

/** The servers with free accounts, from the Aloha Directory, or the one of them that was opened. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FindServerScreen(state: FindServerUiState, actions: FindServerActions, modifier: Modifier = Modifier) {
    val title = state.opened?.server?.name ?: stringResource(R.string.find_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = actions::onBack) { Icon(AlohaIcons.Back, stringResource(R.string.find_back)) }
                },
            )
        },
    ) { padding ->
        // each page keeps its own scroll position's start: a server opens at its top
        key(state.opened?.server?.domain) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(AlohaSpacing.l),
                    verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
                ) {
                    state.opened?.let { ServerDetails(it, actions) } ?: ServerChoice(state.list, actions)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ServerChoice(list: ServerList, actions: FindServerActions) {
    Text(stringResource(R.string.find_explanation), style = MaterialTheme.typography.bodyLarge)
    when (list) {
        ServerList.Loading -> StatusMessage(stringResource(R.string.find_loading))

        ServerList.Failed -> {
            Notice(stringResource(R.string.find_failed))
            Button(onClick = actions::onTryAgain, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.signin_try_again))
            }
        }

        is ServerList.Loaded -> {
            if (list.servers.isEmpty()) Notice(stringResource(R.string.find_none))
            list.servers.forEach { ServerCard(it, onClick = { actions.onOpen(it) }) }
        }
    }
    TextButton(onClick = actions::onOpenDirectory, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text(stringResource(R.string.find_directory))
    }
    TextButton(onClick = actions::onOpenMastodonServers, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text(stringResource(R.string.find_mastodon))
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AlohaSpacing.m)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** One server of the list: its name, what it says it is, and one line of facts. */
@Composable
private fun ServerCard(server: DirectoryServer, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AlohaSpacing.m), verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
            Text(server.name, style = MaterialTheme.typography.titleMedium)
            if (server.summary.isNotEmpty()) Text(server.summary, style = MaterialTheme.typography.bodyMedium)
            Text(
                listOfNotNull(
                    countryName(server.hostingCountry),
                    languageNames(server.languages),
                    server.operatorName.ifEmpty { null }?.let { stringResource(R.string.find_run_by_name, it) },
                    stringResource(server.places.label()),
                    stringResource(server.blueskyLabel),
                ).joinToString(SEPARATOR),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ServerDetails(opened: OpenedServer, actions: FindServerActions) {
    val server = opened.server
    Column(verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        Text(
            server.name,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            server.domain,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    server.description.ifEmpty { server.summary }.takeIf { it.isNotEmpty() }?.let {
        Text(it, style = MaterialTheme.typography.bodyLarge)
    }
    Fact(R.string.find_country, countryName(server.hostingCountry))
    Fact(R.string.find_languages, languageNames(server.languages))
    Fact(R.string.find_run_by, runBy(server))
    PageFact(R.string.find_website, server.operatorWebsite, actions)
    when (val answer = opened.answer) {
        ServerAnswer.Asking -> Fact(R.string.find_contact, stringResource(R.string.find_contact_asking))
        ServerAnswer.Silent -> Fact(R.string.find_contact, stringResource(R.string.find_contact_silent))
        is ServerAnswer.Answered -> Fact(R.string.find_contact, answer.contact)
    }
    Fact(R.string.find_accounts, accountTerms(server))
    Fact(R.string.find_bluesky, stringResource(server.blueskyLabel))
    Fact(R.string.find_age, server.minimumAge.takeIf { it > 0 }?.let(NumberFormat.getIntegerInstance()::format))
    Fact(R.string.find_storage, storage(server))
    Fact(R.string.find_moderation, moderation(server))
    PageFact(R.string.find_terms, server.termsUrl, actions)
    PageFact(R.string.find_privacy, server.privacyUrl, actions)

    val answered = opened.answer as? ServerAnswer.Answered
    val rules = answered?.rules?.ifEmpty { null } ?: server.rules
    if (rules.isNotEmpty()) {
        Text(
            stringResource(R.string.signin_rules),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        rules.forEachIndexed { index, rule ->
            Text("${index + 1}. $rule", style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (answered?.open == false) {
        Notice(stringResource(R.string.find_closed))
    } else {
        Button(onClick = { actions.onCreateAccount(server) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.find_create_account))
        }
    }
}

/** A labelled line, left out where there is nothing to say. */
@Composable
private fun Fact(label: Int, value: String?) {
    if (value.isNullOrEmpty()) return
    SelectionContainer { LabelledText(label, value) }
}

/** A labelled link: the whole line opens [url], and shows where it leads. */
@Composable
private fun PageFact(label: Int, url: String?, actions: FindServerActions) {
    val host = url?.toHttpUrlOrNull()?.host ?: return
    LabelledText(
        label,
        host,
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { actions.onOpenPage(url) },
        isLink = true,
    )
}

@Composable
private fun LabelledText(label: Int, value: String, modifier: Modifier = Modifier, isLink: Boolean = false) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isLink) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The country [code] stands for, in the reader's language; the code itself where it stands for none. */
private fun countryName(code: String): String? =
    code.ifEmpty { null }?.let { Locale.forLanguageTag("und-$it").displayCountry.ifEmpty { it } }

/** Who runs [server], and from which country where that is not where it stands. */
@Composable
private fun runBy(server: DirectoryServer): String {
    val country = countryName(server.operatorCountry).takeIf { server.operatorCountry != server.hostingCountry }
    return if (server.operatorName.isEmpty() || country == null) {
        server.operatorName
    } else {
        stringResource(R.string.find_run_by_name_country, server.operatorName, country)
    }
}

@Composable
private fun accountTerms(server: DirectoryServer): String = listOfNotNull(
    stringResource(server.places.label()),
    if (server.needsApproval) stringResource(R.string.find_needs_approval) else null,
    if (server.needsEmail) stringResource(R.string.find_needs_email) else null,
).joinToString(SEPARATOR)

@Composable
private fun storage(server: DirectoryServer): String? = server.storageMegabytes.takeIf { it > 0 }
    ?.let { Formatter.formatShortFileSize(LocalContext.current, it * BYTES_PER_MEGABYTE) }

@Composable
private fun moderation(server: DirectoryServer): String? {
    if (server.moderators <= 0) return null
    val hours = server.responseHours
    return listOfNotNull(
        pluralStringResource(R.plurals.find_moderators, server.moderators, server.moderators),
        if (hours > 0) pluralStringResource(R.plurals.find_response_hours, hours, hours) else null,
    ).joinToString(SEPARATOR)
}

private fun DirectoryServer.Places.label(): Int = when (this) {
    DirectoryServer.Places.Plenty -> R.string.find_places_plenty

    DirectoryServer.Places.Few -> R.string.find_places_few

    // a full server is not offered
    DirectoryServer.Places.Full, DirectoryServer.Places.Unknown -> R.string.find_places
}

private val DirectoryServer.blueskyLabel: Int
    get() = if (bluesky) R.string.find_bluesky_yes else R.string.find_bluesky_no

private const val SEPARATOR = " · "
private const val BYTES_PER_MEGABYTE = 1_000_000L
