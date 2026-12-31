// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * A post and the conversation around it, as [readerId] (the app's id for the reading account) sees it;
 * with [history], the post's edits open over it.
 */
@Serializable
public data class ThreadKey(val readerId: String, val statusId: String, val history: Boolean = false) : NavKey

/**
 * A profile as [readerId] sees it: by the account's [id] on the reader's server, or by its handle where
 * only that is known (a mention the post did not declare) and the server has to look it up. The reader's
 * own profile opens on [open], one of the tabs only its owner has, where one is named.
 */
@Serializable
public data class AccountKey(
    val readerId: String,
    val id: String? = null,
    val acct: String? = null,
    val open: OwnProfilePlace? = null,
) : NavKey

/** Where in the tabs only the reader's own profile has it opens: Saved, on one of its lists, Drafts or Statistics. */
public enum class OwnProfilePlace { Favorites, Bookmarks, Drafts, Statistics }

/**
 * The public timeline of one hashtag, as [readerId] sees it; with [accountId], only that account's posts
 * with it, the account known as [handle].
 */
@Serializable
public data class TagKey(
    val readerId: String,
    val name: String,
    val accountId: String? = null,
    val handle: String? = null,
) : NavKey

/** Who or what a post reached, each a list of its own. */
public enum class StatusListKind { FavouritedBy, BoostedBy, Quotes, Reactions }

/** One of a post's [StatusListKind] lists, as [readerId] sees it. */
@Serializable
public data class StatusListKey(val readerId: String, val statusId: String, val kind: StatusListKind) : NavKey

/** Who follows an account, whom it follows, or whom the reader features on their own profile. */
public enum class PeopleKind { Followers, Following, Featured }

/** An account's followers, the accounts it follows, or the reader's featured ones, as [readerId] sees them. */
@Serializable
public data class PeopleKey(val readerId: String, val accountId: String, val kind: PeopleKind) : NavKey

/** The settings: its sections, each opened by [SettingsSectionKey]. */
@Serializable
public data object SettingsKey : NavKey

/** One settings section, by the key it registers under. */
@Serializable
public data class SettingsSectionKey(val section: String) : NavKey

/**
 * A new post written as [readerId]; an answer to [replyToId] on that account's server when given,
 * draft [draftId] carried on with, the reader's own post [editId] edited, or their post [redraftId]
 * deleted and written again. What another app shared starts a new post: [sharedText], and the
 * content addresses of [sharedMedia]. With [story] the post starts out as a story; with [direct], as a
 * direct message, [sharedText] then being whom it is for.
 */
@Serializable
public data class ComposerKey(
    val readerId: String,
    val replyToId: String? = null,
    val draftId: String? = null,
    val editId: String? = null,
    val redraftId: String? = null,
    val sharedText: String? = null,
    val sharedMedia: List<String> = emptyList(),
    val story: Boolean = false,
    val direct: Boolean = false,
    val quoteId: String? = null,
    /** The post a reply answers, by its address, for an account whose server knows it by another id. */
    val replyToUrl: String? = null,
    /** The camera the composer opens at once, for a tile or shortcut that starts with it. */
    val camera: ComposerCamera? = null,
) : NavKey

/** What the camera a composer opens at once takes: a picture, or a short video. */
@Serializable
public enum class ComposerCamera { Photo, Short }

/**
 * A report by [readerId] about account [accountId], known as [handle], from its post [statusId] when
 * it was opened from one.
 */
@Serializable
public data class ReportKey(
    val readerId: String,
    val accountId: String,
    val handle: String,
    val statusId: String? = null,
) : NavKey {
    /** An account on another server, whose moderators can be sent a copy. */
    val remote: Boolean get() = handle.removePrefix("@").contains('@')
}

/** The parts of Discover, in their order. */
@Serializable
public enum class DiscoverTab { People, Packs, Photos, Videos, Hashtags }

/**
 * Search, as [readerId], opened over another screen: people, hashtags and posts, from anywhere by their
 * address; [query] typed already. With [discover], Discover opened on that part instead, the field at rest.
 */
@Serializable
public data class SearchKey(val readerId: String, val query: String = "", val discover: DiscoverTab? = null) : NavKey

/** [readerId]'s lists. */
@Serializable
public data class ListsKey(val readerId: String) : NavKey

/** What arrived on [readerId]'s Home since it was last read, on one page. */
@Serializable
public data class CatchUpKey(val readerId: String) : NavKey

/** The feeds [readerId] pins to Home, to reorder, rename, remove and add to. */
@Serializable
public data class FeedsKey(val readerId: String) : NavKey

/** The timeline of [readerId]'s list [listId], called [title]. */
@Serializable
public data class ListKey(val readerId: String, val listId: String, val title: String) : NavKey

/** Who is in [readerId]'s list [listId], called [title]: added and removed here, unless a group's. */
@Serializable
public data class ListMembersKey(val readerId: String, val listId: String, val title: String) : NavKey

/** The hashtags [readerId] follows, and their tag groups. */
@Serializable
public data class HashtagsKey(val readerId: String) : NavKey

/** [readerId]'s tag group [name]: several hashtags read as one timeline. */
@Serializable
public data class TagGroupKey(val readerId: String, val name: String) : NavKey

/** [readerId]'s own profile, being edited. */
@Serializable
public data class EditProfileKey(val readerId: String) : NavKey

