// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.text.NumberFormat
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.AllowedInteractions
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.Card
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.Poll
import social.aloha.core.model.Reaction
import social.aloha.core.model.ReplyApproval
import social.aloha.core.model.SensitiveMediaPolicy
import social.aloha.core.model.StatusPlace

/**
 * The place, tagged people, archive, AI and reply approval marks under a post; the place opens its posts
 * through [onPlace].
 */
@Composable
internal fun MetaChips(row: StatusRowUi, onPlace: (StatusPlace) -> Unit = {}) {
    if (!row.hasMeta) return
    val place = row.place
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        if (place != null) {
            val open = stringResource(R.string.status_place_open)
            MetaLabel(AlohaIcons.Place, place.label, Modifier.clickable(onClickLabel = open) { onPlace(place) })
        }
        taggedText(row.tagged)?.let { MetaLabel(AlohaIcons.Members, it) }
        if (row.archived) MetaLabel(AlohaIcons.Archived, stringResource(R.string.status_archived))
        if (row.marks.aiGenerated) MetaLabel(AlohaIcons.Intelligence, stringResource(R.string.status_ai_generated))
        approvalLabel(row.marks.approval)?.let { MetaLabel(AlohaIcons.Reply, stringResource(it)) }
        if (row.marks.held) MetaLabel(AlohaIcons.Schedule, stringResource(R.string.status_delivery_held))
        viewsText(row.marks.views)?.let { MetaLabel(AlohaIcons.Statistics, it) }
    }
}

private val StatusRowUi.hasMeta: Boolean
    get() = place != null || tagged.isNotEmpty() || archived || marks.labelled

/** "12 views", where the reader sees counts and there are any; null otherwise. */
@Composable
private fun viewsText(views: Int?): String? = views?.takeIf { it > 0 && LocalReadingStyle.current.showCounts }?.let {
    pluralStringResource(R.plurals.status_views, it, NumberFormat.getIntegerInstance().format(it))
}

private fun approvalLabel(approval: ReplyApproval?): Int? = when (approval) {
    ReplyApproval.Pending -> R.string.status_reply_pending
    ReplyApproval.Rejected -> R.string.status_reply_rejected
    ReplyApproval.Approved, null -> null
}

/** The marks [MetaChips] shows under a post, as a screen reader says them. */
@Composable
internal fun spokenMeta(row: StatusRowUi): List<String> = listOfNotNull(
    taggedText(row.tagged),
    row.place?.let { stringResource(R.string.status_place, it.label) },
    stringResource(R.string.status_archived).takeIf { row.archived },
    stringResource(R.string.status_ai_generated).takeIf { row.marks.aiGenerated },
    approvalLabel(row.marks.approval)?.let { stringResource(it) },
    stringResource(R.string.status_delivery_held).takeIf { row.marks.held },
    viewsText(row.marks.views),
)

/** Who is in a post's pictures: "With Ana", or the first two names and how many more; null for nobody. */
@Composable
internal fun taggedText(names: List<String>): String? = when (names.size) {
    0 -> null
    1 -> stringResource(R.string.status_tagged_one, names[0])
    2 -> stringResource(R.string.status_tagged_two, names[0], names[1])
    else -> pluralStringResource(R.plurals.status_tagged_more, names.size - 2, names[0], names[1], names.size - 2)
}

@Composable
private fun MetaLabel(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = Modifier.clip(MaterialTheme.shapes.small).then(modifier),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outline),
        color = Color.Transparent,
    ) {
        Row(
            Modifier.padding(horizontal = AlohaSpacing.s, vertical = AlohaSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.xs),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(META_ICON))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val META_ICON = 18.dp
