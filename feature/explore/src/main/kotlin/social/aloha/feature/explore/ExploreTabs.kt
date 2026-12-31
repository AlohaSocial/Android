// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.time.Instant
import social.aloha.core.data.explore.Explore
import social.aloha.core.data.explore.People
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.Account
import social.aloha.core.model.Card
import social.aloha.core.model.Tag
import social.aloha.core.network.endpoints.DirectoryOrder
import social.aloha.core.ui.AccountRow
import social.aloha.core.ui.LocalSensitiveMediaPolicy
import social.aloha.core.ui.PostDivider
import social.aloha.core.ui.RichLinkTarget
import social.aloha.core.ui.Skeleton
import social.aloha.core.ui.Sparkline
import social.aloha.core.ui.StatusActions
import social.aloha.core.ui.StatusCard
import social.aloha.core.ui.StatusRowMapper
import social.aloha.core.ui.rememberTopScroll

/** Search's trending posts under [header], or why there are none. */
@Composable
internal fun TrendingPosts(
    state: ExploreUiState,
    mapper: StatusRowMapper,
    rowActions: StatusActions,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val posts = (state.posts as? Load.Loaded)?.value.orEmpty()
    val rows = remember(posts, mapper, state.viewer) { posts.map { mapper.map(it, state.viewer) } }
    val now = remember(posts) { Instant.now() }
    LazyColumn(modifier.fillMaxSize()) {
        item(key = "header") { header() }
        if (state.trends) {
            item(key = "title") { SectionTitle(R.string.explore_posts_title) }
            when (state.posts) {
                Load.Waiting -> item(key = "waiting") { Skeleton(rows = WAITING_ROWS) }

                is Load.Failed -> item(key = "failed") {
                    Failed(state.posts.trouble, onRetry, Modifier.fillMaxWidth())
                }

                is Load.Loaded -> if (rows.isEmpty()) item(key = "none") { Empty(R.string.explore_posts_none) }
            }
            items(rows, key = { "p:${it.rowId}" }) { row ->
                StatusCard(row, now, LocalSensitiveMediaPolicy.current, rowActions, showActions = false)
                PostDivider()
            }
        }
    }
}

/**
 * Trending hashtags, each with how much it was used today and its use over the days the server keeps, as a
 * small curve; then what trends on Bluesky, and the trending links. Aloha Social keeps one day of history and
 * no count of people, so no curve is drawn and no number of people is claimed.
 */
@Composable
internal fun HashtagsTab(
    tags: List<Tag>,
    state: ExploreUiState,
    actions: ExploreActions,
    rowActions: StatusActions,
    bluesky: BlueskyDiscoveryUiState = BlueskyDiscoveryUiState(),
) {
    val list = rememberLazyListState()
    rememberTopScroll(list)
    LazyColumn(Modifier.fillMaxSize(), list) {
        if (state.aloha) {
            stickyHeader(key = "periods") {
                Chips {
                    Explore.PERIODS.forEach { period ->
                        FilterChip(
                            selected = period == state.period,
                            onClick = { actions.onPeriod(period) },
                            label = { Text(stringResource(periodName(period))) },
                        )
                    }
                }
            }
        }
        item(key = "h:tags") { SectionTitle(R.string.explore_hashtags_title) }
        if (tags.isEmpty()) item(key = "none") { Empty(R.string.explore_hashtags_none) }
        items(tags, key = { it.name }) { tag ->
            // a tag the server sent no history for says nothing of its use, rather than none
            val uses = tag.history.firstOrNull()?.usesCount
            ListItem(
                leadingContent = { Icon(AlohaIcons.Hashtag, contentDescription = null) },
                supportingContent = uses?.let { { Text(pluralStringResource(R.plurals.explore_uses, it, it)) } },
                // the server sends the newest day first
                trailingContent = if (tag.hasOnlyOneBucket) {
                    null
                } else {
                    { Sparkline(remember(tag) { tag.history.reversed().map { it.usesCount } }) }
                },
                modifier = Modifier.clickable { rowActions.onLink(RichLinkTarget.Hashtag(tag.name)) },
            ) { Text("#${tag.name}") }
        }
        blueskyTrends(bluesky) { trend ->
            val destination = if (trend.feed.isNotEmpty()) {
                ExploreDestination.BlueskyFeed(trend.feed, trend.title)
            } else {
                ExploreDestination.Search(trend.search.ifEmpty { trend.topic })
            }
            actions.onOpen(destination)
        }
        trendingLinks(state.links) { url, title ->
            // Aloha Social lists the posts that share a link; elsewhere the page itself opens
            if (state.aloha) actions.onOpen(ExploreDestination.LinkPosts(url, title)) else actions.onWeb(url)
        }
    }
}

