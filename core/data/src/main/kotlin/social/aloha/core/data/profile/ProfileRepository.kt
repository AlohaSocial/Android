// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.profile

import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.data.saved.PostPage
import social.aloha.core.data.saved.PostPager
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.model.Account
import social.aloha.core.model.AccountList
import social.aloha.core.model.BlueskyHandle
import social.aloha.core.model.MediaCollection
import social.aloha.core.model.ProfileHighlights
import social.aloha.core.model.Relationship
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.Story
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.ApiResult
import social.aloha.core.network.Paginated
import social.aloha.core.network.endpoints.AccountAction
import social.aloha.core.network.endpoints.AccountEndpoints
import social.aloha.core.network.endpoints.BlockEndpoints
import social.aloha.core.network.endpoints.BlueskyDiscoveryEndpoints
import social.aloha.core.network.endpoints.CollectionEndpoints
import social.aloha.core.network.endpoints.ListEndpoints
import social.aloha.core.network.endpoints.Paging
import social.aloha.core.network.endpoints.ProfileEndpoints
import social.aloha.core.network.endpoints.StoryEndpoints

/** What the reader can change about how they relate to an account. */
public sealed interface RelationshipChange {
    /** Follows, or changes an existing follow: whether their boosts show, whether each post notifies. */
    public data class Follow(val reblogs: Boolean = true, val notify: Boolean = false) : RelationshipChange

    public data object Unfollow : RelationshipChange

    /** Mutes, with their notifications too when [notifications], for [durationSeconds] or for good. */
    public data class Mute(val notifications: Boolean = true, val durationSeconds: Long? = null) : RelationshipChange

    public data object Unmute : RelationshipChange

    public data object Block : RelationshipChange

    public data object Unblock : RelationshipChange

    /** Features them on the reader's own profile, or with [featured] false stops featuring them. */
    public data class Feature(val featured: Boolean) : RelationshipChange

    /** Makes them stop following the reader, without blocking them. */
    public data object RemoveFollower : RelationshipChange

    /** The reader's own note about them, seen by nobody else. */
    public data class Note(val text: String) : RelationshipChange
}

/** One of the reader's lists, and whether the account is on it. */
public data class ListChoice(val list: AccountList, val member: Boolean)

/** One page of accounts, and where the next begins; none at the end. */
public data class AccountPage(val accounts: List<Account>, val next: HttpUrl?)

/**
 * Profiles as the reader's server knows them. Nothing here is stored: a profile is fetched when it
 * opens, and its posts come through the timeline cache like any other timeline's.
 */
