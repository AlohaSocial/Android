// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.app.Application
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import social.aloha.core.data.server.ServerAbout
import social.aloha.core.datastore.IntelligenceChoices
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaTheme
import social.aloha.core.designsystem.ThemeMode
import social.aloha.core.designsystem.ThemeSettings
import social.aloha.core.intelligence.ModelAvailability
import social.aloha.core.model.AccentSource
import social.aloha.core.model.AccountStatistics
import social.aloha.core.model.AnnualArchetype
import social.aloha.core.model.AnnualHashtag
import social.aloha.core.model.AnnualMonth
import social.aloha.core.model.AnnualReport
import social.aloha.core.model.AnnualReportData
import social.aloha.core.model.Appearance
import social.aloha.core.model.AuthorizedApp
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.InstanceDocument
import social.aloha.core.model.InstanceRule
import social.aloha.core.model.MigrationListKind
import social.aloha.core.model.NamedCount
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.model.NumberMap
import social.aloha.core.model.PublicDomainBlock
import social.aloha.core.model.ReadingStyle
import social.aloha.core.model.SensitiveMediaPolicy
import social.aloha.core.model.SocialBackup
import social.aloha.core.model.StatisticsAccount
import social.aloha.core.model.StatisticsActivity
import social.aloha.core.model.StatisticsWindow
import social.aloha.core.model.VideoChannel
import social.aloha.core.model.WeeklyRecap
import social.aloha.core.sync.DraftSyncProblem
import social.aloha.core.sync.DraftSyncState
import social.aloha.core.testing.checkAccessibility

