// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.ui.ChoiceRows
import social.aloha.core.ui.SwitchRow

/** Which time a dialog changes: one of the digest times, a new one, or an end of the quiet hours. */
private sealed interface Picking {
    data class Time(val time: LocalTime?) : Picking

    data class Quiet(val start: Boolean) : Picking
}

/**
 * When the server raises Nextcloud's own notifications: at once or as a digest at up to four times, what
 * still rings at once, and quiet hours; with a note that the app's own digest works beside it.
 */
@Composable
internal fun ServerDeliveryRows(delivery: NotificationDelivery, onDelivery: (NotificationDelivery) -> Unit) {
    var picking by remember { mutableStateOf<Picking?>(null) }
    ChoiceRows(
        stringResource(R.string.on_server_delivery),
        listOf(
            false to stringResource(R.string.on_server_delivery_now),
            true to stringResource(R.string.on_server_delivery_digest),
        ),
        delivery.digest,
        { onDelivery(delivery.copy(digest = it)) },
    )
    if (delivery.digest) DigestTimes(delivery, onDelivery) { picking = Picking.Time(it) }
    SwitchRow(
        stringResource(R.string.on_server_delivery_direct),
        delivery.directNow,
        { onDelivery(delivery.copy(directNow = it)) },
    )
    SwitchRow(
        stringResource(R.string.on_server_delivery_mentions),
        delivery.mentionsNow,
        { onDelivery(delivery.copy(mentionsNow = it)) },
    )
    ServerQuietRows(delivery, onDelivery) { picking = Picking.Quiet(it) }
    Text(
        stringResource(R.string.on_server_delivery_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s),
    )
    picking?.let { what -> PickedTime(what, delivery, onDelivery) { picking = null } }
}

@Composable
private fun DigestTimes(
    delivery: NotificationDelivery,
    onDelivery: (NotificationDelivery) -> Unit,
    onPick: (LocalTime?) -> Unit,
) {
    val context = LocalContext.current
    delivery.times.forEach { time ->
        ListItem(
            modifier = Modifier.clickable(role = Role.Button) { onPick(time) },
            trailingContent = {
                if (delivery.times.size > 1) {
                    IconButton(onClick = { onDelivery(delivery.copy(times = delivery.times - time)) }) {
                        Icon(AlohaIcons.Remove, stringResource(R.string.on_server_delivery_remove))
                    }
                }
            },
        ) { Text(stringResource(R.string.on_server_delivery_at, timeText(context, time))) }
    }
    if (delivery.times.size < NotificationDelivery.MOST_TIMES) {
        ListItem(
            modifier = Modifier.clickable(role = Role.Button) { onPick(null) },
            leadingContent = { Icon(AlohaIcons.Add, contentDescription = null) },
        ) { Text(stringResource(R.string.on_server_delivery_add)) }
    }
}

@Composable
private fun ServerQuietRows(
    delivery: NotificationDelivery,
    onDelivery: (NotificationDelivery) -> Unit,
    onPick: (start: Boolean) -> Unit,
) {
    val quiet = delivery.quiet
    val context = LocalContext.current
    SwitchRow(
        stringResource(R.string.on_server_quiet),
        quiet != null,
        { onDelivery(delivery.copy(quiet = NotificationDelivery.QUIET.takeIf { _ -> it })) },
    )
    if (quiet == null) return
    ListItem(
        modifier = Modifier.clickable(role = Role.Button) { onPick(true) },
    ) { Text(stringResource(R.string.on_server_quiet_from, timeText(context, quiet.first))) }
    ListItem(
        modifier = Modifier.clickable(role = Role.Button) { onPick(false) },
    ) { Text(stringResource(R.string.on_server_quiet_until, timeText(context, quiet.second))) }
}

@Composable
private fun PickedTime(
    what: Picking,
    delivery: NotificationDelivery,
    onDelivery: (NotificationDelivery) -> Unit,
    onDone: () -> Unit,
) {
    val quiet = delivery.quiet
    val start = when (what) {
        is Picking.Time -> what.time ?: NOON
        is Picking.Quiet -> (if (what.start) quiet?.first else quiet?.second) ?: NOON
    }
    TimeDialog(start, onDismiss = onDone) { picked ->
        onDelivery(
            when (what) {
                is Picking.Time -> delivery.copy(
                    times = (delivery.times - what.time + picked).filterNotNull().distinct().sorted(),
                )

                is Picking.Quiet -> delivery.copy(
                    quiet = quiet?.let { if (what.start) picked to it.second else it.first to picked },
                )
            },
        )
        onDone()
    }
}

private val NOON: LocalTime = LocalTime.NOON

/** A time of day as the device writes times, "22:00" or "10:00 PM". */
private fun timeText(context: Context, time: LocalTime): String = DateFormat.getTimeFormat(context)
    .format(Date.from(time.atDate(LocalDate.now()).atZone(ZoneId.systemDefault()).toInstant()))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(time: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.on_server_pick_time)) },
        text = { TimeInput(state) },
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) {
                Text(stringResource(R.string.on_server_pick_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.on_server_pick_cancel)) } },
    )
}
