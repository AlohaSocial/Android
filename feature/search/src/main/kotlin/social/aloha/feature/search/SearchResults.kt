// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import social.aloha.core.data.Trouble
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.ui.AccountRow
import social.aloha.core.ui.EmptyState
import social.aloha.core.ui.LocalSensitiveMediaPolicy
import social.aloha.core.ui.RichLinkTarget
import social.aloha.core.ui.Skeleton
import social.aloha.core.ui.StatusActions
import social.aloha.core.ui.StatusCard
import social.aloha.core.ui.TroubleStrip

/** What was found for what is typed, or why there is nothing. */
@Composable
internal fun Found(state: SearchUiState, rowActions: StatusActions, now: Instant, part: Part, onPart: (Part) -> Unit) {
    val trouble = state.trouble
    when {
        state.searched && state.empty -> EmptyState(stringResource(R.string.search_nothing, state.query.trim()))
        state.searched -> Results(state, rowActions, now, part, onPart)
        trouble != null -> Trouble(trouble)
        else -> Skeleton()
    }
}

/** Which of the answer's parts show; all of them unless one is picked. */
internal enum class Part(val title: Int) {
    All(R.string.search_all),
    Accounts(R.string.search_accounts),
    Hashtags(R.string.search_hashtags),
    Posts(R.string.search_posts),
}

/** The answer, the part picked alone, or all of it while the part picked found nothing. */
@Composable
private fun Results(
    state: SearchUiState,
    rowActions: StatusActions,
    now: Instant,
    picked: Part,
    onPart: (Part) -> Unit,
) {
    val part = picked.takeIf { state.has(it) } ?: Part.All
    val shown = { which: Part, has: Boolean -> has && (part == Part.All || part == which) }
    LazyColumn(Modifier.fillMaxSize()) {
        stickyHeader(key = "parts") { Parts(state, part, onPart) }
        section(R.string.search_accounts, shown(Part.Accounts, state.accounts.isNotEmpty())) {
            itemsIndexed(state.accounts, key = { _, person -> "a:${person.author.id}" }) { index, person ->
                Grouped(index, state.accounts.size, Modifier.padding(horizontal = AlohaSpacing.s)) {
                    AccountRow(person.author, person.emojis, onOpen = { rowActions.onProfile(person.author.id) })
                }
            }
        }
        section(R.string.search_hashtags, shown(Part.Hashtags, state.hashtags.isNotEmpty())) {
            itemsIndexed(state.hashtags, key = { _, tag -> "t:${tag.name}" }) { index, tag ->
                Grouped(index, state.hashtags.size, Modifier.padding(horizontal = AlohaSpacing.s)) {
                    ListItem(
                        leadingContent = { Icon(AlohaIcons.Hashtag, contentDescription = null) },
                        modifier = Modifier.clickable { rowActions.onLink(RichLinkTarget.Hashtag(tag.name)) },
                    ) { Text("#${tag.name}") }
                }
            }
        }
        section(R.string.search_posts, shown(Part.Posts, state.posts.isNotEmpty())) {
            itemsIndexed(state.posts, key = { _, row -> "p:${row.rowId}" }) { index, row ->
                Grouped(index, state.posts.size, Modifier.padding(horizontal = AlohaSpacing.s)) {
                    StatusCard(row, now, LocalSensitiveMediaPolicy.current, rowActions, showActions = false)
                }
            }
        }
    }
}

/** The parts the answer has, as filter chips above it, as Gmail puts its filters above the mail it found. */
@Composable
private fun Parts(state: SearchUiState, part: Part, onPart: (Part) -> Unit) {
    val present = Part.entries.filter(state::has)
    // one part found leaves nothing to choose between
    if (present.size <= 2) return
    Surface(color = MaterialTheme.colorScheme.surface) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = AlohaSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
        ) {
            items(present, key = { it.name }) {
                FilterChip(
                    selected = it == part,
                    onClick = { onPart(it) },
                    label = { Text(stringResource(it.title)) },
                )
            }
        }
    }
}

/**
 * One row of a rounded group, as Gmail draws its lists: the group's ends round off, the rows between meet
 * with small corners and a sliver of space, and the rows sit on a tone of their own.
 */
@Composable
internal fun Grouped(index: Int, count: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val large = GROUP_CORNER
    val small = ROW_CORNER
    val shape = RoundedCornerShape(
        topStart = if (index == 0) large else small,
        topEnd = if (index == 0) large else small,
        bottomStart = if (index == count - 1) large else small,
        bottomEnd = if (index == count - 1) large else small,
    )
    val tone = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(shape = shape, color = tone, modifier = modifier.padding(vertical = ROW_GAP)) {
        // a list row paints the surface colour; within the group, that is the group's tone
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = tone), content = content)
    }
}

/** Whether the answer has anything in [part]; all of it always counts. */
private fun SearchUiState.has(part: Part): Boolean = when (part) {
    Part.All -> true
    Part.Accounts -> accounts.isNotEmpty()
    Part.Hashtags -> hashtags.isNotEmpty()
    Part.Posts -> posts.isNotEmpty()
}

/** A heading and what is under it, where there is anything. */
private fun LazyListScope.section(heading: Int, shown: Boolean, content: LazyListScope.() -> Unit) {
    if (!shown) return
    item(key = "h:$heading") {
        Text(
            stringResource(heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s)
                .semantics { heading() },
        )
    }
    content()
}

@Composable
private fun Trouble(trouble: Trouble) {
    TroubleStrip(stringResource(if (trouble == Trouble.Offline) R.string.search_offline else R.string.search_error))
}

private val GROUP_CORNER = 24.dp
private val ROW_CORNER = 4.dp
private val ROW_GAP = 1.dp
