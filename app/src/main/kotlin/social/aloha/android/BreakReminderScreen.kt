// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import social.aloha.core.designsystem.AlohaMotion
import social.aloha.core.designsystem.AlohaPreviews
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.navigation.ComposerKey
import social.aloha.core.navigation.EditProfileKey
import social.aloha.core.navigation.FilterEditKey
import social.aloha.core.navigation.NewMessageKey
import social.aloha.core.navigation.ReportKey
import social.aloha.core.ui.motion

/**
 * The limit in minutes while the break reminder is to show over this shell, else null. The shell counts
 * as in sight while its activity is resumed. While the reader is [editing] (a draft, a report, their
 * profile, or a picture open in the viewer) it waits until that closes, so nothing in progress is covered.
 */
@Composable
internal fun rememberBreakReminder(editing: Boolean, viewModel: BreakReminderViewModel): Int? {
    LifecycleResumeEffect(viewModel) {
        viewModel.inSight(true)
        onPauseOrDispose { viewModel.inSight(false) }
    }
    val due by viewModel.due.collectAsStateWithLifecycle()
    return due.takeUnless { editing }
}

/** Tells [onEditing] whether something in progress is open, a draft or a picture: the break reminder waits. */
@Composable
internal fun ReportEditing(backStack: List<NavKey>, viewing: Boolean, onEditing: (Boolean) -> Unit) {
    val editing by remember(backStack) { derivedStateOf { backStack.any(::holdsInput) } }
    val report by rememberUpdatedState(onEditing)
    val busy = editing || viewing
    LaunchedEffect(busy) { report(busy) }
}

/** Whether [key]'s screen holds what the reader is writing, which nothing may cover. */
private fun holdsInput(key: NavKey): Boolean =
    key is ComposerKey || key is ReportKey || key is EditProfileKey || key is NewMessageKey || key is FilterEditKey

/**
 * The break reminder over the whole shell while [minutes] is set: a calm screen with a heading, a line
 * and one button, which fades in and out (where motion is reduced it simply appears). The button and the
 * back gesture close it. [minutes] is the limit it names.
 */
@Composable
internal fun BreakReminderOverlay(minutes: Int?, onDismiss: () -> Unit) {
    // the last limit shown, so the words stay while the screen fades out
    var shown by remember { mutableStateOf(minutes ?: 0) }
    if (minutes != null) shown = minutes
    AnimatedVisibility(
        visible = minutes != null,
        enter = fadeIn(motion(tween(AlohaMotion.MEDIUM))),
        exit = fadeOut(motion(tween(AlohaMotion.SHORT))),
    ) {
        BreakReminderScreen(shown, onDismiss)
    }
}

/** Suggests a break after [minutes] of continuous use; "Keep scrolling" is the only action. */
@Composable
internal fun BreakReminderScreen(minutes: Int, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val title = stringResource(R.string.break_reminder_title)
    BackHandler(onBack = onDismiss)
    // a surface takes every touch, so nothing beneath can be scrolled or tapped while it shows
    Surface(modifier.fillMaxSize().semantics { paneTitle = title }) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(AlohaSpacing.l)
                    .widthIn(max = TEXT_WIDTH),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AlohaSpacing.l),
            ) {
                Icon(
                    painterResource(R.drawable.ic_launcher_monochrome),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ICON),
                )
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    pluralStringResource(R.plurals.break_reminder_body, minutes, minutes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onDismiss) { Text(stringResource(R.string.break_reminder_keep_scrolling)) }
            }
        }
    }
}

// the mark sits in the middle of its 108 dp canvas, as a launcher icon's does
private val ICON = 96.dp
private val TEXT_WIDTH = 480.dp

@AlohaPreviews
@Composable
private fun BreakReminderScreenPreview() {
    AlohaTheme { BreakReminderScreen(30, onDismiss = {}) }
}
