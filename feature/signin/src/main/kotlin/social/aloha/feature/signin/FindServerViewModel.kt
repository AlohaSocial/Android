// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.compose.runtime.Immutable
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
import social.aloha.core.data.ServerFinder
import social.aloha.core.data.ServerLookup
import social.aloha.core.model.DirectoryServer
import social.aloha.core.network.directory.ServerDirectory

/** The servers with free accounts and, once one is opened, that server. */
@Immutable
internal data class FindServerUiState(val list: ServerList = ServerList.Loading, val opened: OpenedServer? = null)

@Immutable
internal sealed interface ServerList {
    data object Loading : ServerList

    /** The directory did not answer, and no list it sent before is recent enough. */
    data object Failed : ServerList

    data class Loaded(val servers: List<DirectoryServer>) : ServerList
}

@Immutable
internal data class OpenedServer(val server: DirectoryServer, val answer: ServerAnswer = ServerAnswer.Asking)

/** What the server itself answered: the directory's copy may be days old. */
@Immutable
internal sealed interface ServerAnswer {
    data object Asking : ServerAnswer

    data object Silent : ServerAnswer

    /**
     * @property contact an email address, else the handle of who to write to; null where the server names no one.
     * @property open whether it takes new people now, on a page of its own.
     */
    data class Answered(val contact: String?, val rules: List<String>, val open: Boolean) : ServerAnswer
}

/** Offers the Aloha Directory's servers with free accounts, and asks the one that is opened about itself. */
@HiltViewModel
internal class FindServerViewModel @Inject constructor(
    private val directory: ServerDirectory,
    private val finder: ServerFinder,
) : ViewModel() {
    private val state = MutableStateFlow(FindServerUiState())
    val uiState: StateFlow<FindServerUiState> = state.asStateFlow()

    private var loading: Job? = null
    private var asking: Job? = null

    /** Loads the list where there is none yet: one already shown keeps its order. */
    fun onShown() {
        if (state.value.list !is ServerList.Loaded && loading?.isActive != true) load()
    }

    fun onTryAgain(): Unit = load()

    fun onOpen(server: DirectoryServer) {
        state.update { it.copy(opened = OpenedServer(server)) }
        asking?.cancel()
        asking = viewModelScope.launch {
            val answer = when (val found = finder.find(server.domain)) {
                is ServerLookup.Found -> ServerAnswer.Answered(
                    found.server.contact,
                    found.server.rules,
                    open = found.server.toCard().signUpAt(finder.hostOf(server.domain)) != null,
                )

                else -> ServerAnswer.Silent
            }
            state.update { it.copy(opened = OpenedServer(server, answer)) }
        }
    }

    fun onClose() {
        asking?.cancel()
        state.update { it.copy(opened = null) }
    }

    private fun load() {
        state.update { it.copy(list = ServerList.Loading) }
        loading?.cancel()
        loading = viewModelScope.launch {
            val here = Locale.getDefault()
            val list = directory.servers()?.offer(here.language, here.country)
            state.update { it.copy(list = list?.let(ServerList::Loaded) ?: ServerList.Failed) }
        }
    }
}
