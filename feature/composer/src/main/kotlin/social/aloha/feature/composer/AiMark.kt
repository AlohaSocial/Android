// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

private const val AI_TAG = "#AIgenerated"
private val AI_TAG_WRITTEN = Regex("(?i)(^|\\s)#aigenerated\\b")

/** [value] with the hashtag that says a post was made with AI at its end, once; the cursor follows it. */
internal fun withAiMark(value: TextFieldValue): TextFieldValue {
    if (AI_TAG_WRITTEN.containsMatchIn(value.text)) return value
    val kept = value.text.trimEnd()
    val text = if (kept.isEmpty()) AI_TAG else "$kept\n\n$AI_TAG"
    return TextFieldValue(text, TextRange(text.length))
}
