// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.profile

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import social.aloha.core.data.timeline.Toggle
import social.aloha.core.model.MediaCollection
import social.aloha.core.navigation.AccountKey
import social.aloha.core.navigation.PeopleKind
import social.aloha.core.ui.DeleteRequest
import social.aloha.core.ui.DeleteStatusDialog
import social.aloha.core.ui.R as UiR
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.RoutedStatusActions
import social.aloha.core.ui.ShownLink
import social.aloha.core.ui.StatusRowUi
import social.aloha.core.ui.openInBrowser

/**
 * The profile [key] names, leading where [navigation] says; the reader's own profile adds the tabs
 * [ownTabs] draws, and the avatar plays the account's shorts through [stories].
 */
@Composable
public fun ProfileRoute(
    key: AccountKey,
    navigation: ProfileNavigation,
    modifier: Modifier = Modifier,
    ownTabs: OwnProfileTabs? = null,
    stories: StoriesPlayer? = null,
) {
    val viewModel = hiltViewModel<ProfileViewModel, ProfileViewModel.Factory>(key = key.toString()) { it.create(key) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ShownLink.Shows(state.header?.url)
    val context = LocalContext.current
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<DeleteRequest?>(null) }
    val colors = RichTextColors.fromTheme()
    val failed = stringResource(UiR.string.status_action_failed)
    val copied = stringResource(UiR.string.status_link_copied)
    val nav by rememberUpdatedState(navigation)

    LaunchedEffect(colors) { viewModel.onColors(colors) }
    val tagged by viewModel.taggedPosts.collectAsStateWithLifecycle()
    val untagged = stringResource(R.string.profile_tagged_removed)
    val untagFailed = stringResource(R.string.profile_tagged_remove_failed)
    LaunchedEffect(tagged.untagged) {
        tagged.untagged?.let { off ->
            snackbars.showSnackbar(if (off) untagged else untagFailed)
            viewModel.onUntagShown()
        }
    }
    LaunchedEffect(state.actionFailed) {
        if (state.actionFailed) {
            snackbars.showSnackbar(failed)
            viewModel.onActionFailureShown()
        }
    }

    val rowActions = remember(viewModel, context) {
        object : RoutedStatusActions(
            context,
            navigation = { nav },
            onCopied = { scope.launch { snackbars.showSnackbar(copied) } },
            onDeleteAsked = { deleting = it },
            hasCollections = { state.hasCollections },
        ) {
            override fun onBoost(row: StatusRowUi) = viewModel.onToggle(row.statusId, Toggle.Boost)

            override fun onFavourite(row: StatusRowUi) = viewModel.onToggle(row.statusId, Toggle.Favourite)

            override fun onBookmark(row: StatusRowUi) = viewModel.onToggle(row.statusId, Toggle.Bookmark)

            override fun onMute(row: StatusRowUi) = viewModel.onToggle(row.statusId, Toggle.MuteConversation)

            override fun onPin(row: StatusRowUi) = viewModel.onToggle(row.statusId, Toggle.Pin)

            override fun onVote(row: StatusRowUi, choices: List<Int>) = viewModel.onVote(row.statusId, choices)
        }
    }

    val screenActions = remember(viewModel, context) {
        object : ProfileScreenActions, ProfileActions by viewModel {
            override fun onBack() = nav.back()

            override fun onPeople(kind: PeopleKind) {
                val id = state.header?.author?.id ?: return
                nav.openPeople(id, kind)
            }

            override fun onFeaturedTag(name: String) {
                val author = state.header?.author
                if (author != null && state.featured?.byAccount == true) {
                    nav.openAccountTag(name, author.id, author.handle)
                } else {
                    nav.openTag(name)
                }
            }

            override fun onOpenInBrowser(url: String) = openInBrowser(context, url)

            override val windows: Boolean get() = nav.newWindow != null

            override fun onNewWindow() {
                state.header?.author?.id?.let { nav.newWindow?.invoke(null, it) }
            }

            override fun onCollection(collection: MediaCollection) =
                nav.openCollection(collection.id, collection.title, own = state.header?.isSelf == true)

            override fun onEditProfile() = nav.editProfile()

            override fun onReport() {
                val author = state.header?.author ?: return
                nav.report(author.id, author.handle, statusId = null)
            }
        }
    }
    // the reader's own profile shows what they just changed when they come back to it
    LifecycleResumeEffect(state.header?.isSelf) {
        if (state.header?.isSelf == true) viewModel.onRefresh()
        onPauseOrDispose {}
    }

    val searching by viewModel.searched.collectAsStateWithLifecycle()
    ProfileScreen(
        state,
        screenActions,
        rowActions,
        modifier,
        snackbars,
        search = PostSearch(searching, viewModel::onSearchPosts),
        ownTabs = ownTabs,
        tagged = TaggedPosts(tagged, viewModel::onMoreTagged, viewModel::onUntag),
        stories = stories,
    )

    deleting?.let { request ->
        DeleteStatusDialog(
            request,
            onDelete = viewModel::onDelete,
            onRedraft = { nav.editPost(it, redraft = true) },
            onDismiss = { deleting = null },
        )
    }
}
