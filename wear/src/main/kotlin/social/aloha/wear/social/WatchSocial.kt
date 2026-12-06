// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.wear.social

import androidx.compose.runtime.Immutable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import social.aloha.core.html.StatusHtmlParser
import social.aloha.core.model.Notification
import social.aloha.core.model.NotificationKind
import social.aloha.core.model.Status
import social.aloha.core.model.TimelineSource
import social.aloha.core.model.Visibility
import social.aloha.core.network.ApiClient
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Credentials
import social.aloha.core.network.RateLimiter
import social.aloha.core.network.TokenRenewal
import social.aloha.core.network.di.IoDispatcher
import social.aloha.core.network.endpoints.AccountEndpoints
import social.aloha.core.network.endpoints.ComposeEndpoints
import social.aloha.core.network.endpoints.InstanceEndpoints
import social.aloha.core.network.endpoints.NotificationEndpoints
import social.aloha.core.network.endpoints.StatusAction
import social.aloha.core.network.endpoints.StatusEndpoints
import social.aloha.core.network.endpoints.StatusPost
import social.aloha.core.network.endpoints.TimelineEndpoints
import social.aloha.core.network.valueOrNull
import social.aloha.wear.auth.PhoneAccounts
import social.aloha.wear.auth.WatchAccount
import social.aloha.wear.auth.WatchAccounts

/** A post as the watch shows it: who wrote it, its text without markup, and the reader's own marks on it. */
@Immutable
data class WatchPost(
    val id: String,
    val author: String,
    val authorHandle: String,
    val boostedBy: String?,
    val text: String,
    val warning: String,
    val visibility: Visibility,
    val favourited: Boolean,
    val boosted: Boolean,
    val bookmarked: Boolean,
    /** The handles the post mentions, which a reply mentions again. */
    val mentions: List<String> = emptyList(),
)

/** One notification: who did what, [accountId] being who, and the post it is about where there is one. */
@Immutable
data class WatchNotice(
    val id: String,
    val kind: NotificationKind,
    val who: String,
    val post: WatchPost?,
    val accountId: String = "",
)

/** A direct conversation: who is in it besides the reader, its newest message, and whether that is unread. */
@Immutable
data class WatchConversation(val id: String, val who: String, val post: WatchPost?, val unread: Boolean)

/**
 * The server as the watch reaches it, with the account it is signed in to. A token the server refuses has
 * been revoked, by the person or by the phone signing out, so the watch forgets the account and signs out;
 * an account handed over from the phone first asks the phone for its token, which a refresh there replaced.
 */