/** The drafts of [readerId] and the posts waiting to be sent: the Drafts tab of their own profile. */
@Serializable
public data class DraftsKey(val readerId: String) : NavKey

/** What decides which notifications [readerId]'s server holds back. */
@Serializable
public data class NotificationPolicyKey(val readerId: String) : NavKey

/** The senders whose notifications [readerId]'s server holds back, to let through or drop. */
@Serializable
public data class NotificationRequestsKey(val readerId: String) : NavKey

/** The collections of account [ownerId] as [readerId] sees them, or the reader's own without one. */
@Serializable
public data class CollectionsKey(val readerId: String, val ownerId: String? = null) : NavKey

/** One collection's posts, as [readerId] sees them; [own] collections can be changed. */
@Serializable
public data class CollectionKey(val readerId: String, val collectionId: String, val title: String, val own: Boolean) :
    NavKey

/** Picks which of [readerId]'s collections the reader's post [statusId] goes into. */
@Serializable
public data class AddToCollectionKey(val readerId: String, val statusId: String) : NavKey

/** Where [readerId]'s own post [statusId] was delivered, server by server. */
@Serializable
public data class DeliveryKey(val readerId: String, val statusId: String) : NavKey

/** The public posts tagged with the place [placeId], called [name], as [readerId] sees them. */
@Serializable
public data class PlaceKey(val readerId: String, val placeId: String, val name: String) : NavKey

/** Who [readerId] names in the pictures of their own post [statusId]. */
@Serializable
public data class TagPeopleKey(val readerId: String, val statusId: String) : NavKey

/** The posts that share the web address [url], titled [title], as [readerId] sees them. */
@Serializable
public data class LinkKey(val readerId: String, val url: String, val title: String) : NavKey

/** Who the people [readerId] follows follow. */
@Serializable
public data class FollowGraphKey(val readerId: String) : NavKey

/** Whom [readerId] starts a direct conversation with. */
@Serializable
public data class NewMessageKey(val readerId: String) : NavKey

/** The hashtags [readerId]'s Aloha Social server has learnt they care about. */
@Serializable
public data class InterestsKey(val readerId: String) : NavKey

/** What [readerId]'s server announces. */
@Serializable
public data class AnnouncementsKey(val readerId: String) : NavKey

/** [readerId]'s filters. */
@Serializable
public data class FiltersKey(val readerId: String) : NavKey

/** Puts the event of post [statusId] into [readerId]'s Nextcloud Calendar. */
@Serializable
public data class EventImportKey(val readerId: String, val statusId: String) : NavKey

/** One of [readerId]'s filters to put post [statusId] into. */
@Serializable
public data class FilterPostKey(val readerId: String, val statusId: String) : NavKey

/** Who asked to follow [readerId] and waits for an answer. */
@Serializable
public data class FollowRequestsKey(val readerId: String) : NavKey

/** Who [readerId] blocked and muted, and the servers they blocked. */
@Serializable
public data class BlockedKey(val readerId: String) : NavKey

/** The moderation console of [readerId]'s server, for a moderator. */
@Serializable
public data class ModerationKey(val readerId: String) : NavKey

/** [readerId]'s years in review. */
@Serializable
public data class YearKey(val readerId: String) : NavKey

/** [readerId]'s presence on Bluesky through their server's bridge. */
@Serializable
public data class BlueskyAccountKey(val readerId: String) : NavKey

/** The Bluesky feeds [readerId] keeps through their server's bridge. */
@Serializable
public data class BlueskyFeedsKey(val readerId: String) : NavKey

/** The shared Bluesky lists [readerId] mutes or blocks the accounts on. */
@Serializable
public data class ModerationListsKey(val readerId: String) : NavKey

/** One Bluesky feed or list by its `at://` [uri], read as a timeline under [title] as [readerId]. */
@Serializable
public data class BlueskyFeedKey(val readerId: String, val uri: String, val title: String) : NavKey

/** The apps signed in to [readerId]'s account, which the Nextcloud session lists and signs out. */
@Serializable
public data class AuthorizedAppsKey(val readerId: String) : NavKey

/** [readerId]'s own posts from this day in other years, and the weekly recap. */
@Serializable
public data class LookingBackKey(val readerId: String) : NavKey

/** [readerId]'s video channels, what a video belongs to on PeerTube. */
@Serializable
public data class ChannelsKey(val readerId: String) : NavKey

/** [readerId]'s account as an archive to keep or take elsewhere. */
@Serializable
public data class AccountExportKey(val readerId: String) : NavKey

/** Lists from another server being brought into [readerId]'s account. */
@Serializable
public data class AccountImportKey(val readerId: String) : NavKey

/** [readerId]'s account moving here from another server, or away from this one. */
@Serializable
public data class MoveAccountKey(val readerId: String) : NavKey

/** [readerId]'s filter [filterId] being changed, or a new one without. */
@Serializable
public data class FilterEditKey(val readerId: String, val filterId: String? = null) : NavKey

/** The watch page of post [statusId]'s video, as [readerId] sees it. */
@Serializable
public data class WatchKey(val readerId: String, val statusId: String) : NavKey

/** The media viewer on post [statusId]'s attachments from the [index]th, as [readerId] sees them. */
@Serializable
public data class MediaViewerKey(val readerId: String, val statusId: String, val index: Int)
