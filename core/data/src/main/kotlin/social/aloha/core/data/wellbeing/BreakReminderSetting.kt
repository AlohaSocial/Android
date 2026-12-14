// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.wellbeing

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.endpoints.InstanceEndpoints
import social.aloha.core.network.endpoints.ServerSwitchEndpoints

/**
 * Each account's break reminder: after how many minutes of continuous use a break is suggested, 0 for
 * never, 30 until the reader chooses. Aloha Social keeps it for the person on the server
 * (`wellbeing:break_reminder_minutes` in `/api/v1/preferences`, changed with
 * `PATCH /api/v1/social/break_reminder`), so it is the same on every device; on any other server, where
 * the key is absent and the route answers 404, this device keeps it. Either way the value shown and
 * counted is the one in [AccountSettingsStore], which the server's answers keep current.
 */
@Singleton
public class BreakReminderSetting @Inject constructor(
    private val clients: ClientFactory,
    private val settings: AccountSettingsStore,
) {
    // whether each account's server keeps the setting; absent until known
    private val onServer = MutableStateFlow(emptyMap<String, Boolean>())

    /** [accountId]'s limit in minutes as last known. */
    public fun minutes(accountId: String): Flow<Int> =
        settings.settings(accountId).map { it.breakReminderMinutes }.distinctUntilChanged()

    /**
     * Reads [account]'s value from its server where the server keeps it. A server that says it keeps none
     * leaves the device's value; one that could not be asked leaves what was known.
     */
    public suspend fun refresh(account: SignedInAccount) {
        val preferences = clients.answer(account, InstanceEndpoints.preferences()) as? Answer.Got ?: return
        val minutes = preferences.value.breakReminderMinutes
        when {
            minutes != null -> kept(account.id, minutes)

            // a server that leaves the key out of the preferences may still serve the route
            account.capabilities.isNextcloudSocial -> askRoute(account)

            else -> onDevice(account.id)
        }
    }

    /**
     * Makes [minutes] [account]'s limit: on its server where the server keeps it, else on this device. False
     * when the server refused, and nothing changed.
     */
    public suspend fun choose(account: SignedInAccount, minutes: Int): Boolean {
        val server = onServer.value[account.id] ?: account.capabilities.isNextcloudSocial
        if (!server) {
            settings.update(account.id) { it.copy(breakReminderMinutes = minutes) }
            return true
        }
        return when (val answer = clients.answer(account, ServerSwitchEndpoints.setBreakReminder(minutes))) {
            is Answer.Got -> {
                kept(account.id, answer.value ?: minutes)
                true
            }

            // an older Aloha Social, or another server: this device keeps it
            is Answer.Missed -> (answer.error == ApiError.NotFound).also { notFound ->
                if (notFound) {
                    onDevice(account.id)
                    settings.update(account.id) { it.copy(breakReminderMinutes = minutes) }
                }
            }
        }
    }

    private suspend fun askRoute(account: SignedInAccount) {
        when (val asked = clients.answer(account, ServerSwitchEndpoints.breakReminder())) {
            is Answer.Got -> asked.value?.let { kept(account.id, it) }
            is Answer.Missed -> if (asked.error == ApiError.NotFound) onDevice(account.id)
        }
    }

    private suspend fun kept(accountId: String, minutes: Int) {
        onServer.update { it + (accountId to true) }
        settings.update(accountId) { it.copy(breakReminderMinutes = minutes) }
    }

    private fun onDevice(accountId: String) {
        onServer.update { it + (accountId to false) }
    }
}