@Singleton
public class ProfileRepository @Inject constructor(
    private val clients: ClientFactory,
    private val statuses: StatusRepository,
    private val followed: FollowedAuthors,
) {
    private val pager = PostPager(clients, statuses)

    /**
     * The account by its id on the reader's server, or by its handle. A handle the server has not met
     * (a remote account nobody there follows) is looked up with a resolving search, which fetches it.
     */
    public suspend fun resolve(reader: SignedInAccount, id: String?, acct: String?): Answer<Account> {
        if (id != null) return clients.answer(reader, AccountEndpoints.account(id))
        val handle = acct?.removePrefix("@") ?: return Answer.Missed(ApiError.NotFound)
        return when (val found = clients.answer(reader, AccountEndpoints.lookup(handle))) {
            is Answer.Got -> found
            is Answer.Missed -> if (found.error != ApiError.NotFound) found else searched(reader, handle)
        }
    }

    public suspend fun relationship(reader: SignedInAccount, id: String): Relationship? =
        (clients.answer(reader, AccountEndpoints.relationships(listOf(id))) as? Answer.Got)?.value?.firstOrNull()

    /**
     * Unfollowing also withdraws a follow request that is still waiting. Blocking or muting takes what
     * the account posted or was boosted in out of every stored timeline, as the server does.
     */
    public suspend fun change(reader: SignedInAccount, id: String, change: RelationshipChange): Answer<Relationship> =
        clients.answer(
            reader,
            when (change) {
                is RelationshipChange.Follow -> AccountEndpoints.follow(id, change.reblogs, change.notify)

                RelationshipChange.Unfollow -> AccountEndpoints.action(id, AccountAction.Unfollow)

                is RelationshipChange.Mute -> AccountEndpoints.mute(id, change.notifications, change.durationSeconds)

                RelationshipChange.Unmute -> AccountEndpoints.action(id, AccountAction.Unmute)

                RelationshipChange.Block -> AccountEndpoints.action(id, AccountAction.Block)

                RelationshipChange.Unblock -> AccountEndpoints.action(id, AccountAction.Unblock)

                RelationshipChange.RemoveFollower -> AccountEndpoints.action(id, AccountAction.RemoveFromFollowers)

                is RelationshipChange.Feature ->
                    AccountEndpoints.action(id, if (change.featured) AccountAction.Endorse else AccountAction.Unendorse)

                is RelationshipChange.Note -> ProfileEndpoints.setNote(id, change.text)
            },
        ).also { answer ->
            val hides = change == RelationshipChange.Block || change is RelationshipChange.Mute
            if (hides && answer is Answer.Got) statuses.removeAuthor(reader.id, id)
            if (answer is Answer.Got) followed.learn(reader.id, answer.value)
        }

    /**
     * Blocks, or with [block] false unblocks, the whole server [domain] of account [id]: nothing from
     * it shows, and the reader's followers there are removed. The relationship as it then is.
     */
    public suspend fun blockDomain(
        reader: SignedInAccount,
        id: String,
        domain: String,
        block: Boolean,
    ): Answer<Relationship> {
        val request = if (block) BlockEndpoints.blockDomain(domain) else BlockEndpoints.unblockDomain(domain)
        return when (val answer = clients.answer(reader, request)) {
            is Answer.Got -> {
                // at least this account's posts go from the cache; the rest of its server goes on refresh
                if (block) statuses.removeAuthor(reader.id, id)
                relationship(reader, id)?.let { Answer.Got(it) } ?: Answer.Missed(ApiError.NotFound)
            }

            is Answer.Missed -> answer
        }
    }

    /** The reader's lists, each saying whether account [id] is on it. */
    public suspend fun lists(reader: SignedInAccount, id: String): Answer<List<ListChoice>> {
        val all = clients.answer(reader, ListEndpoints.all())
        val holding = clients.answer(reader, ProfileEndpoints.listsContaining(id))
        return when {
            all is Answer.Missed -> all

            holding is Answer.Missed -> holding

            else -> {
                val on = (holding as Answer.Got).value.mapTo(HashSet()) { it.id }
                Answer.Got((all as Answer.Got).value.map { ListChoice(it, it.id in on) })
            }
        }
    }

    /** Puts account [id] on list [listId], or takes it off unless [add]. */
    public suspend fun setListed(reader: SignedInAccount, listId: String, id: String, add: Boolean): Answer<Unit> =
        clients.answer(
            reader,
            if (add) {
                ListEndpoints.addAccounts(
                    listId,
                    listOf(id),
                )
            } else {
                ListEndpoints.removeAccounts(listId, listOf(id))
            },
        )

    /**
     * Where [account] is on Bluesky: as it came, or for an account of the reader's own server that came
     * without, from its public page, which Aloha Social fills for its own accounts.
     */
    public suspend fun bluesky(reader: SignedInAccount, account: Account): BlueskyHandle? = account.bluesky ?: run {
        if (!reader.capabilities.isNextcloudSocial || '@' in account.acct) return null
        (clients.answer(reader, BlueskyDiscoveryEndpoints.handleOf(account.username)) as? Answer.Got)?.value
    }

    /** Aloha Social's twelve weeks of posting, for its own accounts; null elsewhere or when it has none. */
    public suspend fun highlights(reader: SignedInAccount, id: String): ProfileHighlights? {
        if (!reader.capabilities.isNextcloudSocial) return null
        return (clients.answer(reader, ProfileEndpoints.highlights(id)) as? Answer.Got)?.value?.takeIf { it.available }
    }

    public suspend fun stories(reader: SignedInAccount, id: String): Answer<List<Story>> =
        clients.answer(reader, StoryEndpoints.forAccount(id))

    public suspend fun collections(reader: SignedInAccount, id: String): Answer<List<MediaCollection>> =
        clients.answer(reader, CollectionEndpoints.forAccount(id))

    /**
     * The photos others tagged account [id] in (Pixelfed's `tagged`, which Aloha Social serves at
     * `api/v1.1`, newest first), the page after [after]; it pages on from the oldest post read, as the web
     * app does with `max_id`.
     */
    public suspend fun tagged(reader: SignedInAccount, id: String, after: PostPage? = null): Answer<PostPage> =
        pager.page(reader, after, byPostId = true) { ProfileEndpoints.tagged(id, anchor = it) }

    /** Takes the reader's own name off post [statusId], a photo someone tagged them in. */
    public suspend fun untagMe(reader: SignedInAccount, statusId: String): Answer<Unit> =
        clients.answer(reader, ProfileEndpoints.untagMe(statusId))

    /** A list of accounts such as followers, a page at a time along the server's `Link` header. */
    public suspend fun people(
        reader: SignedInAccount,
        request: ApiRequest<List<Account>>,
        next: HttpUrl?,
    ): Answer<AccountPage> {
        val client = clients.forAccount(reader) ?: return Answer.Missed(ApiError.NotFound)
        val result: ApiResult<Paginated<Account>> =
            next?.let { client.page(it, request, Paging.DEFAULT_LIMIT) } ?: client.page(request, Paging.DEFAULT_LIMIT)
        return when (result) {
            is ApiResult.Success -> Answer.Got(AccountPage(result.value.items, result.value.link.next))
            is ApiResult.Failure -> Answer.Missed(result.error)
        }
    }

    private suspend fun searched(reader: SignedInAccount, handle: String): Answer<Account> =
        when (val found = clients.answer(reader, AccountEndpoints.search(handle, limit = 1, resolve = true))) {
            // only the account asked for: a search also answers with near matches
            is Answer.Got -> found.value.firstOrNull { sameHandle(it.acct, handle, reader.host) }
                ?.let { Answer.Got(it) } ?: Answer.Missed(ApiError.NotFound)

            is Answer.Missed -> found
        }
}

/** Whether [acct], as the reader's server writes it (no domain for its own accounts), is [handle]. */
internal fun sameHandle(acct: String, handle: String, readerHost: String): Boolean {
    val full = if ('@' in acct) acct else "$acct@$readerHost"
    return full.equals(handle, ignoreCase = true) || acct.equals(handle, ignoreCase = true)
}
