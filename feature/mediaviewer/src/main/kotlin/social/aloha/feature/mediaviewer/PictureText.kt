// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.mediaviewer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.content.getSystemService
import social.aloha.core.designsystem.AlohaSpacing

/** Where reading the text in a picture got to. */
internal sealed interface PictureText {
    data object Reading : PictureText

    /** What the picture says; blank when it holds no text. */
    data class Read(val text: String) : PictureText

    data object Failed : PictureText
}

/** The text read from a picture in a sheet, to select, copy or hand to a translating app; never kept. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PictureTextSheet(text: PictureText, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        PictureTextContent(text, onDismiss)
    }
}

@Composable
internal fun PictureTextContent(text: PictureText, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var untranslated by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(AlohaSpacing.m),
        verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
    ) {
        Text(
            stringResource(R.string.viewer_text_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        val said = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        when {
            text == PictureText.Reading -> {
                Text(stringResource(R.string.viewer_text_reading), modifier = said)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            text is PictureText.Read && text.text.isNotBlank() -> {
                SelectionContainer {
                    Text(text.text, style = MaterialTheme.typography.bodyLarge)
                }
                if (untranslated) {
                    Text(stringResource(R.string.viewer_text_no_translator), modifier = said)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.s)) {
                    TextButton(onClick = { copy(context, text.text) }) {
                        Text(stringResource(R.string.viewer_text_copy))
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        TextButton(onClick = { untranslated = !translate(context, text.text) }) {
                            Text(stringResource(R.string.viewer_text_translate))
                        }
                    }
                }
            }

            text is PictureText.Read -> Text(stringResource(R.string.viewer_text_none), modifier = said)

            else -> Text(stringResource(R.string.viewer_text_failed), modifier = said)
        }
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.viewer_text_close)) }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(null, text))
}

/** Hands [text] to the app the system translates with; false where there is none. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun translate(context: Context, text: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_TRANSLATE).putExtra(Intent.EXTRA_TEXT, text))
    true
} catch (_: ActivityNotFoundException) {
    false
}
