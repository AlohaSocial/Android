// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.server.ServerSwitches
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.SocialBackup
import social.aloha.core.ui.ChoiceRows
import social.aloha.core.ui.SettingsSection
import social.aloha.core.ui.SwitchRow

/**
 * What the active account's server keeps for it: whether that server is Aloha Social, which keeps
 * these settings, null while that is read; who may send direct messages, null until read; whether it
 * hides posts made with AI; and whether replies to posts made from Files become comments on those files,
 * null where the server has no such switch; when it raises Nextcloud notifications, null until read;
 * and the backup it writes into the reader's Files, null where the server has none.
 */
@Immutable
internal data class OnServerState(
    val social: Boolean? = null,
    val directMessages: DirectMessagesFrom? = null,
    val aiHidden: Boolean = false,
    val filesComments: Boolean? = null,
    val delivery: NotificationDelivery? = null,
    val backup: SocialBackup? = null,
    val failed: Boolean = false,
)

/** What the rows of the "On your server" section change. */
internal interface OnServerActions {
    fun onDirectMessages(from: DirectMessagesFrom)

    fun onHideAi(hide: Boolean)

    fun onFilesComments(enabled: Boolean)

    fun onDelivery(delivery: NotificationDelivery)

    fun onBackup(enabled: Boolean)

    fun onBackupDaily(daily: Boolean)

    fun onRunBackup()
}

@HiltViewModel
internal class OnServerViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val switches: ServerSwitches,
) : ViewModel(),
    OnServerActions {
    private val loaded = MutableStateFlow(OnServerState())
    val state: StateFlow<OnServerState> = loaded.asStateFlow()

    init {
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            val social = reader.capabilities.isNextcloudSocial
            loaded.value = OnServerState(social)
            if (social) {
                (switches.directMessages(reader) as? Answer.Got)?.let { got ->
                    loaded.update { it.copy(directMessages = got.value) }
                }
                (switches.aiHidden(reader) as? Answer.Got)?.let { got ->
                    loaded.update { it.copy(aiHidden = got.value) }
                }
                (switches.filesComments(reader) as? Answer.Got)?.let { got ->
                    loaded.update { it.copy(filesComments = got.value) }
                }
                (switches.delivery(reader) as? Answer.Got)?.let { got ->
                    loaded.update { it.copy(delivery = got.value) }
                }
                loadBackup(reader)
            }
        }
    }

    override fun onBackup(enabled: Boolean) = changeBackup { switches.setBackup(it, enabled = enabled) }

    override fun onBackupDaily(daily: Boolean) = changeBackup { switches.setBackup(it, daily = daily) }

    override fun onRunBackup() = changeBackup { switches.runBackup(it) }

    /** Sends [change]; only the answer to the latest change is shown, so a slower earlier one cannot undo it. */
    private fun changeBackup(change: suspend (SignedInAccount) -> Answer<SocialBackup>) {
        val asked = ++backupChanges
        loaded.update { it.copy(failed = false) }
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            val answer = change(reader)
            if (asked != backupChanges) return@launch
            when (answer) {
                is Answer.Got -> showBackup(answer.value)
                is Answer.Missed -> loaded.update { it.copy(failed = true) }
            }
        }
    }

    /**
     * Asks for the backup state until it arrives: after a failure that may pass, again, waiting twice as long
     * each time, up to [BACKUP_POLL_MOST_MILLIS]. Any other failure, such as a server without the backup routes,
     * shows no backup rows.
     */
    private suspend fun loadBackup(reader: SignedInAccount) {
        var wait = backupPollMillis
        var answer = switches.backup(reader)
        while (answer is Answer.Missed && answer.error.isTransient) {
            delay(wait)
            wait = minOf(wait * 2, BACKUP_POLL_MOST_MILLIS)
            answer = switches.backup(reader)
        }
        if (answer is Answer.Got) showBackup(answer.value)
    }

    /**
     * Shows [backup], and while one is being written asks again until it is done: every [backupPollMillis],
     * and after an ask that failed twice as long each time, up to [BACKUP_POLL_MOST_MILLIS].
     */
    private fun showBackup(backup: SocialBackup) {
        loaded.update { it.copy(backup = backup) }
        if (!backup.running || following?.isActive == true) return
        following = viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            var wait = backupPollMillis
            do {
                delay(wait)
                val now = (switches.backup(reader) as? Answer.Got)?.value
                if (now != null) loaded.update { it.copy(backup = now) }
                wait = if (now == null) minOf(wait * 2, BACKUP_POLL_MOST_MILLIS) else backupPollMillis
            } while (now?.running != false)
        }
    }

    private var following: Job? = null

    private var backupChanges = 0

    /** How long the section waits between asks while a backup is being written. */
    internal var backupPollMillis: Long = 5_000L

    private companion object {
        const val BACKUP_POLL_MOST_MILLIS = 60_000L
    }

    override fun onHideAi(hide: Boolean) {
        loaded.update { it.copy(aiHidden = hide, failed = false) }
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            when (val answer = switches.hideAi(reader, hide)) {
                is Answer.Got -> loaded.update { it.copy(aiHidden = answer.value) }
                is Answer.Missed -> loaded.update { it.copy(aiHidden = !hide, failed = true) }
            }
        }
    }

    override fun onFilesComments(enabled: Boolean) {
        loaded.update { it.copy(filesComments = enabled, failed = false) }
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            when (val answer = switches.setFilesComments(reader, enabled)) {
                is Answer.Got -> loaded.update { it.copy(filesComments = answer.value) }
                is Answer.Missed -> loaded.update { it.copy(filesComments = !enabled, failed = true) }
            }
        }
    }

    override fun onDelivery(delivery: NotificationDelivery) {
        val before = loaded.value.delivery
        loaded.update { it.copy(delivery = delivery, failed = false) }
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            when (val answer = switches.setDelivery(reader, delivery)) {
                is Answer.Got -> loaded.update { it.copy(delivery = answer.value) }
                is Answer.Missed -> loaded.update { it.copy(delivery = before, failed = true) }
            }
        }
    }

    override fun onDirectMessages(from: DirectMessagesFrom) {
        val before = loaded.value.directMessages
        loaded.update { it.copy(directMessages = from, failed = false) }
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            when (val answer = switches.allowDirectMessages(reader, from)) {
                is Answer.Got -> loaded.update { it.copy(directMessages = answer.value ?: from) }
                is Answer.Missed -> loaded.update { it.copy(directMessages = before, failed = true) }
            }
        }
    }
}

