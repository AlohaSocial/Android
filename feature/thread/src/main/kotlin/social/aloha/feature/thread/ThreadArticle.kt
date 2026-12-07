// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.AttachmentKind
import social.aloha.core.ui.MediaImage
import social.aloha.core.ui.ProvideLinkRouting
import social.aloha.core.ui.RichLinkTarget
import social.aloha.core.ui.StatusRowUi
import social.aloha.core.ui.fullDate
import social.aloha.core.ui.readingColumn

/**
 * The focused post's author's own thread through it: the posts by that author directly above it, the
 * focused post, and each reply of theirs to their own last one below it. Others' replies are left out.
 */
internal fun selfThread(items: List<ThreadItem>): List<StatusRowUi> {
    val posts = items.filterIsInstance<ThreadItem.Post>()
    val at = posts.indexOfFirst { it.focused }
    if (at < 0) return emptyList()
    val author = posts[at].row.author.id
    val above = posts.subList(0, at).takeLastWhile { it.depth == 0 && it.row.author.id == author }
    val below = buildList {
        var depth = 1
        for (post in posts.subList(at + 1, posts.size)) {
            if (post.depth < depth) break
            if (post.depth == depth && post.row.author.id == author) {
                add(post)
                depth++
            }
        }
    }
    return (above + posts[at] + below).map { it.row }
}

/** How many words [rows] hold, their warnings and their text. */
internal fun wordsIn(rows: List<StatusRowUi>): Int =
    rows.sumOf { row -> "${row.spoiler ?: ""} ${row.body}".split(WHITESPACE).count { it.isNotEmpty() } }

/** Minutes [words] take to read at an even pace, never less than one. */
internal fun readingMinutes(words: Int): Int = maxOf(1, (words + WORDS_A_MINUTE - 1) / WORDS_A_MINUTE)

/**
 * What reads as one article: the author's own thread through the focused post, or the focused post alone
 * when it is long; null when there is neither.
 */
internal fun articleOf(items: List<ThreadItem>): List<StatusRowUi>? {
    val thread = selfThread(items)
    return thread.takeIf { it.size > 1 || (it.isNotEmpty() && wordsIn(it) >= LONG_POST_WORDS) }
}

/** The menu item that reads the post or the author's thread as one article, where there is one. */
@Composable
internal fun rememberArticle(items: List<ThreadItem>, onLink: (RichLinkTarget) -> Unit): Pair<Int, () -> Unit>? {
    val article = remember(items) { articleOf(items) } ?: return null
    var reading by rememberSaveable { mutableStateOf(false) }
    if (reading) ThreadArticle(article, onLink) { reading = false }
    return R.string.thread_read_article to { reading = true }
}

/**
 * [rows] read as one article, one post running into the next, under who wrote it, when, and how long it
 * takes to read; its links are routed through [onLink].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThreadArticle(rows: List<StatusRowUi>, onLink: (RichLinkTarget) -> Unit, onDismiss: () -> Unit) {
    val first = rows.firstOrNull() ?: return
    val title = stringResource(
        if (rows.size > 1) R.string.thread_article_title else R.string.thread_article_post_title,
        first.author.plainName,
    )
    val minutes = remember(rows) { readingMinutes(wordsIn(rows)) }
    val time = pluralStringResource(R.plurals.thread_article_minutes, minutes, minutes)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.semantics { paneTitle = title },
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(AlohaIcons.Close, stringResource(R.string.thread_article_close))
                        }
                    },
                )
            },
        ) { padding ->
            ProvideLinkRouting(onLink) {
                LazyColumn(
                    Modifier.padding(padding).fillMaxSize().readingColumn(),
                    contentPadding = PaddingValues(AlohaSpacing.l),
                    verticalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
                ) {
                    item {
                        Text(
                            "${first.author.handle} · ${fullDate(first.createdAt)} · $time",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    items(rows, key = { it.rowId }) { ArticlePart(it) }
                }
            }
        }
    }
}

/** One post of the article: its warning, its words, and its pictures, a sensitive one left to the thread. */
@Composable
private fun ArticlePart(row: StatusRowUi) {
    Column(verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
        row.spoiler?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        if (row.body.isNotEmpty()) Text(row.body, style = MaterialTheme.typography.bodyLarge)
        row.media.filter { it.type == AttachmentKind.Image }.forEach { picture ->
            if (row.sensitive) {
                Text(
                    stringResource(R.string.thread_article_sensitive),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                MediaImage(
                    picture,
                    picture.description?.takeIf { it.isNotBlank() },
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium),
                )
            }
        }
    }
}

private val WHITESPACE = Regex("\\s+")

/** A steady adult pace for reading on a screen. */
private const val WORDS_A_MINUTE = 230

/** From here a single post reads better as an article than in the thread: a few minutes' reading. */
private const val LONG_POST_WORDS = 300
