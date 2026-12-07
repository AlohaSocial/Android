// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import social.aloha.core.datastore.WatchPreferences
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.ui.SettingsSection

/** Hands the watch its ready answers; bound only in a build that reaches a watch. */
public fun interface WatchReplySync {
    /** Sends [replies] to every watch, now or once in reach; null takes back the phone's and leaves the watch's own. */
    public suspend fun send(replies: List<String>?)
}

@HiltViewModel
internal class WatchViewModel @Inject constructor(
    private val preferences: WatchPreferences,
    private val sync: Optional<WatchReplySync>,
) : ViewModel() {
    val replies: StateFlow<List<String>?> =
        preferences.replies.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MILLIS), null)

    /** Changes the answers by [change], from [defaults] while none are set, and hands the watch the result. */
    fun change(defaults: List<String>, change: (List<String>) -> List<String>) {
        viewModelScope.launch {
            val replies = preferences.changeReplies(defaults, change)
            sync.ifPresent { viewModelScope.launch { it.send(replies) } }
        }
    }

    /** Goes back to the watch's own answers. */
    fun reset() {
        viewModelScope.launch {
            preferences.setReplies(null)
            sync.ifPresent { viewModelScope.launch { it.send(null) } }
        }
    }
}

/** The watch's ready answers, set here and handed to it; until changed, the watch's own. */
internal object WatchSection : SettingsSection {
    override val key: String = "watch"
    override val order: Int = 75
    override val title: Int = R.string.settings_watch_title
    override val icon: ImageVector = AlohaIcons.Watch
    override val searchTerms: List<Int> = listOf(
        R.string.watch_replies,
        R.string.watch_replies_summary,
        R.string.watch_reply_new,
        R.string.watch_replies_reset,
    )

    @Composable
    override fun Content() {
        val viewModel: WatchViewModel = hiltViewModel()
        val own by viewModel.replies.collectAsStateWithLifecycle()
        val defaults = stringArrayResource(R.array.watch_default_replies).toList()
        WatchReplies(own, defaults, { change -> viewModel.change(defaults, change) }, viewModel::reset)
    }
}

/**
 * [own] answers, or [defaults] while there are none, each removable, and a field to add one; [onChange] is
 * given each change to make to what is stored, [onReset] goes back to the watch's own.
 */
@Composable
internal fun WatchReplies(
    own: List<String>?,
    defaults: List<String>,
    onChange: ((List<String>) -> List<String>) -> Unit,
    onReset: () -> Unit,
) {
    val replies = own ?: defaults
    var adding by rememberSaveable { mutableStateOf("") }
    Column {
        Text(
            stringResource(R.string.watch_replies),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics {
                heading()
            }.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs),
        )
        Text(
            stringResource(R.string.watch_replies_summary),
            modifier = Modifier.padding(horizontal = AlohaSpacing.m),
        )
        replies.forEach { reply ->
            ListItem(
                trailingContent = {
                    IconButton(onClick = { onChange { it - reply } }) {
                        Icon(AlohaIcons.Close, stringResource(R.string.watch_reply_remove, reply))
                    }
                },
            ) { Text(reply) }
        }
        Row(
            modifier = Modifier.padding(horizontal = AlohaSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = adding,
                onValueChange = { adding = it.replace('\n', ' ') },
                label = { Text(stringResource(R.string.watch_reply_new)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val added = adding.trim()
                    onChange { if (it.size < MAX_REPLIES) it + added else it }
                    adding = ""
                },
                enabled = adding.isNotBlank() && replies.size < MAX_REPLIES,
            ) { Text(stringResource(R.string.watch_reply_add)) }
        }
        if (own != null) {
            TextButton(onClick = onReset, modifier = Modifier.padding(horizontal = AlohaSpacing.s)) {
                Text(stringResource(R.string.watch_replies_reset))
            }
        }
    }
}

private const val MAX_REPLIES = 10
private const val STOP_MILLIS = 5_000L
