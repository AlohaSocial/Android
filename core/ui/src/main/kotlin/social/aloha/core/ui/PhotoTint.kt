// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import social.aloha.core.designsystem.ContrastLevel
import social.aloha.core.designsystem.seedOf
import social.aloha.core.designsystem.seededColorScheme
import social.aloha.core.model.AttachmentKind

/** The picture [row] tints a screen with: its first, unless the post is sensitive or has none. */
public fun tintPicture(row: StatusRowUi?): String? = row?.takeUnless { it.sensitive }
    ?.media?.firstOrNull { it.type == AttachmentKind.Image }?.let { it.previewUrl ?: it.url }

/**
 * [content] on surfaces tinted from the colour [picture] is strongest in, the text and controls keeping
 * the colours they had, so their contrast stays as it was; untinted until the picture is read, without
 * one, and on the black theme.
 */
@Composable
public fun PhotoTinted(picture: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val seed by produceState<Int?>(null, picture) {
        val request = ImageRequest.Builder(context).data(picture ?: return@produceState)
            .size(SAMPLE).allowHardware(false).build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap() ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            seedOf(pixels)
        }
    }
    val base = MaterialTheme.colorScheme
    val scheme = remember(base, seed) { seed?.let { base.tintedBy(it) } ?: base }
    MaterialTheme(scheme, MaterialTheme.shapes, MaterialTheme.typography, content)
}

private fun ColorScheme.tintedBy(seed: Int): ColorScheme {
    if (surface == Color.Black) return this
    val tint = seededColorScheme(seed, dark = surface.luminance() < HALF, contrast = ContrastLevel.Standard)
    return copy(
        background = tint.background,
        surface = tint.surface,
        surfaceContainerLowest = tint.surfaceContainerLowest,
        surfaceContainerLow = tint.surfaceContainerLow,
        surfaceContainer = tint.surfaceContainer,
        surfaceContainerHigh = tint.surfaceContainerHigh,
        surfaceContainerHighest = tint.surfaceContainerHighest,
    )
}

private const val SAMPLE = 64
private const val HALF = 0.5f
