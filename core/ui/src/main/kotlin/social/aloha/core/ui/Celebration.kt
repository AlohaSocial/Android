// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.sin
import social.aloha.core.designsystem.AlohaMotion

/** How an action button greets being turned on. */
public enum class Celebration { Burst, Spin }

/** An action button's [celebration], and whether it is [on]. */
@Immutable
public data class Celebrated(val on: Boolean, val celebration: Celebration)

/**
 * The [celebrated] celebration once each time it turns on after the button was first drawn: a burst that
 * swells and settles, or a full turn. A post drawn already on, and any where motion is reduced, stays still;
 * turned off midway, it is back at rest at once.
 */
@Composable
public fun Modifier.celebrate(celebrated: Celebrated?): Modifier {
    if (celebrated == null) return this
    val (on, celebration) = celebrated
    val reduced = rememberReducedMotion()
    val progress = remember { Animatable(1f) }
    var before by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (!on) {
            progress.snapTo(1f)
        } else if (!before && !reduced) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(AlohaMotion.MEDIUM, easing = AlohaMotion.Emphasized))
        }
        before = on
    }
    return graphicsLayer {
        val done = progress.value
        when (celebration) {
            Celebration.Spin -> rotationZ = FULL_TURN * done

            Celebration.Burst -> {
                val swell = 1f + SWELL * sin(PI * done).toFloat()
                scaleX = swell
                scaleY = swell
            }
        }
    }
}

private const val FULL_TURN = 360f
private const val SWELL = 0.35f
