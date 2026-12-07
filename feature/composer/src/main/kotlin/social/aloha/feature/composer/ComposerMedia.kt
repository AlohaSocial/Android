// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.designsystem.ContrastLevel
import social.aloha.core.designsystem.black
import social.aloha.core.designsystem.seededColorScheme
import social.aloha.core.intelligence.Drafted
import social.aloha.core.ui.moves

/**
 * The description of one attachment and, for a picture, where its crop keeps in frame: a tap on the
 * picture moves the focal point there. A full-screen dark page, the picture over the field, which has
 * the keyboard at once. A description is what a screen reader says, and what a remote reader's app
 * shows, in place of the picture. Closing the page keeps what was written, as Done does: a
 * description is never thrown away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaEditor(
    attachment: Attachment,
    video: VideoInfo?,
    drafts: AltTextDrafts?,
    unchecked: Boolean = false,
    onDone: (String, Focus?, MediaChange?) -> Unit,
) {
    val mark = drafts?.mark.orEmpty()
    val described = remember(attachment.id) { Described(attachment.description, mark, unchecked) }
    var focus by remember(attachment.id) { mutableStateOf(attachment.focus) }
    var filter by remember(attachment.id) { mutableStateOf(attachment.filter) }
    var cut by remember(attachment.id, video) { mutableStateOf(video?.let(VideoEdit::whole)) }
    val finish = {
        val change = when {
            filter != attachment.filter -> MediaChange.Filter(filter)

            // an oversized video is edited whatever was touched; another only when it was
            video != null && cut != null && (cut != VideoEdit.whole(video) || attachment.oversizedLimit != null) ->
                MediaChange.Video(checkNotNull(cut))

            else -> null
        }
        onDone(described.result, focus, change)
    }
    Dialog(
        onDismissRequest = finish,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DarkPage {
            Scaffold(
                topBar = {
                    TopAppBar(
                        // Done keeps what is written, as Back does: a close button too would read as throwing it away
                        title = { Text(stringResource(R.string.composer_media_editor_title)) },
                        actions = {
                            Button(onClick = finish, Modifier.padding(end = AlohaSpacing.s)) {
                                Text(stringResource(R.string.composer_media_done))
                            }
                        },
                    )
                },
            ) { padding ->
                Column(
                    Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                        .padding(horizontal = AlohaSpacing.m),
                    verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
                ) {
                    if (attachment.isPicture) FocusPicker(attachment, focus, filter) { focus = it }
                    if (attachment.filterable) FilterRow(attachment, filter) { filter = it }
                    if (video != null) cut?.let { VideoTrim(attachment, video, it) { changed -> cut = changed } }
                    Drafting(attachment, drafts, described)
                    DescriptionField(described.text, described.mark, described.drafts, described::onTyped)
                    AltTextHelp()
                }
            }
        }
    }
}

/**
 * While nothing is written, a way to draft a description for [attachment] on the device; over one just
 * drafted, the note that it was.
 */
@Composable
private fun Drafting(attachment: Attachment, drafts: AltTextDrafts?, described: Described) {
    if (described.checking) GeneratedNote()
    if (drafts == null || described.text.isNotBlank()) return
    val drafting by drafts.state.collectAsStateWithLifecycle()
    if (!drafts.offers(attachment, drafting.on)) return
    val scope = rememberCoroutineScope()
    var busy by remember(attachment.id) { mutableStateOf(false) }
    var failed by remember(attachment.id) { mutableStateOf(false) }
    DraftButton(busy, failed) {
        scope.launch {
            busy = true
            val drafted = drafts.draft(attachment)
            busy = false
            failed = drafted !is Drafted.Text
            if (drafted is Drafted.Text) described.onDrafted(drafted.text)
        }
    }
}

/**
 * The description, with the keyboard up as soon as the page opens, and again after each of [drafts]; a
 * [mark] after it while the draft is as drafted, which counts toward the limit.
 */
