// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.graphics.BitmapFactory
import android.view.View
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.core.content.FileProvider
import coil3.imageLoader
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lets the picture at [url] be long-pressed and dragged into another app, as a file it can read; nothing
 * starts while the picture has not been loaded yet.
 */
public fun Modifier.pictureDragSource(context: Context, url: String?): Modifier =
    if (url == null) this else dragAndDropSource(transferData = { pictureDrag(context, url) })

/**
 * Offers the picture at [url] to the apps that take one, the file a drag would hand over, for whoever
 * cannot drag; its link where the picture has not been loaded yet.
 */
public suspend fun sendPicture(context: Context, url: String) {
    val copy = withContext(Dispatchers.IO) { cachedCopy(context, url) }
    if (copy == null) shareLink(context, url) else offerFile(context, copy.first, copy.second)
}

/** The picture at [url] as a drag to other apps, copied from the image cache; none where it is not cached. */
internal fun pictureDrag(context: Context, url: String): DragAndDropTransferData? {
    val (file, type) = cachedCopy(context, url) ?: return null
    val uri = FileProvider.getUriForFile(context, context.packageName + PostImageProvider.AUTHORITY, file)
    val clip = ClipData(ClipDescription(null, arrayOf(type)), ClipData.Item(uri))
    return DragAndDropTransferData(clip, flags = View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ)
}

/** The cached picture at [url], copied where other apps may read it, with its type; none for anything else. */
internal fun cachedCopy(context: Context, url: String): Pair<File, String>? {
    val snapshot = context.imageLoader.diskCache?.openSnapshot(url) ?: return null
    return snapshot.use { copyOf(context, it.data.toFile()) }
}

/** [cached] copied where other apps may read it, with its type; none where it is no picture or cannot be copied. */
private fun copyOf(context: Context, cached: File): Pair<File, String>? {
    val type = imageType(cached) ?: return null
    // ponytail: copies on the main thread as the drag starts; a few megabytes at most, from the device's own cache
    return try {
        cached.copyTo(sharedFile(context, "picture", type.substringAfter('/'))) to type
    } catch (_: IOException) {
        null
    }
}

/** The picture type of [file], read from its first bytes; none where it is not a picture. */
private fun imageType(file: File): String? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    return bounds.outMimeType?.takeIf { it.startsWith("image/") }
}
