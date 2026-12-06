// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.nextcloud.AccountImports
import social.aloha.core.model.ImportJob
import social.aloha.core.model.MigrationListKind
import social.aloha.core.ui.copyTo

/** What came of the reader's last request on the import page. */
internal enum class ImportNotice { Queued, AlreadyRunning, TooLarge, Unreadable, Failed, DismissFailed }

@Immutable
internal data class AccountImportUiState(
    val status: PageStatus = PageStatus.Loading,
    val jobs: List<ImportJob> = emptyList(),
    val uploading: MigrationListKind? = null,
    val notice: ImportNotice? = null,
)

/** What the import page asks for. */
internal interface AccountImportActions {
    /** Queues the [kind] list in the file at [uri], which the reader chose. */
    fun onImport(kind: MigrationListKind, uri: String)

    fun onDismiss(id: String)

    fun onRetry()

    fun onNoticeShown()
}

/** Lists from another server brought into [readerId]'s account, and how far each got. */
@HiltViewModel(assistedFactory = AccountImportViewModel.Factory::class)
internal class AccountImportViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val imports: AccountImports,
    @ApplicationContext private val context: Context,
) : ViewModel(),
    AccountImportActions {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): AccountImportViewModel
    }

    private val state = MutableStateFlow(AccountImportUiState())
    val uiState: StateFlow<AccountImportUiState> = state.asStateFlow()
    private var polling: Job? = null

    init {
        load()
    }

    override fun onRetry() = load()

    override fun onNoticeShown() = state.update { it.copy(notice = null) }

    override fun onImport(kind: MigrationListKind, uri: String) {
        if (state.value.uploading != null) return
        state.update { it.copy(uploading = kind) }
        viewModelScope.launch {
            val notice = upload(kind, uri)
            state.update { it.copy(uploading = null, notice = notice) }
            if (notice == ImportNotice.Queued) refresh()
        }
    }

    override fun onDismiss(id: String) {
        viewModelScope.launch {
            val account = accounts.byId(readerId) ?: return@launch
            when (val answer = imports.dismiss(account, id)) {
                is Answer.Got -> state.update { it.copy(jobs = answer.value) }
                is Answer.Missed -> state.update { it.copy(notice = ImportNotice.DismissFailed) }
            }
        }
    }

    private suspend fun upload(kind: MigrationListKind, uri: String): ImportNotice {
        val account = accounts.byId(readerId) ?: return ImportNotice.Failed
        val file = File(context.cacheDir, "imports/${kind.wire}.csv")
        try {
            val copied = withContext(Dispatchers.IO) { context.contentResolver.copyTo(uri.toUri(), file) }
            if (!copied) return ImportNotice.Unreadable
            return imports.queue(account, kind, file).notice()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    private fun load() {
        state.update { it.copy(status = PageStatus.Loading) }
        viewModelScope.launch {
            val account = accounts.nextcloudReader(readerId) { blocked ->
                state.update { it.copy(status = blocked) }
            } ?: return@launch
            when (val answer = imports.all(account)) {
                is Answer.Got -> {
                    state.update { it.copy(status = PageStatus.Ready, jobs = answer.value) }
                    if (answer.value.any { it.status.active }) refresh()
                }

                is Answer.Missed -> state.update { it.copy(status = PageStatus.Failed) }
            }
        }
    }

    /** Asks again while an import runs and the page is on screen, until none runs. */
    private fun refresh() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            var running = true
            while (running) {
                delay(POLL_MILLIS)
                state.subscriptionCount.first { it > 0 }
                val account = accounts.byId(readerId) ?: return@launch
                val answer = imports.all(account)
                if (answer is Answer.Got) {
                    state.update { it.copy(jobs = answer.value) }
                    running = answer.value.any { it.status.active }
                }
            }
        }
    }
}

private fun Answer<ImportJob>.notice(): ImportNotice = when (this) {
    is Answer.Got -> ImportNotice.Queued

    is Answer.Missed -> when (error.refusal?.code) {
        IMPORT_RUNNING -> ImportNotice.AlreadyRunning
        FILE_TOO_LARGE -> ImportNotice.TooLarge
        else -> ImportNotice.Failed
    }
}

private const val IMPORT_RUNNING = "import-running"
private const val FILE_TOO_LARGE = "file-too-large"
private const val POLL_MILLIS = 5_000L
