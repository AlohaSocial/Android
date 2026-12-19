// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Dark status-bar icons over a light theme, light ones over a dark theme, whatever the system's own mode. */
@Composable
internal fun ThemedSystemBars(dark: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, dark) {
        view.systemBars()?.isAppearanceLightStatusBars = !dark
        onDispose {}
    }
}

/**
 * Light status-bar icons while this is shown, for a screen that is dark whatever the theme, such as a full
 * screen photo or video; the icons it found come back when it leaves.
 */
@Composable
public fun DarkScreenSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val bars = view.systemBars()
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose {
            if (bars != null && before != null) bars.isAppearanceLightStatusBars = before
        }
    }
}

private fun View.systemBars(): WindowInsetsControllerCompat? =
    if (isInEditMode) null else context.window()?.let { WindowCompat.getInsetsController(it, this) }

private tailrec fun Context.window(): Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.window()
    else -> null
}
