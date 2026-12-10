// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import org.junit.Assert.fail

/**
 * Runs the Accessibility Test Framework's checks on this node, then fails on every action below it that a screen
 * reader would announce without a name: a node that takes a click while its merged semantics carry no text, no
 * content description and no field text. A link inside a text is read with its text and is left out. On
 * Robolectric the framework sees none of Compose's nodes, so the second check is the one that holds there.
 */
public fun SemanticsNodeInteraction.checkAccessibility() {
    tryPerformAccessibilityChecks()
    val unnamed = mutableListOf<SemanticsNode>()
    fun visit(node: SemanticsNode) {
        if (SemanticsActions.OnClick in node.config && !node.link() && !node.named()) unnamed += node
        node.children.forEach(::visit)
    }
    visit(fetchSemanticsNode())
    if (unnamed.isNotEmpty()) {
        fail(
            unnamed.joinToString("\n", "Actions without a name:\n") { node ->
                val role = node.config.getOrNull(SemanticsProperties.Role)
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                "  #${node.id} ${role ?: "clickable"} at ${node.boundsInRoot}" + (tag?.let { " tag $it" } ?: "")
            },
        )
    }
}

private fun SemanticsNode.link(): Boolean = config.any { it.key.name == "LinkTestMarker" }

private fun SemanticsNode.named(): Boolean {
    val said = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text)
    return said.any { it.isNotBlank() }
}
