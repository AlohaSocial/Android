// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.navigation.SearchKey
import social.aloha.core.ui.LocalReselections
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.StatusActions
import social.aloha.core.ui.StatusNavigation
import social.aloha.core.ui.rememberThreadRoutedActions

/**
 * Search and Discover in one place: people, hashtags and posts on the reader's server, from anywhere by
 * their address, and [discover]'s tabs while the field is at rest. The field in use and empty, the recent
 * searches show, and [trending] under them. A post found opens its thread, where it is acted on; a pasted
 * address that names one post or person opens it.
 *
 * With [accountButton] this is the Discover destination: it stands beside the field, there is nothing to go
 * back to, and leaving a search returns to the tabs. Otherwise it lies over the screen it was opened from, on
 * the field, or on the tabs where [key] names one.
 */
@Composable
public fun SearchRoute(
    key: SearchKey,
    navigation: StatusNavigation,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    accountButton: (@Composable () -> Unit)? = null,
    trending: @Composable (header: @Composable () -> Unit) -> Unit = { it() },
    discover: @Composable () -> Unit = {},
) {
    val viewModel = hiltViewModel<SearchViewModel, SearchViewModel.Factory>(key = key.toString()) { it.create(key) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = RichTextColors.fromTheme()
    val nav by rememberUpdatedState(navigation)
    LaunchedEffect(colors) { viewModel.onColors(colors) }
    LaunchedEffect(state.found) {
        when (val found = state.found) {
            is Found.Post -> nav.openThread(found.statusId)
            is Found.Person -> nav.openProfile(found.accountId, null)
            is Found.Web -> nav.openWeb(found.url)
            null -> return@LaunchedEffect
        }
        viewModel.onFoundShown()
    }
    // a post found is read here and acted on in its thread
    val rowActions = rememberThreadRoutedActions(navigation)
    SearchScreen(
        state,
        SearchActions(
            viewModel::onQuery,
            viewModel::onSubmit,
            viewModel::onClearRecent,
            onBack,
            onTag = { nav.openTag(it) },
            onPerson = viewModel::onPerson,
        ),
        rowActions,
        modifier,
        SearchPlace(rests = accountButton != null || key.discover != null, accountButton, trending, discover),
    )
}

/**
 * What the search screen asks for: typing, a submit, clearing the recent searches, leaving, and what an
 * intent opens, a hashtag's posts or a person.
 */
internal class SearchActions(
    val onQuery: (String) -> Unit,
    val onSubmit: (String) -> Unit,
    val onClearRecent: () -> Unit,
    val onBack: () -> Unit,
    val onTag: (String) -> Unit = {},
    val onPerson: (String) -> Unit = {},
)

/**
 * Where the search screen stands: whether it [rests] on the [discover] tabs while nothing is searched for, the
 * [accountButton] of a top-level destination, and what is [trending] under the recent searches.
 */
internal class SearchPlace(
    val rests: Boolean = false,
    val accountButton: (@Composable () -> Unit)? = null,
    val trending: @Composable (header: @Composable () -> Unit) -> Unit = { it() },
    val discover: @Composable () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchScreen(
    state: SearchUiState,
    actions: SearchActions,
    rowActions: StatusActions,
    modifier: Modifier = Modifier,
    place: SearchPlace = SearchPlace(),
    now: Instant = remember { Instant.now() },
    initiallyEditing: Boolean = !place.rests,
) {
    // typing, the bar is the field; once searched, the query sits in a pill above the results, a tap edits it
    var editing by rememberSaveable { mutableStateOf(initiallyEditing) }
    var part by rememberSaveable { mutableStateOf(Part.All) }
    val resting = place.rests && !editing && state.query.isBlank()
    val title = stringResource(if (resting) R.string.search_discover else R.string.search_title)
    val back: () -> Unit = {
        if (place.rests) {
            actions.onQuery("")
            editing = false
        } else {
            actions.onBack()
        }
    }
    LeavingSearch(enabled = place.rests && !resting, back)
    val submit: (String) -> Unit = { query ->
        actions.onSubmit(query)
        if (query.isNotBlank()) editing = false
    }
    // a page with the field on top, not Material's expanding search bar: this screen never collapses into a
    // bar, and that one answers a back swipe by shrinking itself, which could leave it half shrunk, a
    // rounded sheet with the field in its middle and nothing below. Back is the navigation's, as elsewhere
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        topBar = {
            SearchBar(state.query, resting, editing, place.accountButton, actions, back, submit) { editing = true }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val intents = remember(state.query) { intentsFor(state.query) }
            if (editing) Intents(intents) { it.open(actions, submit) { picked -> part = picked } }
            Box(Modifier.weight(1f)) {
                when {
                    resting -> place.discover()

                    // nothing typed: the recent searches, and what is going on
                    state.query.isBlank() -> place.trending { Recent(state.recent, actions.onClearRecent, submit) }

                    else -> Found(state, rowActions, now, part) { part = it }
                }
            }
        }
    }
}

/** While [enabled], going back and the destination tapped again both leave the search through [onLeave]. */
@Composable
private fun LeavingSearch(enabled: Boolean, onLeave: () -> Unit) {
    BackHandler(enabled, onLeave)
    val leave by rememberUpdatedState(onLeave)
    val searching by rememberUpdatedState(enabled)
    val reselections = LocalReselections.current
    LaunchedEffect(reselections) { reselections.collect { if (searching) leave() } }
}

/** Does what this offers: opens it, or searches for it with its part of the answer picked. */
private fun SearchIntent.open(actions: SearchActions, submit: (String) -> Unit, onPart: (Part) -> Unit) = when (this) {
    is SearchIntent.OpenUrl -> submit(url)

    is SearchIntent.Tag -> actions.onTag(name)

    is SearchIntent.Person -> actions.onPerson(handle)

    is SearchIntent.Posts -> {
        onPart(Part.Posts)
        submit(query)
    }

    is SearchIntent.Accounts -> {
        onPart(Part.Accounts)
        submit(query)
    }
}

/** The recent searches, one rounded group of rows, each searched again on a tap; nothing when there are none. */
@Composable
private fun Recent(recent: List<String>, onClear: () -> Unit, onSubmit: (String) -> Unit) {
    if (recent.isEmpty()) return
    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = AlohaSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.search_recent),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = onClear) { Text(stringResource(R.string.search_recent_clear)) }
        }
        Column(Modifier.padding(horizontal = AlohaSpacing.s)) {
            recent.forEachIndexed { index, query ->
                Grouped(index, recent.size) {
                    ListItem(
                        leadingContent = { Icon(AlohaIcons.Recent, contentDescription = null) },
                        modifier = Modifier.clickable { onSubmit(query) },
                    ) { Text(query, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}
