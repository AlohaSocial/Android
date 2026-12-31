// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.Status

/**
 * A post as a square of its first picture, or of its blur alone where it is marked sensitive, a video with its
 * mark in the corner. A tap opens it; with [onRemove], a long press or the screen reader's action takes it out
 * of the collection it is in.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
public fun PostSquare(
    post: Status,
    onOpen: (statusId: String) -> Unit,
    modifier: Modifier = Modifier,
    onRemove: ((statusId: String) -> Unit)? = null,
) {
    val shown = post.displayed
    val first = shown.mediaAttachments.firstOrNull()
    var menu by remember { mutableStateOf(false) }
    val label = label(shown, first)
    val open = stringResource(R.string.square_open)
    val remove = stringResource(R.string.square_remove)
    Box(
        modifier.aspectRatio(1f).padding(GAP)
            .combinedClickable(onClick = { onOpen(post.id) }, onLongClick = onRemove?.let { { menu = true } })
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick(open) {
                    onOpen(post.id)
                    true
                }
                if (onRemove != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(remove) {
                            onRemove(post.id)
                            true
                        },
                    )
                }
            },
    ) {
        first?.let {
            SquarePicture(
                it,
                covered =
                    shown.sensitive && !LocalSensitiveMediaPolicy.current.allowsAutomaticReveal,
            )
        }
        if (first?.type?.isVideo == true) VideoMark(Modifier.align(Alignment.TopEnd))
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(remove) },
                leadingIcon = { Icon(AlohaIcons.Remove, contentDescription = null) },
                onClick = {
                    menu = false
                    onRemove?.invoke(post.id)
                },
            )
        }
    }
}

/** Says a square is a video, readable on a bright frame as on a dark one. */
@Composable
private fun VideoMark(modifier: Modifier) {
    Icon(
        AlohaIcons.Video,
        contentDescription = null,
        tint = Color.White,
        modifier = modifier.padding(AlohaSpacing.xs)
            .background(Color.Black.copy(alpha = MARK_SCRIM), RoundedCornerShape(MARK_CORNER))
            .padding(MARK_GAP).size(MARK),
    )
}

/** The side of a [PostSquare] in a grid: three across on a phone. */
public val PostSquareSize: Dp = 112.dp
private val GAP = 1.dp
private val MARK = 16.dp
private val MARK_GAP = 2.dp
private val MARK_CORNER = 4.dp
private const val MARK_SCRIM = 0.6f

/** What a square is called aloud: who posted, what its picture shows, and whether it is marked sensitive. */
@Composable
private fun label(post: Status, first: MediaAttachment?): String = listOfNotNull(
    stringResource(
        if (first?.type?.isVideo == true) R.string.square_video else R.string.square_post,
        post.account.bestDisplayName,
    ),
    first?.description?.takeIf { it.isNotBlank() } ?: stringResource(R.string.square_no_alt),
    stringResource(R.string.square_sensitive).takeIf { post.sensitive },
).joinToString(", ")

/** The picture filling its square, or [covered] its blur alone under the sensitive mark. */
@Composable
private fun BoxScope.SquarePicture(picture: MediaAttachment, covered: Boolean) {
    if (!covered) return MediaImage(picture, contentDescription = null, Modifier.fillMaxSize(), fitToAspect = false)
    val fill = Modifier.fillMaxSize()
    rememberBlurHashPainter(picture.blurhash)?.let { Image(it, null, fill, contentScale = ContentScale.Crop) }
        ?: Box(fill.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    Icon(AlohaIcons.Sensitive, contentDescription = null, modifier = Modifier.align(Alignment.Center))
}
