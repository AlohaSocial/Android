// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.ImportJob
import social.aloha.core.model.ImportKind
import social.aloha.core.model.ImportStatus
import social.aloha.core.model.MigrationListKind
import social.aloha.core.navigation.AccountImportKey
import social.aloha.core.ui.readingColumn

private val IMPORTABLE = MigrationListKind.entries.filter { it.importable }
private val CSV_TYPES = arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")

/** Lists from another server's export, brought into the account, and the imports under way. */
@Composable
public fun AccountImportRoute(
    key: AccountImportKey,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<AccountImportViewModel, AccountImportViewModel.Factory>(key = key.toString()) {
        it.create(key.readerId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val kind = IMPORTABLE.firstOrNull { it.wire == picking }
        picking = null
        if (uri != null && kind != null) viewModel.onImport(kind, uri.toString())
    }
    AccountImportScreen(
        state,
        viewModel,
        onChoose = { kind ->
            picking = kind.wire
            open.launch(CSV_TYPES)
        },
        onConnect,
        onBack,
        modifier,
    )
}

@Composable
internal fun AccountImportScreen(
    state: AccountImportUiState,
    actions: AccountImportActions,
    onChoose: (MigrationListKind) -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbars = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        try {
            snackbars.showSnackbar(resources.getString(notice.text()))
        } finally {
            actions.onNoticeShown()
        }
    }
    NextcloudPage(
        stringResource(R.string.import_title),
        state.status,
        onBack,
        onConnect,
        actions::onRetry,
        modifier,
        snackbars,
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().readingColumn()) {
            item(key = "about") {
                Text(
                    stringResource(R.string.import_about),
                    Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.l),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(IMPORTABLE, key = { it.wire }) { kind ->
                ImportRow(kind, state.uploading == kind, enabled = state.uploading == null) { onChoose(kind) }
            }
            if (state.jobs.isNotEmpty()) {
                item(key = "queue") {
                    Text(
                        stringResource(R.string.import_queue),
                        Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.m)
                            .semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(state.jobs, key = { "job-${it.id}" }) { job -> JobRow(job) { actions.onDismiss(job.id) } }
            }
        }
    }
}

@Composable
private fun ImportRow(kind: MigrationListKind, uploading: Boolean, enabled: Boolean, onChoose: () -> Unit) {
    val title = stringResource(kind.title())
    ListItem(
        trailingContent = {
            if (uploading) {
                val label = stringResource(R.string.import_sending_for, title)
                CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = label })
            } else {
                val label = stringResource(R.string.import_choose_for, title)
                TextButton(
                    onClick = onChoose,
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = label },
                ) {
                    Text(stringResource(R.string.import_choose))
                }
            }
        },
    ) { Text(title) }
}

@Composable
private fun JobRow(job: ImportJob, onDismiss: () -> Unit) {
    val title = stringResource(job.kind.title())
    ListItem(
        supportingContent = { Text(job.progress()) },
        trailingContent = {
            if (!job.status.active) {
                IconButton(onClick = onDismiss) {
                    Icon(AlohaIcons.Close, stringResource(R.string.import_dismiss_for, title))
                }
            }
        },
    ) { Text(title) }
}

@Composable
private fun ImportJob.progress(): String = when (status) {
    ImportStatus.Queued -> stringResource(R.string.import_status_queued)
    ImportStatus.Running -> stringResource(R.string.import_status_running, done, total)
    ImportStatus.Done -> stringResource(R.string.import_status_done, done, skipped, failed)
    ImportStatus.Failed -> stringResource(R.string.import_status_failed)
    ImportStatus.Unknown -> stringResource(R.string.import_status_unknown)
}

private fun ImportKind.title(): Int = when (this) {
    ImportKind.Follows -> R.string.export_following
    ImportKind.Blocks -> R.string.export_blocks
    ImportKind.Mutes -> R.string.export_mutes
    ImportKind.Lists -> R.string.export_lists
    ImportKind.Bookmarks -> R.string.export_bookmarks
    ImportKind.DomainBlocks -> R.string.export_domain_blocks
    ImportKind.Posts -> R.string.import_kind_posts
    ImportKind.MoveIn -> R.string.import_kind_move_in
    ImportKind.BlueskyFollows -> R.string.import_kind_bluesky
    ImportKind.Unknown -> R.string.import_kind_other
}

private fun ImportNotice.text(): Int = when (this) {
    ImportNotice.Queued -> R.string.import_queued
    ImportNotice.AlreadyRunning -> R.string.import_already_running
    ImportNotice.TooLarge -> R.string.import_too_large
    ImportNotice.Unreadable -> R.string.import_unreadable
    ImportNotice.Failed -> R.string.import_failed
    ImportNotice.DismissFailed -> R.string.import_dismiss_failed
}
