// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.AnnualHashtag
import social.aloha.core.model.AnnualReport
import social.aloha.core.ui.LocalReadingStyle
import social.aloha.core.ui.rememberReducedMotion
import social.aloha.core.ui.shareImage

/** One card of a year told as a story, only made for what the year holds; the first and last always are. */
internal sealed interface YearCard {
    data object Opening : YearCard

    data object Numbers : YearCard

    data object Months : YearCard

    data class Hashtags(val tags: List<AnnualHashtag>) : YearCard

    data class TopPosts(val posts: List<TopPost>) : YearCard

    data object Closing : YearCard
}

/** The cards of [report], whose top posts are [posts]. */
internal fun yearCards(report: AnnualReport, posts: List<TopPost>): List<YearCard> = buildList {
    add(YearCard.Opening)
    add(YearCard.Numbers)
    if (report.data.timeSeries.any { it.statuses > 0 }) add(YearCard.Months)
    report.data.topHashtags.take(TOP_TAGS).takeIf { it.isNotEmpty() }?.let { add(YearCard.Hashtags(it)) }
    if (posts.isNotEmpty()) add(YearCard.TopPosts(posts))
    add(YearCard.Closing)
}

/**
 * The year [report] as full-screen cards, paged by swipe or by a tap on either side, each one shared as
 * a picture. The cards never move on by themselves, so none changes while it is being read.
 */
@Composable
internal fun YearStoryDialog(report: AnnualReport, posts: List<TopPost>, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        YearStory(report, posts, onClose)
    }
}

@Composable
internal fun YearStory(report: AnnualReport, posts: List<TopPost>, onClose: () -> Unit) {
    val cards = remember(report, posts) { yearCards(report, posts) }
    val pager = rememberPagerState { cards.size }
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(AlohaSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
        ) {
            Segments(cards.size, pager.currentPage)
            IconButton(onClick = onClose) { Icon(AlohaIcons.Close, stringResource(R.string.year_story_close)) }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                ShareableCard(report, cards[page]) { forward ->
                    val next = (page + if (forward) 1 else -1).coerceIn(cards.indices)
                    scope.launch { if (reduced) pager.scrollToPage(next) else pager.animateScrollToPage(next) }
                }
            }
        }
    }
}

@Composable
private fun Segments(count: Int, current: Int) {
    val label = stringResource(R.string.year_story_position, current + 1, count)
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            liveRegion = LiveRegionMode.Polite
        },
        horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.xxs),
    ) {
        repeat(count) {
            val color = if (it <=
                current
            ) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
            Box(Modifier.weight(1f).height(SEGMENT).background(color, CircleShape))
        }
    }
}

/** A card, drawn into a layer as well, which its share button hands on as a picture. */
@Composable
private fun ShareableCard(report: AnnualReport, card: YearCard, onStep: (forward: Boolean) -> Unit) {
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
    ) {
        Box(
            Modifier.weight(1f)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
                .background(MaterialTheme.colorScheme.primaryContainer)
                .pointerInput(rtl) {
                    detectTapGestures { offset ->
                        val zone = offset.x * ZONES
                        val back = if (rtl) zone > size.width * (ZONES - 1) else zone < size.width
                        onStep(!back)
                    }
                }
                .padding(AlohaSpacing.l),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
            ) {
                CardContent(report, card)
            }
        }
        FilledTonalButton(onClick = { scope.launch { shareImage(context, layer.toImageBitmap().asAndroidBitmap()) } }) {
            Icon(AlohaIcons.Share, null, Modifier.size(SHARE_ICON))
            Spacer(Modifier.size(AlohaSpacing.s))
            Text(stringResource(R.string.year_story_share))
        }
    }
}

@Composable
private fun ColumnScope.CardContent(report: AnnualReport, card: YearCard) {
    when (card) {
        YearCard.Opening -> Opening(report)

        YearCard.Numbers -> Numbers(report)

        YearCard.Months -> {
            Title(stringResource(R.string.year_story_months))
            Months(report)
        }

        is YearCard.Hashtags -> {
            Title(stringResource(R.string.year_hashtags))
            card.tags.forEach { Line("#${it.name}") }
        }

        is YearCard.TopPosts -> TopPosts(card.posts)

        YearCard.Closing -> Big(stringResource(R.string.year_story_closing, report.year))
    }
}

@Composable
private fun Opening(report: AnnualReport) {
    Big(stringResource(R.string.year_heading, report.year))
    archetype(report.data.archetype)?.let { (name, line) ->
        Title(stringResource(name))
        Line(stringResource(line))
    }
}

@Composable
private fun Numbers(report: AnnualReport) {
    val data = report.data
    val posts = pluralStringResource(R.plurals.year_posts, data.totalStatuses, data.totalStatuses)
    val busiest = data.busiestMonth?.let { monthName(it.month) }
    Big(if (busiest != null) stringResource(R.string.year_posts_busiest, posts, busiest) else posts)
    if (LocalReadingStyle.current.showCounts) {
        Line(pluralStringResource(R.plurals.year_followers, data.totalFollowers, data.totalFollowers))
    }
}

@Composable
private fun TopPosts(posts: List<TopPost>) {
    Title(stringResource(R.string.year_top_posts))
    posts.forEach { post ->
        Text(
            stringResource(why(post.why)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Line(post.text.ifBlank { stringResource(R.string.year_post_no_text) }, lines = POST_LINES)
    }
}

@Composable
private fun Big(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun Line(text: String, lines: Int = Int.MAX_VALUE) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        textAlign = TextAlign.Center,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

private val SEGMENT = 4.dp
private val SHARE_ICON = 18.dp
private const val POST_LINES = 3

/** A tap in the first of this many parts of a card, from the side the reader came from, goes back. */
private const val ZONES = 3
