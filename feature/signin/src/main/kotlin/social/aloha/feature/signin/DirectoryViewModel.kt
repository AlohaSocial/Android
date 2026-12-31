// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import social.aloha.core.data.DiscoveredServer
import social.aloha.core.data.ServerFinder
import social.aloha.core.data.ServerLookup
import social.aloha.core.data.directory.DirectoryAnswer
import social.aloha.core.data.directory.ServerDirectory
import social.aloha.core.data.directory.ranked

/** The list of the Aloha Directory: asked for once the screen shows, filtered and ordered on the device. */
@HiltViewModel
internal class DirectoryViewModel @Inject constructor(
    private val directory: ServerDirectory,
    private val finder: ServerFinder,
) : ViewModel(),
    DirectoryActions {
    private val state = MutableStateFlow(DirectoryUiState())
    val uiState: StateFlow<DirectoryUiState> = state.asStateFlow()

    /** The open server as it answered, for the sign-up to go on with; null until it was found to take accounts. */
    var chosen: DiscoveredServer? = null
        private set

    private var loading: Job? = null
    private var checking: Job? = null

    /** The screen shows: asks for the list, unless it is there or on its way. */
    fun onShown() {
        if (loading?.isActive != true && state.value.content !is DirectoryContent.Listed) onTryAgain()
    }

    override fun onTryAgain() {
        loading?.cancel()
        state.update { it.copy(content = DirectoryContent.Loading) }
        loading = viewModelScope.launch {
            val content = when (val answer = directory.load()) {
                is DirectoryAnswer.Listed ->
                    DirectoryContent.Listed(answer.servers.ranked(Locale.getDefault().toLanguageTag()), answer.asOf)

                DirectoryAnswer.Unreachable -> DirectoryContent.Failed(offline = true)

                DirectoryAnswer.Refused -> DirectoryContent.Failed(offline = false)
            }
            state.update { it.copy(content = content) }
        }
    }

    override fun onBlueskyOnly(only: Boolean) {
        state.update { it.copy(blueskyOnly = only) }
    }

    override fun onToggle(domain: String) {
        forget()
        state.update { it.copy(open = domain.takeIf { opened -> opened != it.open }, check = null) }
    }

    override fun onChoose(domain: String) {
        forget()
        state.update { it.copy(open = domain, check = ServerCheck.Checking) }
        checking = viewModelScope.launch {
            val found = (finder.find(domain) as? ServerLookup.Found)?.server
            val check = when {
                found == null -> ServerCheck.NoAnswer
                !found.registrationsEnabled -> ServerCheck.Closed
                else -> ServerCheck.Open(found.toCard().signUp?.takeIf { it.isAt(domain) })
            }
            chosen = found.takeIf { check is ServerCheck.Open }
            state.update { it.copy(check = check) }
        }
    }

    private fun forget() {
        checking?.cancel()
        chosen = null
    }
}

/** Whether this sign-up page is the https page of the server at [domain] itself. */
internal fun SignUp.isAt(domain: String): Boolean =
    page.toHttpUrlOrNull()?.let { it.isHttps && it.host == domain } == true