/** The settings list and a section at each width, each also run through the Accessibility Test Framework checks. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel7)
class SettingsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun zone() {
        // times show in the machine's zone, which would otherwise differ between machines
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.enableAccessibilityChecks()
        compose.setContent { AlohaTheme(ThemeSettings(mode = ThemeMode.Light)) { content() } }
        compose.onAllNodes(isRoot()).onLast().checkAccessibility()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun sections() = capture("settings-sections") {
        SettingsScreen(
            listOf(AccountsSection, AppearanceSection, MediaSection, AboutSection),
            onBack = {},
            onSection = {},
            destinations = listOf(
                SettingsDestination("filters", 250, R.string.settings_filters, AlohaIcons.Filtered) {
                },
            ),
        )
    }

    @Test
    @Config(fontScale = 2f)
    fun sectionsLargeFont() = capture("settings-sections-font200") {
        SettingsScreen(listOf(AboutSection), onBack = {}, onSection = {})
    }

    @Test
    fun about() = capture("settings-about") { SectionScreen(AboutSection, onBack = {}) }

    @Test
    fun accounts() = capture("settings-accounts") {
        AccountsContent(
            listOf(
                AccountEntry("1", "Alice", "@alice@cloud.example", null, active = true, needsReauth = false),
                AccountEntry("2", "Alice", "@alice@mastodon.example", null, active = false, needsReauth = true),
            ),
            onMove = { _, _ -> },
            onSignInAgain = {},
            onSignOut = {},
        )
    }

    @Test
    fun media() = capture("settings-media") {
        MediaContent(MediaState(SensitiveMediaPolicy.ShowAll, changeable = true, refused = true), MediaActions())
    }

    @Test
    fun mediaOnTheWebsite() = capture("settings-media-website") {
        MediaContent(
            MediaState(SensitiveMediaPolicy.Blur, changeable = false, autoplayOnMobileData = false),
            MediaActions(),
        )
    }

    @Test
    fun server() = capture("settings-server") {
        ServerContent(
            ServerState(
                "cloud.example",
                ServerAbout(
                    rules = listOf(InstanceRule("1", "Be kind")),
                    privacyPolicy = InstanceDocument("<p>We keep little.</p>"),
                    domainBlocks = listOf(PublicDomainBlock("spam.example")),
                ),
            ),
        )
    }

    @Test
    fun storage() = capture("settings-storage") { StorageContent(StorageState(bytes = 126_000_000), onClear = {}) }

    @Test
    fun reading() = capture("settings-reading") {
        val numbers = NumbersState(shown = false)
        ReadingContent(ReadingStyle(compact = true), onChange = {}, numbers = numbers, onNumbers = {})
    }

    /** A length set elsewhere joins the usual ones, and a refused change says so. */
    @Test
    fun breakReminder() = capture("settings-break-reminder") {
        BreakReminderRows(BreakReminderState(minutes = 20, failed = true), onChoose = {})
    }

    @Test
    fun sound() = capture("settings-sound") { SoundContent(ReadingStyle(), onChange = {}, onNotificationSounds = {}) }

    @Test
    fun intelligence() = capture("settings-intelligence") {
        val choices = IntelligenceChoices(altText = true, rewrite = true, pictureText = true)
        val waiting = IntelligenceUi(
            choices,
            pictures = true,
            text = true,
            model = ModelAvailability.NotReady,
            hasModel = true,
            modelName = "nano-v3",
        )
        IntelligenceContent(waiting, onChange = {})
    }

    @Test
    fun privacyWithIntelligence() = capture("settings-privacy-intelligence") {
        TextPage("Privacy", onClose = {}) { PrivacyStatement(NOTICE) }
    }

    private fun signedInApps(): List<AuthorizedApp> {
        val signedIn = Instant.parse("2026-09-29T10:00:00Z")
        return listOf(
            AuthorizedApp(
                "37",
                "Aloha Social",
                "https://aloha.social",
                createdAt = signedIn,
                lastUsedAt = signedIn,
                scopes = listOf("read", "write", "follow", "push"),
            ),
            AuthorizedApp("12", "Tusky", createdAt = signedIn, scopes = listOf("read", "write")),
        )
    }

    @Test
    fun authorizedApps() = capture("settings-authorized-apps") {
        AuthorizedAppsScreen(
            AuthorizedAppsUiState(PageStatus.Ready, signedInApps()),
            NoAppActions,
            onConnect = {},
            onBack = {},
        )
    }

    @Test
    fun authorizedAppsThroughTheToken() = capture("settings-authorized-apps-token") {
        AuthorizedAppsScreen(
            AuthorizedAppsUiState(PageStatus.Ready, signedInApps(), canRevoke = false),
            NoAppActions,
            onConnect = {},
            onBack = {},
        )
    }

    @Test
    fun lookingBack() = capture("settings-looking-back") {
        LookingBackScreen(
            LookingBackUiState(
                PageStatus.Ready,
                WeeklyRecap(enabled = true, thisWeek = 3, lastWeek = 1),
                listOf(
                    Memory("2", 1, "Sunrise paddle before work", 0),
                    Memory("1", 3, "", 2),
                ),
            ),
            NoLookingBackActions,
            onOpenPost = {},
            onConnect = {},
            onBack = {},
        )
    }

    @Test
    fun backup() = capture("settings-on-server-backup") { Backup(SocialBackup(enabled = true, daily = true)) }

    @Test
    @Config(fontScale = 2f)
    fun backupLargeFont() = capture("settings-on-server-backup-font200") {
        Backup(SocialBackup(lastError = "There is not enough space left in your Files.", running = true))
    }

    @Composable
    private fun Backup(backup: SocialBackup) = OnServerRows(
        OnServerState(
            social = true,
            backup = backup.copy(
                folder = "Aloha Social Backup",
                keep = 4,
                lastBackupAt = Instant.parse("2026-12-12T08:00:00Z"),
                nextBackupAt = Instant.parse("2026-12-14T08:00:00Z"),
            ),
        ),
        object : OnServerActions {
            override fun onDirectMessages(from: DirectMessagesFrom) = Unit

            override fun onHideAi(hide: Boolean) = Unit

            override fun onFilesComments(enabled: Boolean) = Unit

            override fun onDelivery(delivery: NotificationDelivery) = Unit

            override fun onBackup(enabled: Boolean) = Unit

            override fun onBackupDaily(daily: Boolean) = Unit

            override fun onRunBackup() = Unit
        },
    )

    @Test
    fun accountExport() = capture("settings-account-export") { AccountExport() }

    @Test
    @Config(fontScale = 2f)
    fun accountExportLargeFont() = capture("settings-account-export-font200") {
        AccountExport(working = ExportItem(MigrationListKind.Following))
    }

    @Composable
    private fun AccountExport(working: ExportItem? = null) = AccountExportScreen(
        AccountExportUiState(PageStatus.Ready, handle = "alice", working = working),
        NoExportActions,
        onSave = {},
        onConnect = {},
        onBack = {},
    )

    @Test
    fun channels() = capture("settings-channels") {
        ChannelsScreen(
            ChannelsUiState(
                PageStatus.Ready,
                listOf(
                    VideoChannel(
                        "1",
                        "alice_channel",
                        "Alice\u2019s videos",
                        "Waves, boards and the odd sunset.",
                        videosCount = 12,
                    ),
                    VideoChannel("2", "surf_lessons", "Surf lessons", videosCount = 0),
                ),
            ),
            NoChannelActions,
            onConnect = {},
            onBack = {},
        )
    }

    @Test
    fun statistics() = capture("settings-statistics") { Statistics() }

    @Test
    @Config(fontScale = 2f)
    fun statisticsLargeFont() = capture("settings-statistics-font200") { Statistics() }

    @Composable
    private fun Statistics() {
        val months = listOf("2026-05", "2026-06", "2026-07", "2026-08", "2026-09", "2026-10")
        fun series(vararg values: Int) = NumberMap(months.zip(values.map(Int::toDouble)).toMap())
        val state = StatisticsUiState(
            PageStatus.Ready,
            statistics = AccountStatistics(
                account = StatisticsAccount("alice", followers = 48, following = 31),
                window = StatisticsWindow(days = 90, counted = 19),
                posts = NumberMap(mapOf("total" to 19.0)),
                engagement = NumberMap(mapOf("likes" to 42.0, "boosts" to 11.0, "replies" to 9.0)),
                rates = NumberMap(mapOf("per_post" to 3.3, "per_follower" to 10.53, "silent" to 6.0)),
                visibility = NumberMap(mapOf("public" to 13.0, "unlisted" to 5.0, "followers" to 1.0)),
                byMonth = series(2, 0, 3, 5, 6, 3),
                activity = StatisticsActivity(
                    series(2, 0, 2, 4, 5, 2),
                    series(0, 0, 1, 1, 1, 1),
                    series(1, 0, 0, 2, 0, 1),
                ),
                hashtags = listOf(NamedCount("aloha", 6), NamedCount("surf", 4)),
                followerServers = listOf(NamedCount("mastodon.social", 21), NamedCount("bsky.social", 9)),
                starterPackJoins = 3,
                networksReached = listOf(NamedCount("Bluesky", 12)),
            ),
            handle = "alice",
        )
        Surface { LazyColumn { statisticsRows(state, NoStatisticsActions, onSave = {}, onConnect = {}) } }
    }

    @Test
    fun nextcloudPageNeedsConnection() = capture("settings-nextcloud-page-connect") {
        AuthorizedAppsScreen(
            AuthorizedAppsUiState(PageStatus.NeedsConnection),
            NoAppActions,
            onConnect = {},
            onBack = {},
        )
    }

    @Test
    fun year() = capture("settings-year") {
        val report = AnnualReport(
            2026,
            AnnualReportData(
                archetype = AnnualArchetype.Oracle,
                timeSeries = (1..12).map { AnnualMonth(it, statuses = if (it in 8..10) it * 2 else 0) },
                topHashtags = listOf(AnnualHashtag("aloha", 3), AnnualHashtag("surf", 1)),
            ),
        )
        YearScreen(
            YearState(
                loading = false,
                reports = listOf(report, AnnualReport(2025)),
                shown = 2026,
                posts = mapOf(2026 to listOf(TopPost(TopKind.Favourites, "s1", "Surf\u2019s up at dawn"))),
            ),
            onOpenPost = {},
            onYear = {},
            onRetry = {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = "+en-rXA")
    fun mediaPseudolocale() = capture("settings-media-en-xa") {
        MediaContent(MediaState(SensitiveMediaPolicy.Blur, changeable = true), MediaActions())
    }

    @Test
    fun appLock() = capture("settings-privacy-lock") {
        PrivacyContent(LockState(enabled = true, timeoutSeconds = 300), secure = true, onEnabled = {}, onTimeout = {})
    }

    @Test
    fun privacyWithoutScreenLock() = capture("settings-privacy-no-screen-lock") {
        PrivacyContent(LockState(), secure = false, onEnabled = {}, onTimeout = {})
    }

    @Test
    fun appearance() = capture("settings-appearance") {
        AppearanceContent(
            AppearanceState(Appearance(accent = AccentSource.Custom, black = true), serverColour = true),
            onChange = {},
        )
    }

    @Test
    @Config(fontScale = 2f)
    fun appearanceLargeFont() = capture("settings-appearance-font200") {
        AppearanceContent(AppearanceState(Appearance(accent = AccentSource.Custom)), onChange = {})
    }

    @Test
    fun privacy() = capture("settings-privacy") {
        TextPage("Privacy", onClose = {}) { PrivacyStatement(intelligence = null) }
    }

    @Test
    fun nextcloud() = capture("settings-nextcloud") {
        NextcloudRows(NextcloudUiState(available = true, phase = NextcloudPhase.TimedOut), {}, {}, {})
    }

    @Test
    fun nextcloudWaiting() = capture("settings-nextcloud-waiting") {
        NextcloudRows(NextcloudUiState(available = true, phase = NextcloudPhase.Waiting), {}, {}, {})
    }

    @Test
    @Config(fontScale = 2f)
    fun nextcloudConnectedLargeFont() = capture("settings-nextcloud-connected-font200") {
        NextcloudRows(NextcloudUiState(available = true, connected = true), {}, {}, {})
    }

    @Test
    fun nextcloudDraftsPartly() = capture("settings-nextcloud-drafts-partly") {
        val drafts = DraftSyncState(problem = DraftSyncProblem.Partly)
        NextcloudRows(NextcloudUiState(available = true, connected = true, drafts = drafts), {}, {}, {})
    }

    @Test
    fun deleteRefused() = capture("settings-delete-refused") {
        DeleteAccountRows(
            DeleteAccountUiState(
                mode = DeletionMode.InApp,
                handle = "@alice@cloud.example",
                refusal = DeletionRefusal.Server(
                    "type alice@cloud.example to confirm that this is the account to delete",
                ),
            ),
            {},
            {},
            {},
        )
    }

    @Test
    fun deleteOnTheWeb() = capture("settings-delete-web") {
        DeleteAccountRows(
            DeleteAccountUiState(mode = DeletionMode.OnTheWeb, webPage = "https://mastodon.social/settings/delete"),
            {},
            {},
            {},
        )
    }

    @Test
    @Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
    fun aboutWide() = capture("settings-about-wide") { SectionScreen(AboutSection, onBack = {}) }

    private companion object {
        // a build's own paragraph, as the generic build words it
        const val NOTICE = "Drafting alt text runs on this device with open software, only once you turn it on " +
            "and tap it: your photos are not sent anywhere, and the software reports to no one."
    }
}

private object NoAppActions : AuthorizedAppsActions {
    override fun onRevoke(id: String) = Unit

    override fun onRetry() = Unit

    override fun onRevokeFailureShown() = Unit
}

private object NoLookingBackActions : LookingBackActions {
    override fun onRecap(enabled: Boolean) = Unit

    override fun onRetry() = Unit

    override fun onChangeFailureShown() = Unit
}

private object NoExportActions : AccountExportActions {
    override fun onExport(item: ExportItem, uri: String) = Unit

    override fun onRetry() = Unit

    override fun onResultShown() = Unit
}

private object NoChannelActions : ChannelsActions {
    override fun onNew() = Unit

    override fun onEdit(channel: VideoChannel) = Unit

    override fun onDraft(draft: ChannelDraft) = Unit

    override fun onSave() = Unit

    override fun onCancel() = Unit

    override fun onRetry() = Unit
}

private object NoStatisticsActions : StatisticsActions {
    override fun onWindow(days: Int) = Unit

    override fun onCountAgain() = Unit

    override fun onExport(uri: String) = Unit

    override fun onRetry() = Unit

    override fun onResultShown() = Unit
}
