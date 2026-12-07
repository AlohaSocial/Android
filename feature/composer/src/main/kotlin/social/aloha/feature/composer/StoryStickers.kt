// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.feature.composer.StickerRenderer.EMOJI_SIZE
import social.aloha.feature.composer.StickerRenderer.TEXT_SIZE

/**
 * An emoji or a few words laid over a story's picture, its centre at [x] and [y] as fractions of the
 * picture, so it lands in the same place in the preview and in the picture that is uploaded.
 */
@Immutable
internal data class StorySticker(val id: String, val text: String, val emoji: Boolean, val x: Float, val y: Float) {
    /** The sticker moved by [dx] and [dy], fractions of the picture, kept inside it. */
    fun moved(dx: Float, dy: Float) = copy(x = (x + dx).coerceIn(EDGE, 1 - EDGE), y = (y + dy).coerceIn(EDGE, 1 - EDGE))

    companion object {
        /** The most a text sticker holds. */
        const val TEXT_LIMIT = 60

        /** The emoji to pick from. */
        val EMOJI = listOf("😂", "😍", "🔥", "🎉", "👍", "❤️", "😮", "✨")

        private const val EDGE = 0.05f
        private const val MIDDLE = 0.5f

        /** A new sticker of [text] in the middle of the picture, cut to its limit; none for blank text. */
        fun of(text: String, emoji: Boolean): StorySticker? = limited(text.trim()).takeIf { it.isNotEmpty() }
            ?.let { StorySticker(UUID.randomUUID().toString(), it, emoji, MIDDLE, MIDDLE) }

        /** [text] cut to [TEXT_LIMIT] characters, never through the middle of an emoji's surrogate pair. */
        fun limited(text: String): String = text.take(TEXT_LIMIT).let { cut ->
            if (cut.length < text.length && cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
        }
    }
}

/** What the story's stickers do. */
internal interface StickerActions {
    /** Lays [text], an emoji or a few words, over the story's picture. */
    fun onSticker(text: String, emoji: Boolean)

    /** Moves sticker [id] by [dx] and [dy], fractions of the picture. */
    fun onMoveSticker(id: String, dx: Float, dy: Float)

    fun onRemoveSticker(id: String)
}

/** How long a story's picture or card shows for, in seconds, and what is laid over the picture. */
internal data class StoryLook(val seconds: Int, val stickers: List<StorySticker>)

/**
 * Draws stickers over a picture. Every size is measured from the picture's shorter side, by the same
 * numbers the preview uses, so the two look alike at any size.
 */
internal object StickerRenderer {
    fun draw(canvas: Canvas, stickers: List<StorySticker>, width: Int, height: Int) {
        val side = min(width, height).toFloat()
        val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PILL }
        stickers.forEach { sticker ->
            val paint = paintFor(sticker, side)
            val x = sticker.x * width
            val y = sticker.y * height
            val metrics = paint.fontMetrics
            if (!sticker.emoji) {
                val half = paint.measureText(sticker.text) / 2 + side * PAD_X
                val tall = (metrics.descent - metrics.ascent) / 2 + side * PAD_Y
                canvas.drawRoundRect(RectF(x - half, y - tall, x + half, y + tall), tall, tall, pill)
            }
            canvas.drawText(sticker.text, x, y - (metrics.ascent + metrics.descent) / 2, paint)
        }
    }

