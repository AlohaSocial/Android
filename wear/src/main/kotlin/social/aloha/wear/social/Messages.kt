// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.wear.social

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.transformedHeight
import social.aloha.wear.Heading
import social.aloha.wear.R

@Composable
fun MessagesRoute(onPost: (String) -> Unit, viewModel: MessagesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MessagesScreen(state, onPost, viewModel::reload)
}

/** The direct conversations, an unread one in bold and said to be unread; a tap opens its newest message. */
@Composable
internal fun MessagesScreen(state: Rows<WatchConversation>, onPost: (String) -> Unit, onRetry: () -> Unit) =
    Screen { spec ->
        item { Heading(spec, stringResource(R.string.wear_messages)) }
        rows(state, spec, onRetry) { conversation ->
            val unread = stringResource(R.string.wear_conversation_unread)
            TitleCard(
                onClick = { conversation.post?.let { onPost(it.id) } },
                enabled = conversation.post != null,
                title = {
                    Text(
                        conversation.who,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (conversation.unread) FontWeight.Bold else null,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, spec)
                    .semantics { if (conversation.unread) stateDescription = unread },
                transformation = SurfaceTransformation(spec),
            ) {
                conversation.post?.let { Text(it.shownText(), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
