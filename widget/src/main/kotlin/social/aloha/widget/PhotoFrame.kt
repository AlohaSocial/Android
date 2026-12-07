// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import social.aloha.core.data.timeline.TimelineRow
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.Status
import social.aloha.core.model.TimelineKey
import social.aloha.core.navigation.AppIntents

/** The picture a photo frame shows: its post, the picture, and what it is said to show, where it is. */
internal class FramedPicture(val statusId: String, val picture: Bitmap, val description: String?)

/**
 * The newest picture among [posts] that may show on a home screen: none behind a content warning or
 * marked sensitive, as the timeline would cover them.
 */
internal fun framedPicture(posts: List<Status>): Pair<Status, MediaAttachment>? = posts.asSequence()
    .map { it.displayed }
    .filter { !it.hasContentWarning && !it.sensitive }
    .firstNotNullOfOrNull { post ->
        post.mediaAttachments.firstOrNull { it.type == AttachmentKind.Image }?.let { post to it }
    }

/** The newest picture of one of an account's timelines, as the app last cached it, filling the widget. */
internal class PhotoFrameWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (account, settings) = context.widgetAccount(id)
        val locked = context.widgetEntryPoint().lock().enabled
        val framed = account?.let {
            context.widgetEntryPoint().timelines()
                .observe(it, TimelineKey.home(sourceOf(settings[WidgetKeys.SOURCE])), limit = ROWS)
                .map { rows -> framedPicture(rows.filterIsInstance<TimelineRow.Post>().map { row -> row.status }) }
                .combine(locked) { found, behindLock -> found.takeUnless { behindLock } }
                .distinctUntilChangedBy { found -> found?.second?.id }
                .map { found -> found?.let { (post, picture) -> load(context, post, picture) } }
        } ?: flowOf(null)
        provideContent {
            val shown by framed.collectAsState(null)
            val behindLock by locked.collectAsState(true)
            GlanceTheme { FrameContent(account, shown.takeUnless { behindLock }, behindLock) }
        }
    }

    private suspend fun load(context: Context, post: Status, picture: MediaAttachment): FramedPicture? {
        val url = picture.previewUrl ?: picture.url ?: return null
        val request = ImageRequest.Builder(context).data(url).size(EDGE).allowHardware(false).build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
        return FramedPicture(post.id, bitmap, picture.description?.takeIf { it.isNotBlank() })
    }

    private companion object {
        const val ROWS = 40
        const val EDGE = 800
    }
}

@Composable
private fun FrameContent(account: SignedInAccount?, framed: FramedPicture?, behindLock: Boolean) {
    val context = LocalContext.current
    val opens = account?.let { actionStartActivity(AppIntents.open(context, it.id, framed?.statusId)) }
    Box(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(CORNER)
            .let { if (opens != null) it.clickable(opens) else it },
        contentAlignment = Alignment.Center,
    ) {
        if (framed != null) {
            Image(
                ImageProvider(framed.picture),
                contentDescription = framed.description ?: context.getString(R.string.widget_photo_undescribed),
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxSize().cornerRadius(CORNER),
            )
        } else {
            val text = when {
                account == null -> R.string.widget_no_account
                behindLock -> R.string.widget_locked
                else -> R.string.widget_photo_empty
            }
            Text(
                context.getString(text),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.padding(PAD),
            )
        }
    }
}

internal class PhotoFrameWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PhotoFrameWidget()
}

private val CORNER = 16.dp
private val PAD = 12.dp
