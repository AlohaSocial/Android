// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import java.io.File
import java.time.Clock
import java.time.Instant
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import social.aloha.core.data.ServerFinder
import social.aloha.core.data.directory.DirectoryAnswer
import social.aloha.core.data.directory.DirectoryServer
import social.aloha.core.data.directory.Joining
import social.aloha.core.data.directory.ServerDirectory
import social.aloha.core.network.RateLimiter
import social.aloha.core.network.probe.ServerProbe
import social.aloha.core.network.tls.ClientCertificateAliases
import social.aloha.core.network.tls.UserTrustStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.MockServerConfiguration
import social.aloha.core.testing.MockSocialServer

class DirectoryViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val mock = MockSocialServer(MockServerConfiguration.NextcloudWithoutRewrite).start()
    private val locale = Locale.getDefault()
    private val asked = CopyOnWriteArrayList<String>()
    private var answer: DirectoryAnswer = DirectoryAnswer.Listed(
        listOf(
            DirectoryServer("closed.example", "Closed", Joining.Closed),
            DirectoryServer(DOMAIN, "English", Joining.Open, languages = listOf("en")),
            DirectoryServer("german.example", "German", Joining.Open, languages = listOf("de"), bluesky = true),
        ),
        asOf = null,
    )
    private var loads = 0

    /** Every https address but `gone.example` is answered by the mock server. */
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        asked += url.toString()
        val target = if (url.host == "gone.example") "http://127.0.0.1:1/" else mock.origin.toString()
        val rewritten = target.trimEnd('/') + url.encodedPath
        chain.proceed(chain.request().newBuilder().url(rewritten).build())
    }.build()

    private val viewModel = main.keep(
        DirectoryViewModel(
            directory = object : ServerDirectory {
                override suspend fun load(): DirectoryAnswer = answer.also { loads++ }
            },
            finder = ServerFinder(
                ServerProbe(http, RateLimiter(nowMillis = Clock.systemUTC()::millis), Dispatchers.IO),
                UserTrustStore(File.createTempFile("trust", ".p12").apply { delete() }),
                ClientCertificateAliases(File.createTempFile("aliases", ".properties").apply { delete() }),
                cleartextAllowed = false,
                ioDispatcher = Dispatchers.IO,
            ),
        ),
    )

    @After
    fun close() {
        Locale.setDefault(locale)
        main.clear()
        mock.close()
    }

    private fun instance(registrations: String) =
        mock.pin("GET", "/api/v2/instance", 200, """{"domain":"$DOMAIN","registrations":$registrations}""")

    private fun choose(domain: String = DOMAIN): ServerCheck = runBlocking {
        viewModel.onChoose(domain)
        assertEquals(domain, viewModel.uiState.value.open)
        withTimeout(15.seconds) { viewModel.uiState.first { it.check != null && it.check != ServerCheck.Checking } }
            .let { checkNotNull(it.check) }
    }

    @Test
    fun `the list is asked for once the screen shows, and again only when it failed`() {
        assertEquals(0, loads)
        answer = DirectoryAnswer.Unreachable
        viewModel.onShown()
        assertEquals(DirectoryContent.Failed(offline = true), viewModel.uiState.value.content)
        answer = DirectoryAnswer.Refused
        viewModel.onTryAgain()
        assertEquals(DirectoryContent.Failed(offline = false), viewModel.uiState.value.content)
        answer = DirectoryAnswer.Listed(emptyList(), Instant.EPOCH)
        viewModel.onShown()
        assertEquals(DirectoryContent.Listed(emptyList(), Instant.EPOCH), viewModel.uiState.value.content)
        viewModel.onShown()
        assertEquals(3, loads)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `servers in the device's language come first, those to join before all others`() {
        Locale.setDefault(Locale.GERMANY)
        viewModel.onShown()
        val content = viewModel.uiState.value.content as DirectoryContent.Listed
        assertEquals(listOf("German", "English", "Closed"), content.servers.map { it.name })
        assertFalse(viewModel.uiState.value.blueskyOnly)
    }

    @Test
    fun `opening a server's details asks nobody`() {
        viewModel.onShown()
        viewModel.onToggle(DOMAIN)
        assertEquals(DOMAIN, viewModel.uiState.value.open)
        viewModel.onToggle(DOMAIN)
        assertNull(viewModel.uiState.value.open)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `a chosen server that still takes accounts offers its own sign-up page`() {
        instance("""{"enabled":true,"approval_required":true,"url":"https://$DOMAIN/signup"}""")
        val open = choose() as ServerCheck.Open
        assertEquals("https://$DOMAIN/signup", open.signUp?.page)
        assertTrue(open.signUp?.approvalRequired == true)
        assertNotNull(viewModel.chosen)
        assertTrue(asked.any { it == "https://$DOMAIN/api/v2/instance" })
        viewModel.onToggle("german.example")
        assertNull(viewModel.chosen)
        assertNull(viewModel.uiState.value.check)
    }

    @Test
    fun `a sign-up page elsewhere is not offered`() {
        instance("""{"enabled":true,"url":"https://elsewhere.example/signup"}""")
        assertEquals(ServerCheck.Open(signUp = null), choose())
    }

    @Test
    fun `a chosen server that is full by now says so, and nothing goes on with it`() {
        instance("""{"enabled":false,"url":"https://$DOMAIN/signup"}""")
        assertEquals(ServerCheck.Closed, choose())
        assertNull(viewModel.chosen)
    }

    @Test
    fun `a server that does not answer is told apart from a full one`() {
        assertEquals(ServerCheck.NoAnswer, choose("gone.example"))
    }

    @Test
    fun `opening another server drops the question to the one before`() {
        instance("""{"enabled":true,"url":"https://$DOMAIN/signup"}""")
        viewModel.onChoose(DOMAIN)
        viewModel.onToggle("german.example")
        assertEquals("german.example", viewModel.uiState.value.open)
        assertNull(viewModel.uiState.value.check)
        assertNull(viewModel.chosen)
    }

    @Test
    fun `a sign-up page counts only over https on the server's own host`() {
        fun page(url: String) = SignUp(url, continuesSignIn = true, approvalRequired = false).isAt(DOMAIN)
        assertTrue(page("https://$DOMAIN/apps/social/signup"))
        assertFalse(page("http://$DOMAIN/signup"))
        assertFalse(page("https://join.$DOMAIN/signup"))
        assertFalse(page("https://$DOMAIN@elsewhere.example/signup"))
    }
}

private const val DOMAIN = "cloud.example"