@Composable
private fun DescriptionField(description: String, mark: String?, drafts: Int, onDescription: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus, drafts) { focus.requestFocus() }
    val marked = mark?.length ?: 0
    OutlinedTextField(
        value = description,
        onValueChange = { onDescription(it.take(Attachments.DESCRIPTION_LIMIT - marked)) },
        label = { Text(stringResource(R.string.composer_media_description)) },
        suffix = mark?.let { { Text(it) } },
        supportingText = {
            Text(
                pluralStringResource(
                    R.plurals.composer_media_description_count,
                    Attachments.DESCRIPTION_LIMIT,
                    description.length + marked,
                    Attachments.DESCRIPTION_LIMIT,
                ),
            )
        },
        minLines = 3,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

/** What alt text is and what makes it good, behind a button for whoever asks. */
@Composable
private fun AltTextHelp() {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) {
        Icon(AlohaIcons.Help, contentDescription = null)
        Text(stringResource(R.string.composer_media_alt_help), Modifier.padding(start = AlohaSpacing.xs))
    }
    if (open) {
        Text(
            stringResource(R.string.composer_media_alt_help_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** [content] on a dark page whatever the app's theme, as a picture is best looked at. */
@Composable
private fun DarkPage(content: @Composable () -> Unit) {
    val seed = MaterialTheme.colorScheme.primary.toArgb()
    val dark = remember(seed) { seededColorScheme(seed, dark = true, ContrastLevel.Standard).black() }
    MaterialTheme(colorScheme = dark, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        content()
    }
}

/** What the editor asks to change beyond the words: a picture's filter, or a video's trim and size. */
internal sealed interface MediaChange {
    data class Filter(val filter: PhotoFilter) : MediaChange

    data class Video(val edit: VideoEdit) : MediaChange
}

@Composable
private fun FocusPicker(attachment: Attachment, focus: Focus?, filter: PhotoFilter, onFocus: (Focus) -> Unit) {
    val hint = stringResource(R.string.composer_media_focus_hint)
    // a tap sets the point; a screen reader or a switch picks it from the middle and the edges
    val points = listOf(
        R.string.composer_media_focus_centre to Focus(0f, 0f),
        R.string.composer_media_focus_top to Focus(0f, EDGE),
        R.string.composer_media_focus_bottom to Focus(0f, -EDGE),
        R.string.composer_media_focus_left to Focus(-EDGE, 0f),
        R.string.composer_media_focus_right to Focus(EDGE, 0f),
    ).map { (label, point) -> stringResource(label) to point }
    Column(verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        Box(
            Modifier.fillMaxWidth().heightIn(max = PREVIEW).aspectRatio(1f, matchHeightConstraintsFirst = true)
                .semantics {
                    contentDescription = hint
                    customActions = points.map { (label, point) ->
                        CustomAccessibilityAction(label) {
                            onFocus(point)
                            true
                        }
                    }
                },
        ) {
            // the choice shows over the picture as picked, so trying filters costs nothing
            AsyncImage(
                attachment.source ?: attachment.previewUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = filter.preview(),
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { tap ->
                        // Mastodon's focus runs from −1 to 1 from the centre, with y pointing up
                        onFocus(Focus(tap.x / size.width * 2 - 1, 1 - tap.y / size.height * 2))
                    }
                },
            )
            focus?.let { point ->
                val ring = MaterialTheme.colorScheme.primary
                Canvas(Modifier.fillMaxSize()) {
                    val at = Offset((point.x + 1) / 2 * size.width, (1 - point.y) / 2 * size.height)
                    drawCircle(
                        Color.White,
                        radius = RING.toPx() + 2.dp.toPx(),
                        center = at,
                        style = Stroke(STROKE.toPx()),
                    )
                    drawCircle(ring, radius = RING.toPx(), center = at, style = Stroke(STROKE.toPx()))
                }
            }
        }
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The card as it will be posted, drawn by the same code as the picture that is uploaded, and its six
 * backgrounds; the words themselves stay in the box above, so the picture says nothing new aloud.
 */
@Composable
internal fun CardPreview(card: CardUi, actions: ComposerActions) {
    Column(verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
        card.preview?.let { preview ->
            Image(
                preview,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().heightIn(max = PREVIEW).aspectRatio(1f, true)
                    .clip(MaterialTheme.shapes.medium),
            )
        }
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
            card.backgrounds.forEachIndexed { index, colour ->
                val selected = index == card.background
                val name = stringResource(R.string.composer_card_background, index + 1)
                Box(
                    Modifier
                        .size(SWATCH_TARGET)
                        .selectable(selected, role = Role.RadioButton) { actions.onCardBackground(index) }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(SWATCH)
                            .clip(CircleShape)
                            .background(Color(colour))
                            .then(
                                if (selected) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
        }
    }
}

/**
 * The part of a video to keep, and the size to make it, with how large the result comes to against
 * the server's ceiling; the size choices offered are only those smaller than the video already is.
 */
@Composable
private fun VideoTrim(attachment: Attachment, video: VideoInfo, edit: VideoEdit, onEdit: (VideoEdit) -> Unit) {
    val source = attachment.source?.length() ?: 0L
    val estimate = edit.estimate(source, video)
    val limit = attachment.oversizedLimit
    Column(verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
        Text(stringResource(R.string.composer_video_trim), style = MaterialTheme.typography.titleSmall)
        val kept = stringResource(R.string.composer_video_kept, seconds(edit.startMs), seconds(edit.endMs))
        val range = 0f..video.durationMs.toFloat()
        val trim = remember(range) { RangeSliderState(trackRange = range) }.apply {
            startValue = edit.startMs.toFloat()
            endValue = edit.endMs.toFloat()
        }
        RangeSlider(
            state = trim,
            modifier = Modifier.semantics { stateDescription = kept },
            onValueChange = { range ->
                onEdit(edit.copy(startMs = range.start.toLong(), endMs = range.endInclusive.toLong()))
            },
        )
        Text(kept, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.xs)) {
            val sizes = listOf<Int?>(null) + VideoEdit.SIZES.filter { it < video.shortSide }
            sizes.forEach { side ->
                FilterChip(
                    selected = edit.shortSide == side,
                    onClick = { onEdit(edit.copy(shortSide = side)) },
                    label = {
                        Text(
                            side?.let { stringResource(R.string.composer_video_size, it) }
                                ?: stringResource(R.string.composer_video_original),
                        )
                    },
                )
            }
        }
        val over = limit != null && estimate > limit
        // over the limit is said in words, not only in the error colour
        Text(
            stringResource(
                if (over) R.string.composer_video_estimate_over else R.string.composer_video_estimate,
                stringResource(R.string.composer_size_mb, Attachments.megabytes(estimate)),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** [ms] as a clock reads a length: "1:05". */
private fun seconds(ms: Long): String = DateUtils.formatElapsedTime(TimeUnit.MILLISECONDS.toSeconds(ms))

/** The eight filters over the picture as it was picked, each named, the chosen one marked. */
@Composable
private fun FilterRow(attachment: Attachment, chosen: PhotoFilter, onFilter: (PhotoFilter) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
        modifier = Modifier.selectableGroup(),
    ) {
        items(PhotoFilter.entries, key = { it.name }) { filter ->
            val selected = filter == chosen
            Column(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .selectable(selected, role = Role.RadioButton) { onFilter(filter) }
                    .padding(AlohaSpacing.xxs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AsyncImage(
                    attachment.source,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = filter.preview(),
                    modifier = Modifier
                        .size(FILTER_TILE)
                        .clip(MaterialTheme.shapes.small)
                        .then(
                            if (selected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                            } else {
                                Modifier
                            },
                        ),
                )
                Text(stringResource(filter.label), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

internal fun PhotoFilter.preview(): ColorFilter? =
    if (this == PhotoFilter.Original) null else ColorFilter.colorMatrix(ColorMatrix(androidMatrix))

private val PhotoFilter.label: Int
    get() = when (this) {
        PhotoFilter.Original -> R.string.composer_filter_original
        PhotoFilter.Mono -> R.string.composer_filter_mono
        PhotoFilter.Noir -> R.string.composer_filter_noir
        PhotoFilter.Warm -> R.string.composer_filter_warm
        PhotoFilter.Cool -> R.string.composer_filter_cool
        PhotoFilter.Vivid -> R.string.composer_filter_vivid
        PhotoFilter.Faded -> R.string.composer_filter_faded
        PhotoFilter.Sepia -> R.string.composer_filter_sepia
    }

private val FILTER_TILE = 64.dp
private val SWATCH = 32.dp
private val SWATCH_TARGET = 48.dp
private val PREVIEW = 320.dp
private val RING = 14.dp
private val STROKE = 3.dp

/** How far a focal point chosen by action sits from the middle. */
private const val EDGE = 0.8f
