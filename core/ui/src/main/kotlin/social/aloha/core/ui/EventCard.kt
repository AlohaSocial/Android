// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.icu.text.DateFormat
import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.TimeZone
import android.icu.util.ULocale
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.StatusEvent

/**
 * An event post's event: its name, whether it is called off, tentative, going on or over, when and where,
 * and the ways on: into the reader's calendar and to the organiser's sign-up while it is still to come, and
 * to its own page.
 */
@Composable
internal fun EventCard(
    event: StatusEvent,
    url: String?,
    now: Instant,
    actions: StatusActions,
    onNextcloud: (() -> Unit)? = null,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outline),
        color = Color.Transparent,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(AlohaSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AlohaSpacing.xs),
        ) {
            if (event.name.isNotEmpty()) Text(event.name, style = MaterialTheme.typography.titleSmall)
            eventState(event, now)?.let { EventState(it, cancelled = event.status == StatusEvent.Status.Cancelled) }
            event.startsAt?.let { start ->
                // a new time zone does not recreate the activity
                val zone = ZoneId.systemDefault()
                val time = remember(start, event.endsAt, zone) { eventTime(start, event.endsAt, zone) }
                EventLine(AlohaIcons.Event, time)
            }
            if (event.location.isNotEmpty()) EventLine(AlohaIcons.Place, event.location)
            EventButtons(event, url, offersCalendar(event, now), actions, onNextcloud)
        }
    }
}

/** Where the event stands, in the error colour once it is called off. */
@Composable
private fun EventState(text: String, cancelled: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (cancelled) colors.error else colors.onSurfaceVariant,
    )
}

/**
 * Into the calendar and to the organiser's sign-up where [calendar] says it is worth it, and to the event's own
 * page where it has a web one.
 */
@Composable
private fun EventButtons(
    event: StatusEvent,
    url: String?,
    calendar: Boolean,
    actions: StatusActions,
    onNextcloud: (() -> Unit)?,
) {
    val page = url?.takeIf { isEventPage(it) }
    val takePart = signUpPage(event).takeIf { calendar }
    if (!calendar && page == null) return
    val context = LocalContext.current
    FlowRow {
        takePart?.let {
            TextButton(onClick = { actions.onLink(RichLinkTarget.Web(it)) }) {
                Text(stringResource(R.string.status_event_take_part))
            }
        }
        if (calendar) {
            TextButton(onClick = { addToCalendar(context, event, url) }) {
                Text(stringResource(R.string.status_event_add_to_calendar))
            }
            onNextcloud?.let {
                TextButton(onClick = it) { Text(stringResource(R.string.status_event_add_to_nextcloud)) }
            }
        }
        page?.let {
            TextButton(onClick = { actions.onLink(RichLinkTarget.Web(it)) }) {
                Text(stringResource(R.string.status_event_page))
            }
        }
    }
}

/** Puts [row]'s event into Nextcloud Calendar, where the reader's server offers it; null elsewhere. */
internal fun nextcloudImport(row: StatusRowUi, actions: StatusActions): (() -> Unit)? =
    { actions.onMenu(row, StatusMenuItem.ImportEvent) }.takeIf { StatusMenuItem.ImportEvent in actions.menu }

/** Where an event stands at [now]: still to come, going on, begun with no end given, or over. */
internal enum class EventPhase { Upcoming, Ongoing, Started, Ended }

internal fun eventPhase(event: StatusEvent, now: Instant): EventPhase? {
    val start = event.startsAt ?: return null
    val end = event.endsAt
    return when {
        now < start -> EventPhase.Upcoming
        end == null -> EventPhase.Started
        now < end -> EventPhase.Ongoing
        else -> EventPhase.Ended
    }
}

/** A calendar entry is worth making for an event that still happens and is not over. */
internal fun offersCalendar(event: StatusEvent, now: Instant): Boolean =
    event.status != StatusEvent.Status.Cancelled && eventPhase(event, now).let { it != null && it != EventPhase.Ended }

/** Only a web page is opened as the event's own; anything else in the post's address is left alone. */
internal fun isEventPage(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

/** The organiser's sign-up page, where it is a web page. */
internal fun signUpPage(event: StatusEvent): String? = event.participationUrl?.takeIf { isEventPage(it) }

/** "Canceled", or "Tentative" and where it stands once it has begun: what the card says above the time. */
@Composable
internal fun eventState(event: StatusEvent, now: Instant): String? {
    if (event.status == StatusEvent.Status.Cancelled) return stringResource(R.string.status_event_cancelled)
    val tentative = stringResource(R.string.status_event_tentative)
        .takeIf { event.status == StatusEvent.Status.Tentative }
    val phase = when (eventPhase(event, now)) {
        EventPhase.Ongoing -> stringResource(R.string.status_event_ongoing)
        EventPhase.Started -> stringResource(R.string.status_event_started)
        EventPhase.Ended -> stringResource(R.string.status_event_ended)
        EventPhase.Upcoming, null -> null
    }
    return listOfNotNull(tentative, phase).joinToString(" · ").ifEmpty { null }
}

@Composable
private fun EventLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(EVENT_ICON))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The event as a screen reader says it, the row being one stop: its name, where it stands, when and where. */
internal fun spokenEvent(event: StatusEvent, state: String?): String = listOfNotNull(
    event.name.ifEmpty { null },
    state,
    event.startsAt?.let { eventTime(it, event.endsAt) },
    event.location.ifEmpty { null },
).joinToString(", ")

/**
 * When an event runs, with its weekday and in the reader's zone: "Mon, Nov 2, 2026, 6:00 – 9:00 PM", the
 * day said once where it ends on the day it starts.
 */
internal fun eventTime(
    start: Instant,
    end: Instant?,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: ULocale = ULocale.getDefault(),
): String {
    val timeZone = TimeZone.getTimeZone(zone.id)
    if (end == null) {
        return DateFormat.getInstanceForSkeleton(SKELETON, locale)
            .apply { this.timeZone = timeZone }
            .format(Date.from(start))
    }
    return DateIntervalFormat.getInstance(SKELETON, locale)
        .apply { this.timeZone = timeZone }
        .format(DateInterval(start.toEpochMilli(), end.toEpochMilli()))
}

/** The device's calendar, with the event filled in for the reader to save; nothing is written without them. */
internal fun addToCalendar(context: Context, event: StatusEvent, url: String?) {
    val start = event.startsAt ?: return
    val insert = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toEpochMilli())
        .putExtra(CalendarContract.Events.TITLE, event.name)
    event.endsAt?.let { insert.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it.toEpochMilli()) }
    if (event.location.isNotEmpty()) insert.putExtra(CalendarContract.Events.EVENT_LOCATION, event.location)
    url?.let { insert.putExtra(CalendarContract.Events.DESCRIPTION, it) }
    try {
        context.startActivity(insert)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.status_event_no_calendar, Toast.LENGTH_SHORT).show()
    }
}

private const val SKELETON = "yMMMEdjm"
private val EVENT_ICON = 18.dp