internal object OnServerSection : SettingsSection {
    override val key: String = "on-server"
    override val order: Int = 380
    override val title: Int = R.string.on_server_title
    override val icon: ImageVector = AlohaIcons.Settings
    override val searchTerms: List<Int> = listOf(
        R.string.on_server_not_available,
        R.string.on_server_hide_ai,
        R.string.on_server_hide_ai_summary,
        R.string.on_server_files_comments,
        R.string.on_server_files_comments_summary,
        R.string.on_server_failed,
        R.string.on_server_direct_messages,
        R.string.on_server_direct_messages_anyone,
        R.string.on_server_direct_messages_following,
        R.string.on_server_direct_messages_no_one,
        R.string.on_server_delivery,
        R.string.on_server_delivery_now,
        R.string.on_server_delivery_digest,
        R.string.on_server_delivery_direct,
        R.string.on_server_delivery_mentions,
        R.string.on_server_delivery_remove,
        R.string.on_server_delivery_add,
        R.string.on_server_quiet,
        R.string.on_server_pick_time,
        R.string.on_server_backup,
        R.string.on_server_backup_often,
        R.string.on_server_backup_run,
    )

    @Composable
    override fun Content() {
        val viewModel: OnServerViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        OnServerRows(state, viewModel)
    }
}

@Composable
internal fun OnServerRows(state: OnServerState, actions: OnServerActions) {
    val padding = Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s)
    when (state.social) {
        null -> Unit

        false -> Text(stringResource(R.string.on_server_not_available), padding)

        true -> Column {
            state.directMessages?.let { DirectMessageRows(it, actions::onDirectMessages) }
            SwitchRow(
                stringResource(R.string.on_server_hide_ai),
                state.aiHidden,
                actions::onHideAi,
                summary = stringResource(R.string.on_server_hide_ai_summary),
            )
            state.filesComments?.let {
                SwitchRow(
                    stringResource(R.string.on_server_files_comments),
                    it,
                    actions::onFilesComments,
                    summary = stringResource(R.string.on_server_files_comments_summary),
                )
            }
            state.delivery?.let { ServerDeliveryRows(it, actions::onDelivery) }
            state.backup?.let {
                ServerBackupRows(it, actions::onBackup, actions::onBackupDaily, actions::onRunBackup)
            }
            if (state.failed) {
                Text(
                    stringResource(R.string.on_server_failed),
                    padding.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DirectMessageRows(selected: DirectMessagesFrom, onSelect: (DirectMessagesFrom) -> Unit) {
    ChoiceRows(
        stringResource(R.string.on_server_direct_messages),
        DirectMessagesFrom.entries.map { from ->
            from to stringResource(
                when (from) {
                    DirectMessagesFrom.Anyone -> R.string.on_server_direct_messages_anyone
                    DirectMessagesFrom.Following -> R.string.on_server_direct_messages_following
                    DirectMessagesFrom.NoOne -> R.string.on_server_direct_messages_no_one
                },
            )
        },
        selected,
        onSelect,
    )
}