@Singleton
class WatchSocial @Inject constructor(
    private val accounts: WatchAccounts,
    private val phone: PhoneAccounts,
    private val http: OkHttpClient,
    private val rateLimiter: RateLimiter,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun home(): List<WatchPost>? =
        call(TimelineEndpoints.timeline(TimelineSource.Home, limit = ROWS))?.map(::post)

    suspend fun notifications(): List<WatchNotice>? =
        call(NotificationEndpoints.flat(limit = ROWS))?.map { it.notice() }

    suspend fun post(id: String): WatchPost? = call(StatusEndpoints.status(id))?.let(::post)

    /** The reader's direct conversations, newest first. */
    suspend fun messages(): List<WatchConversation>? = call(TimelineEndpoints.conversations(limit = ROWS))?.map {
        WatchConversation(
            it.id,
            it.accounts.joinToString { who ->
                who.bestDisplayName
            },
            it.lastStatus?.let(::post),
            it.unread,
        )
    }

    /** How many direct conversations have something unread, for the watch face. */
    suspend fun unreadMessages(): Int? = call(TimelineEndpoints.conversationsUnreadCount())?.count

    /**
     * Posts [text] as a new post, as visible as the reader's posts are by default; true once sent, false
     * without sending when that default could not be read.
     */
    suspend fun publish(text: String): Boolean {
        val preferences = call(InstanceEndpoints.preferences()) ?: return false
        val visibility = preferences.defaultVisibility ?: Visibility.Public
        return call(ComposeEndpoints.post(StatusPost(text = text, visibility = visibility))) != null
    }

    /** Follows account [id], as from a follow notification; true once the server took it. */
    suspend fun follow(id: String): Boolean = call(AccountEndpoints.follow(id)) != null

    /** Whether the watch holds an account, so a surface can say "sign in" rather than "nothing". */
    suspend fun signedIn(): Boolean = accounts.current() != null

    /** How many notifications the reader has not seen, for the watch face. */
    suspend fun unreadCount(): Int? = call(NotificationEndpoints.unreadCount(grouped = false))?.count

    /** The newest mention, for the tile; null when there is none or the server could not be asked. */
    suspend fun latestMention(): WatchNotice? = call(
        NotificationEndpoints.flat(limit = 1, types = listOf(NotificationKind.Mention.wire)),
    )?.firstOrNull()?.notice()

    /** Favourites, boosts or bookmarks [post], or takes that back where it is set; the post as it is now. */
    suspend fun toggle(post: WatchPost, mark: Mark): WatchPost? {
        val action = when (mark) {
            Mark.Favourite -> if (post.favourited) StatusAction.Unfavourite else StatusAction.Favourite
            Mark.Boost -> if (post.boosted) StatusAction.Unreblog else StatusAction.Reblog
            Mark.Bookmark -> if (post.bookmarked) StatusAction.Unbookmark else StatusAction.Bookmark
        }
        return call(StatusEndpoints.action(post.id, action))?.let(::post)
    }

    /**
     * Answers [post] with [text], to its author and everyone it mentions, as visible as the post itself; true
     * once sent. The reader is never mentioned in their own reply.
     */
    suspend fun reply(post: WatchPost, text: String): Boolean {
        val body = replyText(post, text, accounts.current()?.handle)
        return call(
            ComposeEndpoints.post(StatusPost(text = body, visibility = post.visibility, inReplyToId = post.id)),
        ) != null
    }

    private suspend fun <T> call(request: ApiRequest<T>): T? {
        val account = accounts.current() ?: return null
        val base = account.apiBase.toHttpUrlOrNull() ?: return null
        var token = account.token
        val client = ApiClient(
            base,
            { Credentials(token) },
            http,
            rateLimiter,
            io,
            // forgetting only the token refused leaves an account signed in or renewed since then alone
            onUnauthorised = { accounts.forget(token) },
            renew = { rejected ->
                fromPhone(account, rejected)?.let {
                    token = it
                    TokenRenewal.Renewed
                } ?: TokenRenewal.Refused
            },
        )
        return client.execute(request).valueOrNull()
    }

    /**
     * The token that replaced [rejected] in an account handed over from the phone, asked of the phone; null
     * for the watch's own account, and where the phone is out of reach or holds no newer token for it.
     */
    private suspend fun fromPhone(account: WatchAccount, rejected: String): String? {
        if (!account.shared) return null
        phone.account(rejected)
            ?.takeIf { it.apiBase == account.apiBase && it.handle == account.handle && it.token.isNotEmpty() }
            ?.let { accounts.renew(rejected, it.token) }
        return accounts.current()
            ?.takeIf { it.shared && it.apiBase == account.apiBase && it.handle == account.handle }
            ?.token?.takeIf { it != rejected }
    }

    enum class Mark { Favourite, Boost, Bookmark }

    private companion object {
        /** A watch shows a screenful or two; the phone has the rest. */
        const val ROWS = 20
    }
}

/** [text] as a reply to [post]: its author and the handles it mentions first, each once, but never [self]. */
internal fun replyText(post: WatchPost, text: String, self: String?): String {
    val mentioned = (listOf(post.authorHandle) + post.mentions).distinct().filter { it != self }
    return (mentioned.map { "@$it" } + text).joinToString(" ")
}

private fun post(status: Status): WatchPost {
    val shown = status.displayed
    return WatchPost(
        id = shown.id,
        author = shown.account.bestDisplayName,
        authorHandle = shown.account.acct,
        boostedBy = status.reblog?.let { status.account.bestDisplayName },
        text = StatusHtmlParser.plainText(shown.content),
        warning = shown.spoilerText,
        visibility = shown.visibility,
        favourited = shown.favourited,
        boosted = shown.reblogged,
        bookmarked = shown.bookmarked,
        mentions = shown.mentions.map { it.acct },
    )
}

private fun Notification.notice() = WatchNotice(id, type, account.bestDisplayName, status?.let(::post), account.id)
