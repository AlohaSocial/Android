// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.moderation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.Authorization
import social.aloha.core.data.OAuthCallbackInbox
import social.aloha.core.data.SignInCoordinator
import social.aloha.core.data.SignInResult
import social.aloha.core.data.moderation.Moderation
import social.aloha.core.model.AdminAccount
import social.aloha.core.model.AdminAccountAction
import social.aloha.core.model.AdminLink
import social.aloha.core.model.AdminReport
import social.aloha.core.model.AdminTag
import social.aloha.core.model.ModeratorRole
import social.aloha.core.model.ReportCategory
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.Status
import social.aloha.core.network.ApiError
import social.aloha.core.network.endpoints.AdminAccountEndpoints.Origin
import social.aloha.core.network.endpoints.AdminAccountEndpoints.Standing
import social.aloha.core.network.endpoints.ModerationEndpoints.TrendKind

internal enum class ModerationTab { Reports, Accounts, Trends, Server, Activity }

/**
 * The console for one moderator. Each list is null until it arrived. [consent] while the account's token
 * does not carry the admin scopes yet: the server answered 403, and a second authorisation asks for them.
 * [refused] after the server would not take a decision, which then stands as it was.
 */
@Immutable
internal data class ModerationState(
    val role: ModeratorRole? = null,
    val consent: Boolean = false,
    val authorizing: Boolean = false,
    val resolvedShown: Boolean = false,
    val reports: List<AdminReport>? = null,
    val standing: Standing = Standing.Active,
    val origin: Origin = Origin.Any,
    val username: String = "",
    val accounts: List<AdminAccount>? = null,
    val tags: List<AdminTag>? = null,
    val posts: List<Status>? = null,
    val links: List<AdminLink>? = null,
    /** The hashtags kept off the trending lists. */
    val hiddenTags: List<String>? = null,
    val failed: Boolean = false,
    val refused: Boolean = false,
    /** The authorisation page to open in the browser, once. */
    val open: String? = null,
) {
    val tabs: List<ModerationTab>
        get() = listOfNotNull(
            ModerationTab.Reports.takeIf { role?.reports == true },
            ModerationTab.Accounts.takeIf { role?.accounts == true },
            ModerationTab.Trends.takeIf { role?.trends == true },
            ModerationTab.Server.takeIf { ruleListsOf(role).isNotEmpty() },
            ModerationTab.Activity.takeIf { role?.dashboard == true },
        )
}

