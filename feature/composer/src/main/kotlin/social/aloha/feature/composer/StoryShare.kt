// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import social.aloha.core.data.Answer
import social.aloha.core.data.Trouble
import social.aloha.core.data.stories.Stories
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.Story
import social.aloha.core.sync.UploadState

/**
 * A post shared as a story instead, gone after a day: one picture or video with the text as its
 * caption, or the text alone drawn as a card. A picture or a card shows for as long as the writer
 * picks; a clip plays to its end. A story never waits in the outbox, since one sent late would be
 * mostly gone; without a network it fails like any other post. Stickers on a picture are drawn into it
 * before it goes, since the server keeps none.
 */
internal class StoryShare(
    private val stories: Stories,
    private val attachments: Attachments,
    private val cards: TextCards,
    private val preparation: MediaPreparation,
    chosen: Boolean,
) : StickerActions {
    private val choice = MutableStateFlow(chosen)
    private val length = MutableStateFlow(Story.DEFAULT_DURATION.toInt())
    private val placed = MutableStateFlow<List<StorySticker>>(emptyList())
    private var plain: Picked? = null
    private var baked: File? = null
    private var bakedWith: List<StorySticker> = emptyList()

    /** Whether the writer chose to share the post as a story. */
    val chosen: StateFlow<Boolean> = choice.asStateFlow()

    /** How long a picture or a card shows for, in seconds. */
    val seconds: StateFlow<Int> = length.asStateFlow()

    /** How long a picture or a card shows for and what is laid over the picture. */
    val look: Flow<StoryLook> = combine(length, placed, ::StoryLook)

    fun onStory(on: Boolean) {
        choice.value = on
    }

    fun onSeconds(seconds: Int) {
        length.value = seconds
    }

    override fun onSticker(text: String, emoji: Boolean) {
        StorySticker.of(text, emoji)?.let { sticker -> placed.update { it + sticker } }
    }

    override fun onMoveSticker(id: String, dx: Float, dy: Float) =
        placed.update { list -> list.map { if (it.id == id) it.moved(dx, dy) else it } }

    override fun onRemoveSticker(id: String) = placed.update { list -> list.filterNot { it.id == id } }

    /**
     * Shares what [state] holds, a card drawn from [text] first where it is one, with [text] as its
     * caption, which is also how a screen reader reads a card; [onShared] once it is out.
     */
    suspend fun share(
        account: SignedInAccount,
        state: ComposerUiState,
        text: String,
        onShared: () -> Unit,
    ): PostFailure? {
        val unready = readied(account, state, text)
        if (unready != null) return unready
        val medium = attachments.byPost.value.flatten().single()
        val seconds = if (medium.isVideo) CLIP_SECONDS else length.value
        val answer = stories.post(account, checkNotNull(medium.mediaId), text.trim().ifEmpty { null }, seconds)
        if (answer is Answer.Got) onShared()
        return (answer as? Answer.Missed)?.error?.let(::failureOf)
    }

    /** Draws the card or the stickers and sends the attachments' descriptions; why it could not, if it could not. */
    private suspend fun readied(account: SignedInAccount, state: ComposerUiState, text: String): PostFailure? = when {
        !cards.ready(state.cardFits, text) -> PostFailure.CardFailed
        else -> stick() ?: PostFailure.Unreached(Trouble.Offline).takeUnless { attachments.sync(account) }
    }

    /**
     * Draws the stickers into the story's picture, from the picture as it was before any were, and
     * waits for the server to have it; nothing at once where nothing changed since the last time.
     */
    private suspend fun stick(): PostFailure? {
        val medium = attachments.byPost.value.flatten().singleOrNull()
            ?.takeIf { it.filterable && it.id != cards.attachmentId }
        val current = medium?.file
        if (current != baked) {
            plain = current?.let { Picked(it, medium.fileName, medium.mimeType) }
            baked = current
            bakedWith = emptyList()
        }
        val wanted = placed.value.takeIf { medium != null }.orEmpty()
        return if (medium == null || wanted == bakedWith) null else bake(medium, wanted)
    }

    /**
     * Uploads [medium]'s plain picture with [wanted] drawn in, or as it was where none are: a picture
     * that cannot be drawn fails as the stickers, an upload as the server answered it.
     */
    private suspend fun bake(medium: Attachment, wanted: List<StorySticker>): PostFailure? {
        val base = checkNotNull(plain)
        val picked = if (wanted.isEmpty()) base else withContext(Dispatchers.IO) { preparation.stickered(base, wanted) }
        if (picked == null) return PostFailure.StickersFailed
        attachments.replace(medium.id, picked, keepFile = medium.file == base.file) { a -> a.copy(original = a.source) }
        baked = picked.file
        bakedWith = wanted
        return when (val upload = attachments.settled(medium.id)) {
            is UploadState.Done -> null
            is UploadState.Refused -> PostFailure.Refused(upload.message)
            else -> PostFailure.Unreached(Trouble.Offline)
        }
    }

    companion object {
        /** The longest a story shows for; the server clamps to it too. */
        private const val CLIP_SECONDS = 30

        /** The most a story's caption holds. */
        private const val CAPTION = 500

        /** How long a picture or a card may show for, to pick from; the server takes 3 to 30. */
        val LENGTHS: List<Int> = listOf(5, 10, 15)

        /**
         * Whether the post could be a story: one post, [alone] (new, with no poll or later time) and
         * with a short caption, holding either one picture or video, or nothing but its text drawn as a
         * [card].
         */
        fun fits(segments: List<String>, media: List<Attachment>, alone: Boolean, card: Boolean): Boolean {
            val shape = if (card) media.isEmpty() else media.singleOrNull()?.let { it.isPicture || it.isVideo } == true
            return alone && shape && segments.size == 1 && segments[0].length <= CAPTION
        }
    }
}
