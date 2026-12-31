// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.OAuthCallbackInbox
import social.aloha.core.data.ServerFinder
import social.aloha.core.data.SignInCoordinator
import social.aloha.core.data.SignInProblem
import social.aloha.core.database.AccountsDatabase
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.datastore.TokenVault
import social.aloha.core.network.RateLimiter
import social.aloha.core.network.capabilities.CapabilityDetector
import social.aloha.core.network.oauth.OAuthClient
import social.aloha.core.network.oauth.OAuthIdentity
import social.aloha.core.network.probe.ServerProbe
import social.aloha.core.network.tls.ClientCertificateAliases
import social.aloha.core.network.tls.UserTrustStore
import social.aloha.core.testing.FakeSecretCipher
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.MockServerConfiguration
import social.aloha.core.testing.MockSocialServer

// the ViewModel's scope is the main dispatcher, which a JVM test replaces
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SignInViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mock = MockSocialServer(MockServerConfiguration.NextcloudWithoutRewrite).start()
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        AccountsDatabase::class.java,
    ).build()
    private val vault = TokenVault(InMemoryDataStore(ByteArray(0)), FakeSecretCipher(), Dispatchers.IO)
    private val accounts = AccountRepository(
        database.accountDao(),
        vault,
        AppPreferences(InMemoryDataStore(emptyPreferences())),
        Clock.systemUTC(),
        scope,
    )
    private val inbox = OAuthCallbackInbox()
    private lateinit var viewModel: SignInViewModel

    @Before
    fun create() {
        val http = OkHttpClient()
        val limiter = RateLimiter(nowMillis = Clock.systemUTC()::millis)
        viewModel = main.keep(
            SignInViewModel(
                finder = ServerFinder(
                    ServerProbe(http, limiter, Dispatchers.IO),
                    UserTrustStore(File.createTempFile("trust", ".p12").apply { delete() }),
                    ClientCertificateAliases(File.createTempFile("aliases", ".properties").apply { delete() }),
                    cleartextAllowed = true,
                    ioDispatcher = Dispatchers.IO,
                ),
                coordinator = SignInCoordinator(
                    accounts,
                    vault,
                    OAuthClient(http, limiter, Dispatchers.IO),
                    CapabilityDetector(http, limiter, Dispatchers.IO) { Instant.now() },
                    { OAuthIdentity.SCHEME_REDIRECT },
                    ClientFactory(http, limiter, Dispatchers.IO, accounts),
                ),
                inbox = inbox,
                savedState = SavedStateHandle(),
            ),
        )
    }

    @After
    fun close() {
        main.clear()
        scope.cancel()
        database.close()
        mock.close()
    }

    private suspend fun awaitStep(predicate: (SignInStep) -> Boolean): SignInStep =
        withTimeout(15.seconds) { viewModel.uiState.first { predicate(it.step) }.step }

    @Test
    fun `text that cannot be an address is marked invalid without a request`() {
        viewModel.onServerChange("not a host")
        viewModel.onContinue()
        assertEquals(SignInStep.EnterServerWith(AddressProblem.NotAnAddress), viewModel.uiState.value.step)
        assertEquals(0, mock.requests.size)
    }

    @Test
    fun `a found server shows its card, and the callback ends signed in`() = runBlocking<Unit> {
        viewModel.onServerChange(mock.origin.toString())
        viewModel.onContinue()
        val card = awaitStep { it is SignInStep.Instance } as SignInStep.Instance
        assertEquals("nextcloud.local", card.card.domain)
        assertTrue(card.card.isNextcloudSocial)
        assertNull(card.card.signUp)

        viewModel.onSignIn(newAccount = false)
        val url = withTimeout(15.seconds) { viewModel.pendingBrowserUrl.filterNotNull().first() }.toHttpUrl()
        viewModel.onBrowserOpened()
        assertEquals(SignInStep.WaitingForBrowser, awaitStep { it == SignInStep.WaitingForBrowser })

        // a stray callback leaves the wait as it was, and the page can still be opened again
        inbox.deliver("alohasocial://oauth-callback/?code=stolen&state=evil")
        withTimeout(15.seconds) { inbox.callback.first { it == null } }
        assertEquals(SignInStep.WaitingForBrowser, viewModel.uiState.value.step)
        viewModel.onOpenBrowserAgain()
        assertEquals(url.toString(), withTimeout(15.seconds) { viewModel.pendingBrowserUrl.filterNotNull().first() })
        viewModel.onBrowserOpened()

        inbox.deliver("alohasocial://oauth-callback/?code=c&state=${url.queryParameter("state")}")
        val account = withTimeout(15.seconds) { accounts.activeAccount.filterNotNull().first() }
        assertEquals(mock.origin.host, account.host)
        withTimeout(15.seconds) { inbox.callback.first { it == null } }
    }

    @Test
    fun `Create an account on Aloha Social opens its sign-up page continuing the sign-in, with the invite`() =
        runBlocking<Unit> {
            val signup = mock.origin.resolve("/index.php/apps/social/signup").toString()
            mock.pin(
                "GET",
                "/api/v2/instance",
                200,
                """{"domain":"nextcloud.local","registrations":""" +
                    """{"enabled":true,"approval_required":true,"url":"$signup"}}""",
            )
            viewModel.onInviteFound("https://${mock.origin.host}/apps/social/signup?invite=Tok123")
            viewModel.onServerChange(mock.origin.toString())
            viewModel.onContinue()
            val card = awaitStep { it is SignInStep.Instance } as SignInStep.Instance
            assertEquals(SignUp(signup, continuesSignIn = true, approvalRequired = true), card.card.signUp)

            viewModel.onSignIn(newAccount = true)
            val opened = withTimeout(15.seconds) { viewModel.pendingBrowserUrl.filterNotNull().first() }.toHttpUrl()
            viewModel.onBrowserOpened()
            assertEquals(SignInStep.WaitingForBrowser, awaitStep { it == SignInStep.WaitingForBrowser })
            assertEquals("/index.php/apps/social/signup", opened.encodedPath)
            assertEquals("Tok123", opened.queryParameter("invite"))
            val authorization = checkNotNull(opened.queryParameter("return"))
            viewModel.onOpenBrowserAgain()
            assertEquals(authorization, withTimeout(15.seconds) { viewModel.pendingBrowserUrl.filterNotNull().first() })
            viewModel.onBrowserOpened()

            val state = authorization.toHttpUrl().queryParameter("state")
            inbox.deliver("alohasocial://oauth-callback/?code=c&state=$state")
            val account = withTimeout(15.seconds) { accounts.activeAccount.filterNotNull().first() }
            assertEquals(mock.origin.host, account.host)
        }

    @Test
    fun `an account on a server picked from the directory leads straight to its sign-up page`() = runBlocking<Unit> {
        val signup = mock.origin.resolve("/index.php/apps/social/signup").toString()
        mock.pin(
            "GET",
            "/api/v2/instance",
            200,
            """{"domain":"nextcloud.local","registrations":{"enabled":true,"url":"$signup"}}""",
        )
        viewModel.createAccount(mock.origin.toString())
        val opened = withTimeout(15.seconds) { viewModel.pendingBrowserUrl.filterNotNull().first() }.toHttpUrl()
        assertEquals("/index.php/apps/social/signup", opened.encodedPath)
        awaitStep { it == SignInStep.WaitingForBrowser }
        assertTrue(viewModel.uiState.value.creatingAccount)
    }

    @Test
    fun `an account on a server that has closed since says so, and opens nothing`() = runBlocking<Unit> {
        mock.pin(
            "GET",
            "/api/v2/instance",
            200,
            """{"domain":"nextcloud.local","title":"Example","registrations":{"enabled":false}}""",
        )
        viewModel.createAccount(mock.origin.toString())
        val failed = awaitStep { it is SignInStep.Failed } as SignInStep.Failed
        assertEquals(SignInFailure.SignUpClosed("Example"), failed.failure)
        assertNull(viewModel.pendingBrowserUrl.value)
    }

    @Test
    fun `an account on a server from the directory is never created on another host`() = runBlocking<Unit> {
        mock.pin(
            "GET",
            "/api/v2/instance",
            200,
            """{"domain":"nextcloud.local","title":"Example",""" +
                """"registrations":{"enabled":true,"url":"https://elsewhere.example/signup"}}""",
        )
        viewModel.createAccount(mock.origin.toString())
        val failed = awaitStep { it is SignInStep.Failed } as SignInStep.Failed
        assertEquals(SignInFailure.SignUpClosed("Example"), failed.failure)
        assertNull(viewModel.pendingBrowserUrl.value)
    }

    @Test
    fun `a closed sign-up offers no account to create, even where it names a page`() = runBlocking<Unit> {
        val signup = mock.origin.resolve("/index.php/apps/social/signup").toString()
        mock.pin(
            "GET",
            "/api/v2/instance",
            200,
            """{"domain":"nextcloud.local","registrations":{"enabled":false,"url":"$signup"}}""",
        )
        viewModel.onServerChange(mock.origin.toString())
        viewModel.onContinue()
        val card = awaitStep { it is SignInStep.Instance } as SignInStep.Instance
        assertNull(card.card.signUp)
        viewModel.onSignIn(newAccount = true)
        assertNull(viewModel.pendingBrowserUrl.value)
        assertEquals(card, viewModel.uiState.value.step)
    }

    @Test
    fun `a server whose sign-up names no page offers no account to create`() = runBlocking<Unit> {
        MockSocialServer(MockServerConfiguration.Mastodon).start().use { mastodon ->
            viewModel.onServerChange(mastodon.origin.toString())
            viewModel.onContinue()
            val card = awaitStep { it is SignInStep.Instance } as SignInStep.Instance
            assertNull(card.card.signUp)
            viewModel.onSignIn(newAccount = true)
            assertNull(viewModel.pendingBrowserUrl.value)
            assertEquals(card, viewModel.uiState.value.step)
        }
    }

    @Test
    fun `a server nobody answers for says it could not be reached, without the administrator note`() =
        runBlocking<Unit> {
            viewModel.onServerChange("http://127.0.0.1:1/")
            viewModel.onContinue()
            val failed = awaitStep { it is SignInStep.Failed } as SignInStep.Failed
            assertEquals(SignInFailure.Problem(SignInProblem.Offline), failed.failure)
        }
}
