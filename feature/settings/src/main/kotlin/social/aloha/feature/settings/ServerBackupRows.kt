// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import java.time.Instant
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.SocialBackup
import social.aloha.core.ui.ChoiceRows
import social.aloha.core.ui.SwitchRow

/**
 * The backup the server writes into the reader's Files: its switch, how often while it is on, when the
 * last one was written and the next is due, why the last one failed, and a button for one now.
 */
@Composable
internal fun ServerBackupRows(
    backup: SocialBackup,
    onEnabled: (Boolean) -> Unit,
    onDaily: (Boolean) -> Unit,
    onRun: () -> Unit,
) {
    val padding = Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs)
    Column {
        SwitchRow(
            stringResource(R.string.on_server_backup),
            backup.enabled,
            onEnabled,
            summary = pluralStringResource(R.plurals.on_server_backup_summary, backup.keep, backup.folder, backup.keep),
        )
        if (backup.enabled) {
            ChoiceRows(
                stringResource(R.string.on_server_backup_often),
                listOf(
                    true to stringResource(R.string.on_server_backup_daily),
                    false to stringResource(R.string.on_server_backup_weekly),
                ),
                backup.daily,
                onDaily,
            )
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(
                backup.lastBackupAt?.let { stringResource(R.string.on_server_backup_last, at(it)) }
                    ?: stringResource(R.string.on_server_backup_never),
                padding,
            )
            backup.nextBackupAt?.takeIf { backup.enabled }?.let {
                Text(stringResource(R.string.on_server_backup_next, at(it)), padding)
            }
            backup.lastError?.let {
                Text(
                    stringResource(R.string.on_server_backup_failed, it),
                    padding,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        OutlinedButton(onClick = onRun, enabled = !backup.running, modifier = padding) {
            Text(
                stringResource(
                    if (backup.running) R.string.on_server_backup_running else R.string.on_server_backup_run,
                ),
            )
        }
    }
}

@Composable
private fun at(instant: Instant): String = DateUtils.formatDateTime(
    LocalContext.current,
    instant.toEpochMilli(),
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)
