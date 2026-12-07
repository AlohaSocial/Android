// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import javax.inject.Inject
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.model.Visibility
import social.aloha.core.navigation.AppIntents

/**
 * A poll that closes at [closesAt], opening post [statusId], which reads [question]; a [private] one, for
 * followers or the people mentioned, keeps its question off the lock screen.
 */
internal data class PollClosing(
    val statusId: String,
    val closesAt: Long,
    val question: String,
    val private: Boolean = false,
)

/**
 * The poll [post] opened with, sent at [now], under its content warning when it has one; null for none,
 * a scheduled one, or one not out yet.
 */
internal fun pollClosing(post: DraftPost, now: Long): PollClosing? {
    val poll = post.poll ?: return null
    if (post.scheduledAt != null) return null
    val id = post.postedIds.firstOrNull() ?: return null
    val segment = post.segments.first()
    val private = post.visibility == Visibility.Private || post.visibility == Visibility.Direct
    return PollClosing(id, now + poll.seconds * MILLIS, post.spoiler ?: segment.sent ?: segment.text, private)
}

/** The tag of the poll countdowns of [accountId], which signing it out cancels. */
internal fun pollCountdownTag(accountId: String) = "poll_countdown:$accountId"

/**
 * Counts down to the poll a post just opened with, as an Android 16 Live Update on the lock screen and in
 * the status bar, until it closes; a tap opens the post. Earlier versions show nothing.
 */
public class PollCountdown @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: Clock,
) {
    /** Counts down to the poll of [post], just sent whole by [accountId]; nothing for a post without one. */
    @SuppressLint("MissingPermission")
    public fun show(accountId: String, post: DraftPost) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || !notificationsAllowed(context)) return
        val now = clock.millis()
        val closing = pollClosing(post, now) ?: return
        ensureChannel(
            context,
            Channel(
                CHANNEL,
                R.string.poll_countdown_channel,
                R.string.poll_countdown_channel_description,
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            AppIntents.open(context, accountId, closing.statusId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = countdown(closing, now, open)
        if (closing.private) {
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(countdown(closing, now, open).build())
        }
        val notification = builder.setContentText(closing.question).build()
        NotificationManagerCompat.from(context)
            .notify(pollCountdownTag(accountId), closing.statusId.hashCode(), notification)
    }

    private fun countdown(closing: PollClosing, now: Long, open: PendingIntent) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_poll)
            .setContentTitle(context.getString(R.string.poll_countdown_title))
            .setWhen(closing.closesAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(closing.closesAt - now)
            .setOngoing(true)
            .setSilent(true)
            .setRequestPromotedOngoing(true)
            .setContentIntent(open)

    private companion object {
        const val CHANNEL = "poll_countdown"
    }
}

private const val MILLIS = 1000L
