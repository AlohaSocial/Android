// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import social.aloha.core.model.Card

/** A composer opened for more than a post or a reply. */
public sealed interface ComposerStart {
    public data object Story : ComposerStart

    public data class Quote(val statusId: String) : ComposerStart
}

/** A page reached from a post that only some servers have. */
public sealed interface StatusExtra {
    /** The reader's collections, to put their post [statusId] into. */
    public data class AddToCollection(val statusId: String) : StatusExtra

    /** Where the reader's own post [statusId] was delivered, server by server. */
    public data class Delivery(val statusId: String) : StatusExtra

    /** Who is in the pictures of the reader's own post [statusId], named by its author. */
    public data class TagPeople(val statusId: String) : StatusExtra

    /** The public posts tagged with the place [id], called [name]. */
    public data class Place(val id: String, val name: String) : StatusExtra

    /** The reader's filters, to put post [statusId] into. */
    public data class FilterPost(val statusId: String) : StatusExtra

    /** Puts the event of post [statusId] into the reader's Nextcloud Calendar. */
    public data class EventImport(val statusId: String) : StatusExtra
}

/** Where a post sends the person: its thread, a profile by id or handle, a hashtag, or a reply to it. */
public interface StatusNavigation {
    /** The thread of [statusId]; with [history], the post's edits open over it. */
    public fun openThread(statusId: String, history: Boolean = false)

    public fun openProfile(accountId: String?, acct: String?)

    public fun openTag(name: String)

    /** A web address: in the app when it is a post, profile or hashtag the server finds, else the browser. */
    public fun openWeb(url: String)

    /** The composer: a new post, or a reply to [replyToId] when given. */
    public fun openComposer(replyToId: String?)

    /** The composer, for a story (only a server with stories offers it) or a quote. */
    public fun openComposerFor(start: ComposerStart) {}

    /** The composer on the reader's own post [statusId]: edited, or deleted and written again when [redraft]. */
    public fun editPost(statusId: String, redraft: Boolean)

    /** A report about account [accountId], known as [handle], about its post [statusId] when given. */
    public fun report(accountId: String, handle: String, statusId: String?)

    /** A page about a post or what it carries, which only some servers have. */
    public fun openExtra(extra: StatusExtra) {}

    /**
     * The media viewer on a post's [index]th attachment; without one, the post. [accountId] names the account
     * that holds it where that is not the one in use, for a post shown among every account's.
     */
    public fun openMedia(statusId: String, index: Int, accountId: String? = null): Unit = openThread(statusId)

    /** The watch page of a post's video; without one, the post. */
    public fun openVideo(statusId: String): Unit = openThread(statusId)

    /** The reader's own collections. */
    public fun openCollections() {}

    /** What is trending with pictures, and who, from Photos. */
    public fun openPhotoExplore() {}

    /** Collection [collectionId], called [title]; the reader changes it when it is their [own]. */
    public fun openCollection(collectionId: String, title: String, own: Boolean) {}

    /**
     * Opens post `statusId`'s thread, else profile `accountId`, in a new window; null where a window of
     * its own makes no sense, which is anywhere but a wide screen or beside another app.
     */
    public val newWindow: ((statusId: String?, accountId: String?) -> Unit)? get() = null
}

/**
 * The actions of a post read in a list and acted on in its thread: whatever would change it, a boost,
 * a favourite, a vote, a delete, opens the thread instead, where it is done and shown as done.
 */
@Composable
public fun rememberThreadRoutedActions(navigation: StatusNavigation): StatusActions {
    val context = LocalContext.current
    val nav by rememberUpdatedState(navigation)
    return remember(context) { ThreadRoutedActions(context) { nav } }
}

private class ThreadRoutedActions(context: Context, private val navigation: () -> StatusNavigation) :
    RoutedStatusActions(
        context,
        navigation,
        onCopied = {},
        onDeleteAsked = { navigation().openThread(it.row.statusId) },
    ) {
    override fun onBoost(row: StatusRowUi) = navigation().openThread(row.statusId)

    override fun onFavourite(row: StatusRowUi) = navigation().openThread(row.statusId)

    override fun onBookmark(row: StatusRowUi) = navigation().openThread(row.statusId)

    override fun onMute(row: StatusRowUi) = navigation().openThread(row.statusId)

    override fun onPin(row: StatusRowUi) = navigation().openThread(row.statusId)

    override fun onVote(row: StatusRowUi, choices: List<Int>) = navigation().openThread(row.statusId)
}

/**
 * Where a link leads: a profile, a hashtag, a place, or a web address. Someone named under another
 * server's name ([namingFrom]) opens by their handle, never by that server's id.
 */
