// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing

/** The launcher icons to pick from, each the activity alias in the app's manifest that carries it. */
internal enum class AppIcon(val alias: String, val label: Int) {
    Aloha("Launcher", R.string.app_icon_aloha),
    Ocean("LauncherOcean", R.string.app_icon_ocean),
    Forest("LauncherForest", R.string.app_icon_forest),
    Grape("LauncherGrape", R.string.app_icon_grape),
    Rose("LauncherRose", R.string.app_icon_rose),
    Slate("LauncherSlate", R.string.app_icon_slate),
    ;

    fun component(context: Context) = ComponentName(context.packageName, "social.aloha.android.$alias")
}

/**
 * The icon the launcher shows, from each alias's [state] as the package manager has it; the manifest
 * enables only [AppIcon.Aloha].
 */
internal fun currentIcon(state: (AppIcon) -> Int): AppIcon = AppIcon.entries.firstOrNull { icon ->
    when (state(icon)) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.Aloha
        else -> false
    }
} ?: AppIcon.Aloha

private fun currentIcon(context: Context) =
    currentIcon { context.packageManager.getComponentEnabledSetting(it.component(context)) }

/** Shows [icon] in the launcher in place of the one before; the app stays open. */
private fun choose(context: Context, icon: AppIcon) {
    val manager = context.packageManager
    manager.setComponentEnabledSetting(
        icon.component(context),
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
    )
    AppIcon.entries.filter { it != icon }.forEach {
        manager.setComponentEnabledSetting(
            it.component(context),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}

/** The launcher icons as they look on the home screen, each one tap to switch to and named for a screen reader. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIconChoices() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(currentIcon(context)) }
    val pixels = with(LocalDensity.current) { ICON.roundToPx() }
    val looks = remember(pixels) {
        AppIcon.entries.associateWith { icon ->
            context.packageManager
                .getActivityInfo(icon.component(context), PackageManager.MATCH_DISABLED_COMPONENTS)
                .loadIcon(context.packageManager)
                .toBitmap(pixels, pixels)
                .asImageBitmap()
        }
    }
    Column {
        Text(
            stringResource(R.string.app_icon_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics {
                heading()
            }.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs),
        )
        FlowRow(
            modifier = Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.s).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AlohaSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AlohaSpacing.s),
        ) {
            AppIcon.entries.forEach { icon ->
                val label = stringResource(icon.label)
                val chosen = icon == current
                Box(
                    modifier = Modifier
                        .size(ICON)
                        .clip(CircleShape)
                        .border(if (chosen) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .selectable(selected = chosen, role = Role.RadioButton) {
                            choose(context, icon)
                            current = icon
                        }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(looks.getValue(icon), contentDescription = null)
                    if (chosen) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface) {
                            Icon(AlohaIcons.Check, contentDescription = null, modifier = Modifier.padding(2.dp))
                        }
                    }
                }
            }
        }
    }
}

private val ICON = 56.dp
