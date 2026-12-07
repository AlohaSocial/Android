// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * The web address of the post or profile on screen, which the activity hands the assistant as what the
 * reader is looking at; null where the screen shows neither.
 */
public object ShownLink {
    @Volatile
    public var current: String? = null
        private set

    /** Names [url] as what the screen shows while it is in composition; a newer screen's takes over. */
    @Composable
    public fun Shows(url: String?) {
        DisposableEffect(url) {
            current = url
            onDispose { if (current == url) current = null }
        }
    }
}
