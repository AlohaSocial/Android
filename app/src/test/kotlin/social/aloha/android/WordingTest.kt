// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every module says the words the web and the Apple app say: Favorite, Unlisted and short. */
class WordingTest {
    private val texts = File("..").canonicalFile.walk()
        .onEnter { it.name != "build" && !it.name.startsWith(".") }
        .filter { it.path.endsWith("src/main/res/values/strings.xml") }
        .flatMap { file -> TEXT.findAll(COMMENT.replace(file.readText(), "")).map { it.groupValues[1] } }
        .toList()

    @Test
    fun `no text uses a word another client says differently`() {
        assertTrue("the strings of all modules are read", texts.size > 1000)
        assertEquals(emptyList<String>(), texts.filter { it == "Like" || OTHER_WORDS.containsMatchIn(it) })
    }

    private companion object {
        val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        val TEXT = Regex("<(?:string|item)\\b[^>]*>(.*?)</(?:string|item)>", RegexOption.DOT_MATCHES_ALL)
        val OTHER_WORDS =
            Regex("\\b(likes|liked|liking|unlike|favourit\\w*|quiet public|story|stories)\\b", RegexOption.IGNORE_CASE)
    }
}
