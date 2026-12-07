// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.Instant
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.data.compose.DraftMedia
import social.aloha.core.data.compose.DraftPoll
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.data.compose.DraftSegment
import social.aloha.core.data.compose.OutboxEntry
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.designsystem.ThemeMode
import social.aloha.core.designsystem.ThemeSettings
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.CustomEmoji
import social.aloha.core.model.GifEntry
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.OutboxState
import social.aloha.core.model.ReplyPolicy
import social.aloha.core.model.ScheduledStatus
import social.aloha.core.model.ScheduledStatusParams
import social.aloha.core.model.StatusEvent
import social.aloha.core.model.StatusPlace
import social.aloha.core.model.Visibility
import social.aloha.core.model.Writing
import social.aloha.core.sync.UploadState

/** The composer in its states, each also run through the Accessibility Test Framework checks. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ComposerScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun zone() {
        // scheduled times show in the machine's zone, which would otherwise differ between machines
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    private object NoActions : ComposerActions {
        override fun onClose() = Unit
        override fun onPost() = Unit
        override fun onText(index: Int, value: TextFieldValue) = Unit
        override fun onSpoiler(shown: Boolean, text: String) = Unit
        override fun onVisibility(visibility: Visibility) = Unit
        override fun onLanguage(language: String?) = Unit
        override fun onQuotePolicy(policy: QuotePolicy) = Unit
        override fun onSuggestion(suggestion: Suggestion) = Unit
        override fun onFindPeople(query: String) = Unit
        override fun onEmoji(emoji: CustomEmoji) = Unit
        override fun onAddSegment() = Unit
        override fun onRemoveSegment(index: Int) = Unit
        override fun onAuthor(id: String) = Unit
        override fun onLeaveOut(handle: String) = Unit
        override fun onResume(id: String) = Unit
        override fun onPickMedia() = Unit
        override fun onPickFiles() = Unit
        override fun onCapture(capture: Capture) = Unit

        override fun onGifs() = Unit

        override fun onNextcloudFile() = Unit

        override fun onPaste() = Unit

        override fun onPoll(poll: PollUi?) = Unit

        override fun onEvent(event: StatusEvent?) = Unit

        override fun onPickPlace() = Unit

        override fun onPlace(place: StatusPlace?) = Unit

        override fun onReplyPolicy(policy: ReplyPolicy) = Unit

        override fun onMarkAi() = Unit

        override fun onPickSchedule() = Unit

        override fun onSchedule(at: Instant?) = Unit

        override fun onDrafts() = Unit

        override fun onEditMedia(id: String) = Unit
        override fun onOrderMedia(ids: List<String>) = Unit
        override fun onRemoveMedia(id: String) = Unit
        override fun onRetryMedia(id: String) = Unit
        override fun onSensitive(sensitive: Boolean) = Unit
        override fun onCard(on: Boolean) = Unit
        override fun onStory(on: Boolean) = Unit
        override fun onStorySeconds(seconds: Int) = Unit
        override fun onSticker(text: String, emoji: Boolean) = Unit
        override fun onMoveSticker(id: String, dx: Float, dy: Float) = Unit
        override fun onRemoveSticker(id: String) = Unit
        override fun onCardBackground(index: Int) = Unit
    }

    private val alice = Author("a", "@alice@cloud.example", "Alice", null)

    private val fresh = ComposerUiState(
        ready = true,
        author = alice,
        authors = listOf(alice, Author("b", "@alice@mastodon.example", "Alice", null)),
        language = "en",
        remaining = listOf(4983),
        quotePolicies = QuotePolicy.entries,
    )

    private fun value(text: String) = TextFieldValue(text, TextRange(text.length))

    private fun capture(
        name: String,
        settings: ThemeSettings = ThemeSettings(mode = ThemeMode.Light),
        content: @Composable () -> Unit,
    ) {
        compose.enableAccessibilityChecks()
        compose.setContent { AlohaTheme(settings) { content() } }
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun writingSettings() = capture("composer-settings") {
        Surface {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                WritingContent(
                    warn = true,
                    onWarn = {},
                    writing = Writing(confirmBeforePosting = true, numberThreads = true, language = "de"),
                    languages = listOf("en", "de"),
                    onChange = {},
                )
            }
        }
    }

    @Composable
    private fun NewPost(settings: ComposerUiState = fresh) = ComposerScreen(
        settings,
        listOf(value("Aloha from the beach! #surf @bo")),
        spoiler = "",
        actions = NoActions,
    )

    @Composable
    private fun ReplyInThread() = ComposerScreen(
        fresh.copy(
            reply = ReplyContext("@bob@remote.example", "Who is up for a swim at sunrise?"),
            visibility = Visibility.Private,
            visibilities = listOf(Visibility.Private, Visibility.Direct),
            visibilityClamped = true,
            spoilerShown = true,
            remaining = listOf(120, -12),
            games = listOf(ComposerGames.Kind.Dice),
            completions = CompletionsUi(
                CompletionKind.Account,
                "bo",
                listOf(Suggestion("@bob@remote.example", "Bob · @bob@remote.example", null)),
            ),
        ),
        listOf(value("@bob@remote.example I'm in, /dice decides the time"), value("And bring a board @bo")),
        spoiler = "Early mornings",
        actions = NoActions,
    )

    @Test
    fun newPost() = capture("composer-new") { NewPost() }

    @Test
    fun `the post's text takes the keyboard as the composer opens, a thread's first post only`() {
        compose.setContent { AlohaTheme { ReplyInThread() } }
        compose.onNode(hasSetTextAction() and hasText("I'm in", substring = true)).assertIsFocused()
        compose.onNode(hasSetTextAction() and hasText("bring a board", substring = true)).assertIsNotFocused()
    }

    @Test
    fun newPostDark() = capture("composer-new-dark", ThemeSettings(mode = ThemeMode.Dark)) { NewPost() }

    @Test
    fun replyThread() = capture("composer-reply-thread") { ReplyInThread() }

    @Test
    fun overLimitWhileLooking() = capture("composer-over-limit") {
        ComposerScreen(
            fresh.copy(
                remaining = listOf(-6),
                overFrom = listOf(30),
                completions = CompletionsUi(CompletionKind.Account, "kai", loading = true),
            ),
            listOf(value("Paddling out at dawn, who’s in? @kai")),
            spoiler = "",
            actions = NoActions,
        )
    }

    @Test
    fun resume() = capture("composer-resume") {
        ComposerScreen(
            fresh.copy(resume = ResumeUi("d1", "Paddling out at dawn, who’s in? The swell looks")),
            listOf(value("")),
            spoiler = "",
            actions = NoActions,
        )
    }

    @Test
    fun `a thread goes on only from a post with something in it`() {
        var text by mutableStateOf(value(""))
        var state by mutableStateOf(fresh)
        compose.setContent {
            AlohaTheme { ComposerScreen(state, listOf(text), spoiler = "", actions = NoActions) }
        }
        compose.onNodeWithText("Add to thread").assertDoesNotExist()
        text = value("Aloha")
        compose.onNodeWithText("Add to thread").assertExists()
        // a picture with no words is something to go on from too
        text = value("")
        val picture = Attachment("beach", File("beach.jpg"), "beach.jpg", "image/jpeg", UploadState.Done("1", null))
        state = fresh.copy(attachments = listOf(listOf(picture)))
        compose.onNodeWithText("Add to thread").assertExists()
    }

    @Test
    fun `media an older edit left without ids cannot be described either, and the composer says so`() {
        val picture = Attachment("beach", File("beach.jpg"), "beach.jpg", "image/jpeg", UploadState.Done("", null))
        val damaged = fresh.copy(editing = true, attachments = listOf(listOf(picture)), mediaAsPosted = listOf(""))
        var state by mutableStateOf(damaged)
        compose.setContent { AlohaTheme { NewPost(state) } }
        val describable = SemanticsMatcher("describable") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label ==
                "Describe"
        }
        compose.onNodeWithText(
            "The photos and videos of this post, and their descriptions",
            substring = true,
        ).assertExists()
        compose.onNode(describable).assertDoesNotExist()
        // a server that keeps an edit's media still takes their descriptions
        state = damaged.copy(mediaAsPosted = listOf("1"), editsMedia = false)
        compose.onNodeWithText("Their descriptions can still be changed", substring = true).assertExists()
        compose.onNode(describable).assertExists()
    }

    @Test
    fun `a redraft that could not take some media over says so`() {
        compose.setContent { AlohaTheme { NewPost(fresh.copy(mediaLeftOut = true)) } }
        compose.onNodeWithText("couldn’t be taken over", substring = true).assertExists()
    }

    @Test
    fun attach() = captureAttach("composer-attach")

    @Test
    @Config(fontScale = 2f)
    fun attachLargeFont() = captureAttach("composer-attach-font200")

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureAttach(name: String) {
        compose.setContent {
            AlohaTheme(ThemeSettings(mode = ThemeMode.Light)) {
                NewPost(fresh.copy(gifLibrary = true, nextcloudFiles = true))
            }
        }
        compose.onNodeWithContentDescription("Attach").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun preview() = captureScreen("composer-preview") {
        PreviewSheet(
            fresh.copy(spoilerShown = true),
            listOf("Paddling out at dawn.\n\nWho’s in?"),
            spoiler = "Early mornings",
        ) {}
    }

    @Test
    fun postAtTheBottom() = capture("composer-post-bottom") {
        ComposerScreen(
            fresh.copy(postAtBottom = true),
            listOf(value("Paddling out at dawn")),
            spoiler = "",
            actions = NoActions,
        )
    }

    @Test
    fun nobodyFound() = capture("composer-find-people") {
        ComposerScreen(
            fresh.copy(completions = CompletionsUi(CompletionKind.Account, "kai")),
            listOf(value("Paddling out at dawn @kai")),
            spoiler = "",
            actions = NoActions,
        )
    }

    @Test
    @Config(fontScale = 2f)
    fun replyLargeFont() = capture("composer-reply-font200") { ReplyInThread() }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
    fun tablet() = capture("composer-tablet") { ReplyInThread() }

    @Test
    fun posting() = capture("composer-posting") { NewPost(fresh.copy(posting = true)) }

    @Test
    fun quote() = capture("composer-quote") {
        val excerpt = "Surf report: waist high and glassy, going out at seven."
        val quote = QuoteUi("q", "Bob", excerpt, "https://example.test/q", Visibility.Unlisted, own = false)
        NewPost(fresh.copy(quote = quote, quoteNotice = QuoteNotice.Unlisted))
    }

    @Test
    fun story() = capture("composer-story") {
        val picture = Attachment("beach", File("beach.jpg"), "beach.jpg", "image/jpeg", UploadState.Done("1", null))
        val stickers = listOf(
            StorySticker("1", "🔥", emoji = true, x = 0.3f, y = 0.3f),
            StorySticker("2", "Aloha", emoji = false, x = 0.6f, y = 0.7f),
        )
        val story = fresh.copy(attachments = listOf(listOf(picture)), storyFits = true, asStory = true)
        NewPost(story.copy(storySeconds = 10, stickers = stickers))
    }

    @Test
    fun altText() = captureScreen("composer-alt-text") {
        val picture = Attachment(
            "beach",
            File("beach.jpg"),
            "beach.jpg",
            "image/jpeg",
            UploadState.Done("1", null),
            description = "Surfers at sunrise",
        )
        MediaEditor(picture, video = null, drafts = null) { _, _, _ -> }
    }

    @Test
    fun `a mention chip leaves that person out`() {
        var left: String? = null
        val leaving = object : ComposerActions by NoActions {
            override fun onLeaveOut(handle: String) {
                left = handle
            }
        }
        compose.setContent {
            AlohaTheme {
                ComposerScreen(
                    fresh.copy(mentioned = listOf("@bob@remote.example", "@kai")),
                    listOf(value("@bob@remote.example @kai Count me in")),
                    spoiler = "",
                    actions = leaving,
                )
            }
        }
        compose.onNodeWithContentDescription("Leave out @kai").performClick()
        assertEquals("@kai", left)
    }

    @Test
    fun replyToSeveral() = capture("composer-reply-mentions") {
        ComposerScreen(
            fresh.copy(
                reply = ReplyContext("@bob@remote.example", "Who is up for a swim at sunrise?"),
                mentioned = listOf("@bob@remote.example", "@kai", "@leilani@surf.example"),
            ),
            listOf(value("@bob@remote.example @kai @leilani@surf.example Count me in")),
            spoiler = "",
            actions = NoActions,
        )
    }

    @Test
    fun card() = capture("composer-card") {
        val text = "Paddle out at sunrise, back for breakfast 🌅"
        val backgrounds = listOf(0xFF8E4A3A.toInt(), 0xFF00605A.toInt(), 0xFF3A3F9F.toInt())
        ComposerScreen(
            fresh.copy(
                cardFits = true,
                card = CardUi(
                    on = true,
                    background = 0,
                    backgrounds = backgrounds,
                    preview = CardRenderer.render(text, backgrounds.first(), 360).asImageBitmap(),
                ),
            ),
            listOf(value(text)),
            spoiler = "",
            actions = NoActions,
        )
    }

    // four tiles in the states a writer meets: described, undescribed, uploading and failed
    @Test
    fun media() = capture("composer-media") {
        fun tile(id: String, upload: UploadState, description: String = "") =
            Attachment(id, File("$id.jpg"), "$id.jpg", "image/jpeg", upload, description)
        NewPost(
            fresh.copy(
                attachments = listOf(
                    listOf(
                        tile("beach", UploadState.Done("1", null), "Surfers at sunrise on a wide beach"),
                        tile("board", UploadState.Done("2", null)),
                        tile("wave", UploadState.Sending(0.4f)),
                        tile("sunset", UploadState.Refused("error during upload")),
                    ),
                ),
                mediaSensitive = true,
            ),
        )
    }

    @Test
    fun gifs() = captureScreen("composer-gifs") {
        val gifs = (1..9).map { GifEntry("g$it", "Waves $it") }
        GifSheet(GifsUi("waves", gifs, attribution = "GIFs from the Nextcloud library"), {}, {}, {}, {})
    }

    // a scheduled post with a poll whose second choice runs over the limit
    @Test
    fun pollScheduled() = capture("composer-poll-scheduled") {
        NewPost(
            fresh.copy(
                poll = PollUi(options = listOf("North shore", "South shore, where the long waves roll in at dawn")),
                maxPollOptionCharacters = 25,
                pollDurations = PollUi.durations(300, 604_800),
                scheduledAt = Instant.parse("2030-06-01T07:30:00Z"),
            ),
        )
    }

    // an event with a title and a start, whose end comes before it
    @Test
    fun event() = capture("composer-event") {
        NewPost(
            fresh.copy(
                events = true,
                event = StatusEvent(
                    "Beach clean-up",
                    Instant.parse("2030-06-01T07:30:00Z"),
                    Instant.parse("2030-06-01T07:00:00Z"),
                    location = "North shore",
                ),
            ),
        )
    }

    // the scheduled posts as the Drafts tab of the writer's profile lists them, under their heading
    @Test
    fun scheduledPosts() = capture("scheduled-posts") {
        val params = ScheduledStatusParams(text = "Sunrise paddle out, who is in? Meet at the north end of the beach.")
        val state = ScheduledUiState(
            posts = listOf(
                ScheduledStatus("1", params, Instant.parse("2030-06-01T07:30:00Z")),
                ScheduledStatus(
                    "2",
                    ScheduledStatusParams(text = "Board swap this weekend", spoilerText = "Gear talk"),
                    Instant.parse("2030-06-02T18:00:00Z"),
                    mediaAttachments = listOf(
                        MediaAttachment("m", AttachmentKind.Image, "https://example.test/a.jpg"),
                    ),
                ),
            ),
            loading = false,
        )
        Surface(Modifier.fillMaxSize()) {
            LazyColumn { scheduledRows(state, onMove = {}, onDelete = {}, onRetry = {}) }
        }
    }

    // a draft of each kind, and a post in each state of the outbox, as the Drafts tab lists them
    @Test
    fun drafts() = capture("drafts") {
        Surface(Modifier.fillMaxSize()) { LazyColumn { draftRows(sampleDrafts(), DraftsActions({}, {}, {})) } }
    }

    private fun sampleDrafts(): List<OutboxEntry> {
        val at = Instant.parse("2030-06-01T07:30:00Z")
        return listOf(
            OutboxEntry(
                "1",
                "a",
                OutboxState.Draft,
                DraftPost(
                    segments = listOf(DraftSegment("Sunrise paddle out, who is in?"), DraftSegment("Bring a board")),
                    poll = DraftPoll(listOf("Yes", "No"), 3_600),
                ),
                at,
                null,
            ),
            OutboxEntry(
                "2",
                "a",
                OutboxState.Draft,
                DraftPost(
                    segments = listOf(DraftSegment("", listOf(DraftMedia("wave.jpg", "image/jpeg")))),
                    replyToId = "9",
                    spoiler = "Wipeout",
                ),
                at.minusSeconds(86_400),
                null,
            ),
            OutboxEntry("3", "a", OutboxState.Queued, DraftPost(listOf(DraftSegment("On the way"))), at, null),
            OutboxEntry(
                "4",
                "a",
                OutboxState.Failed,
                DraftPost(listOf(DraftSegment("Too long, way too long"))),
                at,
                "Text character limit of 500 exceeded",
            ),
            OutboxEntry("5", "a", OutboxState.Paused, DraftPost(listOf(DraftSegment("Later"))), at, null),
        )
    }

    @Test
    fun rewrite() = captureScreen("composer-rewrite") {
        val draft = "See teh waves at Waimea, @bob"
        val proposal = "Look at the waves at Waimea, @bob"
        val proposed = Rewrite.Proposed(0, draft, proposal, wordDiff(draft, proposal))
        RewriteSheet(proposed, onReplace = {}, onDismiss = {})
    }

    // a sheet is a window of its own, so the whole screen is captured
    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureScreen(name: String, content: @Composable () -> Unit) {
        compose.setContent { AlohaTheme(ThemeSettings(mode = ThemeMode.Light)) { content() } }
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/$name.png")
    }
}
