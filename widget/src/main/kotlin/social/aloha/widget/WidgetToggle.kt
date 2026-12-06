// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import social.aloha.core.data.timeline.Toggle

/** Favourites or bookmarks a post from a widget's row, or takes it back, as the app's own button does. */
internal class WidgetToggle : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val accountId = parameters[ACCOUNT] ?: return
        val statusId = parameters[STATUS] ?: return
        val toggle = parameters[TOGGLE]?.let { name -> Toggle.entries.firstOrNull { it.name == name } } ?: return
        val entry = context.widgetEntryPoint()
        val account = entry.accounts().byId(accountId) ?: return
        val status = entry.statuses().get(accountId, statusId) ?: return
        entry.interactions().toggle(account, status.displayed, toggle)
    }

    companion object {
        private val ACCOUNT = ActionParameters.Key<String>("account")
        private val STATUS = ActionParameters.Key<String>("status")
        private val TOGGLE = ActionParameters.Key<String>("toggle")

        fun action(accountId: String, statusId: String, toggle: Toggle) = actionRunCallback<WidgetToggle>(
            actionParametersOf(ACCOUNT to accountId, STATUS to statusId, TOGGLE to toggle.name),
        )
    }
}
