// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.TileService
import social.aloha.core.navigation.AppIntents

/**
 * A Quick Settings tile that opens the composer as the account in use, for what [action] names; on a
 * locked phone it asks for the unlock first, since a draft is the account's own.
 */
abstract class ComposeTileService(private val action: String) : TileService() {
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = AppIntents.asActiveAccount(this, action).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        unlockAndRun {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }
}

/** A new post. */
class NewPostTileService : ComposeTileService(AppIntents.ACTION_COMPOSE)

/** A new short: the composer with the camera recording at once. */
class NewShortTileService : ComposeTileService(AppIntents.ACTION_SHORT)

/** A new story: the story composer with the camera taking a picture at once. */
class StoryCameraTileService : ComposeTileService(AppIntents.ACTION_STORY_CAMERA)