    private fun paintFor(sticker: StorySticker, side: Float) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = side * if (sticker.emoji) EMOJI_SIZE else TEXT_SIZE
        if (!sticker.emoji) {
            color = android.graphics.Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    const val EMOJI_SIZE = 0.15f
    const val TEXT_SIZE = 0.06f
    const val PAD_X = 0.026f
    const val PAD_Y = 0.013f
    const val PILL = 0x8C000000.toInt()
}

/**
 * The story's picture with its stickers, which drag into place, and the emoji and words to add as
 * stickers; they are drawn into the picture when it is shared.
 */
@Composable
internal fun StoryStickers(
    picture: Attachment,
    stickers: List<StorySticker>,
    actions: StickerActions,
    enabled: Boolean = true,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    var ratio by remember(picture.id) { mutableFloatStateOf(1f) }
    var words by rememberSaveable { mutableStateOf("") }
    val addWords = {
        actions.onSticker(words, emoji = false)
        words = ""
    }
    Column(Modifier.padding(top = AlohaSpacing.s), verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
        Text(
            stringResource(R.string.composer_stickers),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { heading() },
        )
        BoxWithConstraints(
            Modifier.fillMaxWidth().heightIn(max = PREVIEW).aspectRatio(ratio, matchHeightConstraintsFirst = true)
                .clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            AsyncImage(
                picture.source,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = picture.filter.preview(),
                onSuccess = { loaded ->
                    val size = loaded.painter.intrinsicSize
                    if (size.width > 0 && size.height > 0) ratio = size.width / size.height
                },
                modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { selected = null } },
            )
            stickers.forEach { sticker ->
                Sticker(sticker, width, height, sticker.id == selected, enabled, actions) { selected = sticker.id }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            StorySticker.EMOJI.forEach { emoji ->
                val label = stringResource(R.string.composer_sticker_add_emoji, emoji)
                TextButton(
                    onClick = { actions.onSticker(emoji, emoji = true) },
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = label },
                ) {
                    Text(emoji, style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = words,
                onValueChange = { words = StorySticker.limited(it) },
                enabled = enabled,
                label = { Text(stringResource(R.string.composer_sticker_text)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { addWords() }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = addWords, enabled = enabled && words.isNotBlank()) {
                Icon(AlohaIcons.Add, stringResource(R.string.composer_sticker_add_text))
            }
        }
        if (stickers.any { it.id == selected }) {
            TextButton(onClick = { selected?.let(actions::onRemoveSticker) }, enabled = enabled) {
                Text(stringResource(R.string.composer_sticker_remove_selected))
            }
        }
        Text(
            stringResource(R.string.composer_sticker_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One sticker over a picture [width] by [height] pixels: where [enabled], dragged to move, tapped to select. */
@Composable
private fun Sticker(
    sticker: StorySticker,
    width: Int,
    height: Int,
    selected: Boolean,
    enabled: Boolean,
    actions: StickerActions,
    onSelect: () -> Unit,
) {
    val density = LocalDensity.current
    val side = min(width, height).toFloat()
    val label = stringResource(R.string.composer_sticker, sticker.text)
    val moves = listOf(
        R.string.composer_sticker_left to (-STEP to 0f),
        R.string.composer_sticker_right to (STEP to 0f),
        R.string.composer_sticker_up to (0f to -STEP),
        R.string.composer_sticker_down to (0f to STEP),
    ).map { (name, by) -> stringResource(name) to by }
    val remove = stringResource(R.string.composer_sticker_remove)
    Text(
        sticker.text,
        style = TextStyle(),
        color = Color.White,
        fontWeight = if (sticker.emoji) null else FontWeight.Bold,
        fontSize = with(density) { (side * if (sticker.emoji) EMOJI_SIZE else TEXT_SIZE).toSp() },
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints())
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (sticker.x * width - placeable.width / 2f).roundToInt(),
                        (sticker.y * height - placeable.height / 2f).roundToInt(),
                    )
                }
            }
            .minimumInteractiveComponentSize()
            .clickable(enabled = enabled, onClick = onSelect)
            .pointerInput(sticker.id, width, height, enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(onDragStart = { onSelect() }) { change, drag ->
                    change.consume()
                    actions.onMoveSticker(sticker.id, drag.x / width, drag.y / height)
                }
            }
            .semantics {
                contentDescription = label
                if (enabled) {
                    customActions = moves.map { (name, by) ->
                        CustomAccessibilityAction(name) {
                            actions.onMoveSticker(sticker.id, by.first, by.second)
                            true
                        }
                    } + CustomAccessibilityAction(remove) {
                        actions.onRemoveSticker(sticker.id)
                        true
                    }
                }
            }
            .stickerLook(sticker.emoji, selected, side, density),
    )
}

/** A sticker's ring while [selected], and a text sticker's pill, padded by the renderer's numbers of [side]. */
private fun Modifier.stickerLook(emoji: Boolean, selected: Boolean, side: Float, density: Density): Modifier {
    val ringed = if (selected) border(BorderStroke(2.dp, Color.White), CircleShape) else this
    return if (emoji) {
        ringed
    } else {
        with(density) {
            ringed.background(Color(StickerRenderer.PILL), CircleShape).padding(
                horizontal = (side * StickerRenderer.PAD_X).toDp(),
                vertical = (side * StickerRenderer.PAD_Y).toDp(),
            )
        }
    }
}

private const val STEP = 0.1f
private val PREVIEW = 320.dp