@HiltViewModel(assistedFactory = ModerationViewModel.Factory::class)
internal class ModerationViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val moderation: Moderation,
    private val coordinator: SignInCoordinator,
    private val inbox: OAuthCallbackInbox,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): ModerationViewModel
    }

    private val current = MutableStateFlow(ModerationState())
    val state: StateFlow<ModerationState> = current.asStateFlow()
    private val lists = ListLoader(moderation, current)
    private val changes = Optimistic(viewModelScope, current) { accounts.byId(readerId) }

    init {
        load()
        // the browser hands the moderator's authorisation back here; a sign-in's is not ours to take
        viewModelScope.launch {
            inbox.callback.filterNotNull().collect { uri ->
                if (!current.value.authorizing) return@collect
                val result = coordinator.complete(uri, moderation = true)
                if (result == SignInResult.NotForUs) return@collect
                inbox.consume(uri)
                val granted = result is SignInResult.SignedIn
                current.update { it.copy(authorizing = false, consent = false, refused = !granted) }
                if (granted) load()
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            current.update { it.copy(failed = false) }
            val role = moderation.role(reader)
            current.update { it.copy(role = role, failed = role == null) }
            if (role == null) return@launch
            if (role.reports) launch { lists.reports(reader) }
            if (role.accounts) launch { lists.accounts(reader) }
            if (role.trends) launch { lists.trends(reader) }
        }
    }

    fun showResolved(resolved: Boolean) {
        current.update { it.copy(resolvedShown = resolved, reports = null) }
        changes.withReader { lists.reports(it) }
    }

    /** Which accounts show: of a standing, local or remote, whose username starts as typed. */
    fun findAccounts(
        standing: Standing = current.value.standing,
        origin: Origin = current.value.origin,
        username: String = current.value.username,
    ) {
        current.update { it.copy(standing = standing, origin = origin, username = username, accounts = null) }
        changes.withReader { lists.accounts(it) }
    }

    /** Takes the report, or gives it back; the row shows what the server answered. */
    fun assign(id: String, mine: Boolean) = changes.withReader { reader ->
        lists.report(id, moderation.assign(reader, id, mine))
    }

    /** A resolved report leaves the unresolved queue, a reopened one the resolved list. */
    fun resolve(id: String, resolved: Boolean) = changes.drop(REPORTS, { it.id == id }) { reader ->
        moderation.resolve(reader, id, resolved) is Answer.Got
    }

    /** Silences or suspends the account a report is about, and resolves the report with it. */
    fun actOnReport(report: AdminReport, action: AdminAccountAction) {
        val target = report.targetAccount?.id ?: return
        changes.drop(REPORTS, { it.id == report.id }) { reader ->
            moderation.act(reader, target, action, reportId = report.id)
        }
    }

    /** Silences or suspends an account; it leaves the list of the standing it had. */
    fun act(id: String, action: AdminAccountAction) = changes.drop(ACCOUNTS, { it.id == id }) { reader ->
        moderation.act(reader, id, action)
    }

    /** Lifts what the account's standing says: the silence, the suspension or the forced warning. */
    fun lift(account: AdminAccount) = changes.drop(ACCOUNTS, { it.id == account.id }) { reader ->
        moderation.lift(reader, account) is Answer.Got
    }

    /** Deletes everything the account posted here; it leaves the list. */
    fun deleteContent(id: String) = changes.drop(ACCOUNTS, { it.id == id }) { reader ->
        moderation.deleteContent(reader, id)
    }

    /** Files the report under [category]; the row shows what the server answered. */
    fun recategorise(id: String, category: ReportCategory) = changes.withReader { reader ->
        lists.report(id, moderation.recategorise(reader, id, category))
    }

    /**
     * Lets a tag, link or post trend, or keeps it off the lists. A hidden tag let trend again leaves the
     * hidden ones; after any decision on a tag they are read again.
     */
    fun review(kind: TrendKind, id: String, approve: Boolean) {
        val send: suspend (SignedInAccount) -> Boolean = { reader ->
            moderation.review(reader, kind, id, approve).also { taken ->
                if (taken && kind == TrendKind.Tags) lists.hiddenTags(reader)
            }
        }
        val hidden = kind == TrendKind.Tags && id in current.value.hiddenTags.orEmpty()
        when {
            hidden -> changes.drop(HIDDEN, { it == id }, send)
            kind == TrendKind.Tags -> changes.drop(TAGS, { it.id == id }, send)
            kind == TrendKind.Links -> changes.drop(LINKS, { it.id == id }, send)
            else -> changes.drop(POSTS, { it.id == id }, send)
        }
    }

    /** Asks the server for the admin scopes; the browser comes back through the inbox. */
    fun allow() = changes.withReader { reader ->
        current.update { it.copy(authorizing = true) }
        when (val started = coordinator.beginModeration(reader)) {
            is Authorization.Started -> current.update { it.copy(open = started.url) }
            is Authorization.Failed -> current.update { it.copy(authorizing = false, refused = true) }
        }
    }

    fun onOpened() {
        current.update { it.copy(open = null) }
    }

    fun onRefusalShown() {
        current.update { it.copy(refused = false) }
    }
}

/** Changes the console's [state] at once, before the server answered, and takes back what it refused. */
internal class Optimistic(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ModerationState>,
    private val reader: suspend () -> SignedInAccount?,
) {
    /**
     * The row [matches] picks leaves [list] at once; where the server refused, it alone comes back where it
     * was, and that is said. Whatever else changed meanwhile stays.
     */
    fun <T> drop(list: Rows<T>, matches: (T) -> Boolean, send: suspend (SignedInAccount) -> Boolean) {
        val rows = list.get(state.value).orEmpty()
        val at = rows.indexOfFirst(matches)
        val row = rows.getOrNull(at) ?: return
        state.update { list.put(it, list.get(it)?.filterNot(matches)).copy(refused = false) }
        scope.launch {
            val signedIn = reader()
            if (signedIn == null || !send(signedIn)) {
                state.update { list.put(it, list.get(it)?.putBack(row, at)).copy(refused = true) }
            }
        }
    }

    /** Runs [block] for the moderator, unless they signed out meanwhile. */
    fun withReader(block: suspend (SignedInAccount) -> Unit) {
        scope.launch { reader()?.let { block(it) } }
    }
}

/** One of the console's lists, to take a row out of and put it back in. */
internal class Rows<T>(val get: (ModerationState) -> List<T>?, val put: (ModerationState, List<T>?) -> ModerationState)

private val REPORTS = Rows({ it.reports }, { state, list -> state.copy(reports = list) })
private val ACCOUNTS = Rows({ it.accounts }, { state, list -> state.copy(accounts = list) })
private val TAGS = Rows({ it.tags }, { state, list -> state.copy(tags = list) })
private val LINKS = Rows({ it.links }, { state, list -> state.copy(links = list) })
private val POSTS = Rows({ it.posts }, { state, list -> state.copy(posts = list) })
private val HIDDEN = Rows({ it.hiddenTags }, { state, list -> state.copy(hiddenTags = list) })

/** [row] back at [at], unless it is there again already. */
internal fun <T> List<T>.putBack(row: T, at: Int): List<T> =
    if (row in this) this else toMutableList().apply { add(at.coerceIn(0, size), row) }