private fun LazyListScope.trendingLinks(links: List<Card>, onOpen: (url: String, title: String) -> Unit) {
    section(R.string.explore_links, links.isNotEmpty()) {
        items(links, key = { "l:${it.url ?: it.title}" }) { card ->
            ListItem(
                overlineContent = { Text(card.displayProvider, maxLines = 1) },
                supportingContent = card.description.takeIf { it.isNotBlank() }?.let {
                    { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                },
                trailingContent = card.image?.let { image ->
                    {
                        AsyncImage(
                            model = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(THUMBNAIL).clip(RoundedCornerShape(AlohaSpacing.xs)),
                        )
                    }
                },
                modifier = Modifier.clickable(enabled = card.url != null) {
                    card.url?.let { onOpen(it, card.title) }
                },
            ) { Text(card.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            HorizontalDivider()
        }
    }
}

/**
 * Who to follow: who the reader's follows follow, those suggested, which can be dismissed, those popular here,
 * and last the server's own directory, only the accounts here that chose to be found, as far as it is paged.
 */
@Composable
internal fun PeopleTab(
    people: People,
    state: ExploreUiState,
    mapper: StatusRowMapper,
    actions: ExploreActions,
    rowActions: StatusActions,
    bluesky: BlueskyDiscoveryUiState = BlueskyDiscoveryUiState(),
) {
    val directory = state.directory
    val list = rememberLazyListState()
    rememberTopScroll(list)
    LazyColumn(Modifier.fillMaxSize(), list) {
        if (state.aloha) {
            item(key = "graph") {
                ListItem(
                    leadingContent = { Icon(AlohaIcons.Members, contentDescription = null) },
                    supportingContent = { Text(stringResource(R.string.explore_follow_graph_note)) },
                    modifier = Modifier.clickable { actions.onOpen(ExploreDestination.FollowGraph) },
                ) { Text(stringResource(R.string.explore_follow_graph)) }
                HorizontalDivider()
            }
        }
        if (people.isEmpty && directory.end && directory.accounts.isEmpty()) {
            item(key = "none") { Empty(R.string.explore_people_none) }
        }
        section(R.string.explore_suggested, people.suggestions.isNotEmpty()) {
            items(people.suggestions, key = { "s:${it.id}" }) { suggestion ->
                Person(suggestion.account, mapper, rowActions) {
                    IconButton(onClick = { actions.onDismiss(suggestion.id) }) {
                        Icon(
                            AlohaIcons.Close,
                            stringResource(R.string.explore_dismiss, suggestion.account.bestDisplayName),
                        )
                    }
                }
            }
        }
        blueskyPeople(bluesky) { rowActions.onLink(RichLinkTarget.Mention(null, it)) }
        section(R.string.explore_popular, people.popular.isNotEmpty()) {
            items(people.popular, key = { "p:${it.id}" }) { Person(it, mapper, rowActions) }
        }
        section(R.string.explore_directory, true) {
            item(key = "order") {
                Chips {
                    DirectoryOrder.entries.forEach { order ->
                        FilterChip(
                            selected = order == directory.order,
                            onClick = { actions.onOrder(order) },
                            label = { Text(stringResource(orderName(order))) },
                        )
                    }
                }
            }
            items(directory.accounts, key = { "d:${it.id}" }) { Person(it, mapper, rowActions) }
            item(key = "footer") { DirectoryFooter(directory, actions) }
        }
    }
}

@Composable
private fun DirectoryFooter(directory: Directory, actions: ExploreActions) {
    when {
        directory.trouble != null -> Failed(directory.trouble, actions::onMoreDirectory, Modifier.fillMaxWidth())

        !directory.end && !directory.loading -> TextButton(
            onClick = actions::onMoreDirectory,
            modifier = Modifier.fillMaxWidth().padding(AlohaSpacing.s),
        ) { Text(stringResource(R.string.explore_more)) }

        else -> Unit
    }
    Text(
        stringResource(R.string.explore_directory_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(AlohaSpacing.m),
    )
}

@Composable
internal fun Person(
    account: Account,
    mapper: StatusRowMapper,
    rowActions: StatusActions,
    trailing: (@Composable () -> Unit)? = null,
) {
    val row = remember(account, mapper) { mapper.author(account) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AccountRow(row, account.emojis, onOpen = { rowActions.onProfile(account.id) }, Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(
                rememberScrollState(),
            ).padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.xs),
        ) { content() }
    }
}

/** A heading and what is under it, where there is anything. */
internal fun LazyListScope.section(heading: Int, shown: Boolean, content: LazyListScope.() -> Unit) {
    if (!shown) return
    item(key = "h:$heading") { SectionTitle(heading) }
    content()
}

@Composable
internal fun SectionTitle(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s)
            .semantics { heading() },
    )
}

private fun periodName(period: String): Int = when (period) {
    "1h" -> R.string.explore_period_hour
    "12h" -> R.string.explore_period_half_day
    "3d" -> R.string.explore_period_three_days
    "10d" -> R.string.explore_period_ten_days
    else -> R.string.explore_period_day
}

private fun orderName(order: DirectoryOrder): Int = when (order) {
    DirectoryOrder.Active -> R.string.explore_order_active
    DirectoryOrder.New -> R.string.explore_order_new
}

private val THUMBNAIL = 64.dp
private const val WAITING_ROWS = 3