public fun StatusNavigation.openLink(target: RichLinkTarget): Unit = when (target) {
    is RichLinkTarget.Mention -> openProfile(target.accountId?.takeUnless(::isElsewhere), target.acct)
    is RichLinkTarget.Hashtag -> openTag(target.name)
    is RichLinkTarget.Web -> openWeb(target.url)
    is RichLinkTarget.Place -> openExtra(StatusExtra.Place(target.id, target.name))
}

/** A delete the person asked for, of [row]; with [redraft] the post is written again after. */
public data class DeleteRequest(val row: StatusRowUi, val redraft: Boolean)

/**
 * The part of a row's actions every screen showing posts shares: links, the thread, profiles, and the
 * menu items that leave the app (share, copy, the browser). A screen supplies what changes a post.
 *
 * @param onCopied the link is on the clipboard, which the screen confirms.
 * @param onDeleteAsked the person asked to delete a post, or to write it again, which the screen
 *   confirms first.
 * @param hasCollections whether the reader's server keeps collections, which the reader's own posts can go into.
 * @param alohaSocial whether the reader's server is Aloha Social, which archives the reader's own posts (off the
 *   profile, deleting nothing) and reports where they were delivered.
 */
public abstract class RoutedStatusActions(
    private val context: Context,
    private val navigation: () -> StatusNavigation,
    private val onCopied: () -> Unit,
    private val onDeleteAsked: (DeleteRequest) -> Unit,
    private val hasCollections: () -> Boolean = { false },
    private val alohaSocial: () -> Boolean = { false },
) : StatusActions {
    override val quotes: Boolean get() = true

    override fun onQuote(row: StatusRowUi): Unit = navigation().openComposerFor(ComposerStart.Quote(row.statusId))

    override val menu: Set<StatusMenuItem>
        get() = buildSet {
            addAll(SHARED)
            if (hasCollections()) add(StatusMenuItem.AddToCollection)
            if (alohaSocial()) addAll(ALOHA_SOCIAL)
            if (navigation().newWindow != null) add(StatusMenuItem.OpenInNewWindow)
        }

    /** Archives the reader's own post; only offered where [alohaSocial] says the server can. */
    public open fun onArchive(row: StatusRowUi) {}

    /** Asks who may quote the reader's own post from now on; only offered where [alohaSocial] says the server can. */
    public open fun onQuotePolicy(row: StatusRowUi) {}

    /** Asks who may reply to the reader's own post from now on; only offered where [alohaSocial] says it can. */
    public open fun onReplyPolicy(row: StatusRowUi) {}

    /** Hides the reply [row] from the conversation of the reader's own post, or shows it again. */
    public open fun onHideReply(row: StatusRowUi) {}

    /** Asks to detach the reader's own post from [row], which quotes it; only where [alohaSocial] says it can. */
    public open fun onDetachQuote(row: StatusRowUi) {}

    public abstract fun onMute(row: StatusRowUi)

    public abstract fun onPin(row: StatusRowUi)

    override fun onOpen(statusId: String): Unit = navigation().openThread(statusId)

    override fun onHistory(row: StatusRowUi): Unit = navigation().openThread(row.statusId, history = true)

    override fun onProfile(accountId: String): Unit = navigation().openProfile(accountId, null)

    override fun onLink(target: RichLinkTarget): Unit = navigation().openLink(target)

    // a picture opens in the viewer, at that picture; the rest of the row opens the post
    override fun onMedia(row: StatusRowUi, index: Int): Unit = navigation().openMedia(row.statusId, index)

    override fun onReply(row: StatusRowUi): Unit = navigation().openComposer(row.statusId)

    // only a thread's focused post has its reactions fetched, and offers them; its screen reacts
    override fun onReact(row: StatusRowUi, name: String, add: Boolean): Unit = Unit

    override fun onMenu(row: StatusRowUi, item: StatusMenuItem) {
        val url = row.url
        when (item) {
            StatusMenuItem.Share -> url?.let { shareLink(context, it) }

            StatusMenuItem.ShareImage -> sharePostImage(context, row)

            StatusMenuItem.CopyLink -> url?.let {
                copyLink(context, it)
                onCopied()
            }

            StatusMenuItem.OpenInBrowser -> url?.let { openInBrowser(context, it) }

            StatusMenuItem.MuteConversation -> onMute(row)

            StatusMenuItem.Pin -> onPin(row)

            StatusMenuItem.Edit -> navigation().editPost(row.statusId, redraft = false)

            StatusMenuItem.Redraft -> onDeleteAsked(DeleteRequest(row, redraft = true))

            StatusMenuItem.Delete -> onDeleteAsked(DeleteRequest(row, redraft = false))

            StatusMenuItem.Report -> navigation().report(row.author.id, row.author.handle, row.statusId)

            StatusMenuItem.AddToCollection -> navigation().openExtra(StatusExtra.AddToCollection(row.statusId))

            StatusMenuItem.Archive -> onArchive(row)

            StatusMenuItem.Delivery -> navigation().openExtra(StatusExtra.Delivery(row.statusId))

            StatusMenuItem.FilterPost -> navigation().openExtra(StatusExtra.FilterPost(row.statusId))

            StatusMenuItem.ImportEvent -> navigation().openExtra(StatusExtra.EventImport(row.statusId))

            StatusMenuItem.TagPeople -> navigation().openExtra(StatusExtra.TagPeople(row.statusId))

            StatusMenuItem.QuotePolicy -> onQuotePolicy(row)

            StatusMenuItem.ReplyPolicy -> onReplyPolicy(row)

            StatusMenuItem.HideReply -> onHideReply(row)

            StatusMenuItem.DetachQuote -> onDetachQuote(row)

            StatusMenuItem.OpenInNewWindow -> navigation().newWindow?.invoke(row.statusId, null)

            else -> Unit
        }
    }
}

