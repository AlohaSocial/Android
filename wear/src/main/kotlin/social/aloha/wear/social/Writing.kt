// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.wear.social

import android.app.Activity
import android.app.RemoteInput
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.input.RemoteInputIntentHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.wear.R

private const val INPUT_KEY = "text"

/**
 * Opens the system's own input screen, with [choices] as ready answers beside the voice and the keyboard,
 * labelled [label]; [onText] hears what was written, never a blank.
 */
@Composable
internal fun rememberWatchInput(label: String, choices: List<String>, onText: (String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        result.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(INPUT_KEY)
            ?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(onText)
    }
    return {
        val input = RemoteInput.Builder(INPUT_KEY).setLabel(label).setChoices(choices.toTypedArray()).build()
        launcher.launch(
            RemoteInputIntentHelper.createActionRemoteInputIntent().also {
                RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(input))
            },
        )
    }
}

/**
 * [text] read back before it goes, under [title]: [confirm] sends it, Cancel drops it; nothing shows while
 * [text] is null.
 */
@Composable
internal fun ReviewDialog(
    text: String?,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    title: Int = R.string.wear_review,
    confirm: Int = R.string.wear_send,
) {
    AlertDialog(
        visible = text != null,
        onDismissRequest = onCancel,
        title = { Text(stringResource(title)) },
        text = { Text(text.orEmpty()) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onSend) { Text(stringResource(confirm)) }
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onCancel) { Text(stringResource(R.string.wear_cancel)) }
        },
    )
}

/** Something written on the watch: read back as [review] until sent, then [sent], or [failed]. */
@Immutable
data class WritingUiState(val review: String? = null, val sent: Boolean = false, val failed: Boolean = false)

/** Writes a new post: the text is read back, and goes only once Send is tapped. */
@HiltViewModel
class NewPostViewModel @Inject constructor(private val social: WatchSocial) : ViewModel() {
    private val state = MutableStateFlow(WritingUiState())
    val uiState: StateFlow<WritingUiState> = state.asStateFlow()

    fun onWritten(text: String) = state.update { WritingUiState(review = text) }

    fun onCancel() = state.update { it.copy(review = null) }

    fun onSend() {
        val text = state.value.review ?: return
        state.update { it.copy(review = null) }
        viewModelScope.launch {
            val sent = social.publish(text)
            state.update { it.copy(sent = sent, failed = !sent) }
        }
    }
}
