// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import androidx.compose.ui.text.input.TextFieldValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AiMarkTest {
    @Test
    fun `the mark goes at the end once, and alone in an empty post`() {
        assertEquals("Sunset\n\n#AIgenerated", withAiMark(TextFieldValue("Sunset  ")).text)
        assertEquals("#AIgenerated", withAiMark(TextFieldValue("")).text)
        assertEquals("made it #aigenerated", withAiMark(TextFieldValue("made it #aigenerated")).text)
    }

    @Test
    fun `a longer tag that starts the same is no mark`() {
        assertEquals("#AIgeneratedArt\n\n#AIgenerated", withAiMark(TextFieldValue("#AIgeneratedArt")).text)
    }
}