private val SHARED = setOf(
    StatusMenuItem.Share,
    StatusMenuItem.ShareImage,
    StatusMenuItem.CopyLink,
    StatusMenuItem.OpenInBrowser,
    StatusMenuItem.MuteConversation,
    StatusMenuItem.Pin,
    StatusMenuItem.Edit,
    StatusMenuItem.Redraft,
    StatusMenuItem.Delete,
    StatusMenuItem.FilterPost,
    StatusMenuItem.Report,
)

private val ALOHA_SOCIAL = setOf(
    StatusMenuItem.Archive,
    StatusMenuItem.Delivery,
    StatusMenuItem.TagPeople,
    StatusMenuItem.QuotePolicy,
    StatusMenuItem.ReplyPolicy,
    StatusMenuItem.HideReply,
    StatusMenuItem.DetachQuote,
    StatusMenuItem.ImportEvent,
)

/**
 * Opens [url] in a Custom Tab, the browser's view inside the app. Only web links open: a post can carry
 * any scheme, and one naming an app's own screen must not reach it from a tap.
 */
public fun openInBrowser(context: Context, url: String) {
    if (!isWeb(url)) return
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url.toUri())
    } catch (_: ActivityNotFoundException) {
        // no browser on the device: nothing can show the page
    }
}

/** A link card opens as its link would; a video's goes to an app that plays it, else a Custom Tab. */
public fun openCard(context: Context, card: Card, actions: StatusActions) {
    val url = card.url ?: return
    if (card.playable) openInApp(context, url) else actions.onLink(RichLinkTarget.Web(url))
}

/**
 * Hands [url] to an app of its own, such as YouTube's, where one is installed; a browser does not
 * count. Before Android 11 there is no asking for that, so it opens in a Custom Tab, as it does
 * where no app claims it.
 */
private fun openInApp(context: Context, url: String) {
    if (!isWeb(url)) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val app = Intent(Intent.ACTION_VIEW, url.toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
        try {
            context.startActivity(app)
            return
        } catch (_: ActivityNotFoundException) {
            // nothing but browsers: the Custom Tab, below
        }
    }
    openInBrowser(context, url)
}

private fun isWeb(url: String): Boolean = url.toUri().scheme?.lowercase() in setOf("http", "https")

/** Offers [url] to the apps that take a link; nothing for one that is not a web address. */
public fun shareLink(context: Context, url: String) {
    if (!isWeb(url)) return
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, null))
}

/** Puts [url] on the clipboard; nothing for one that is not a web address. */
public fun copyLink(context: Context, url: String) {
    if (!isWeb(url)) return
    context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(url, url))
}

/**
 * Asks before one's own post is deleted, since it cannot be undone: then [onDelete] deletes it, or,
 * for a redraft, [onRedraft] opens the composer that deletes it and writes it again. Either way the
 * dialog then goes, through [onDismiss].
 */
@Composable
public fun DeleteStatusDialog(
    request: DeleteRequest,
    onDelete: (statusId: String) -> Unit,
    onRedraft: (statusId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val redraft = request.redraft
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (redraft) R.string.status_redraft_title else R.string.status_delete_title))
        },
        text = {
            Text(stringResource(if (redraft) R.string.status_redraft_body else R.string.status_delete_body))
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                if (redraft) onRedraft(request.row.statusId) else onDelete(request.row.statusId)
            }) {
                Text(stringResource(if (redraft) R.string.status_redraft_confirm else R.string.status_delete_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.status_cancel)) } },
    )
}
