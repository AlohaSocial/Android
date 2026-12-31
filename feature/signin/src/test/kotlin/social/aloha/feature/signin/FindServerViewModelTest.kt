// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Clock
import java.time.Instant
import java.util.Base64
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.ServerFinder
import social.aloha.core.model.DirectoryServer
import social.aloha.core.network.HttpExchange
import social.aloha.core.network.RateLimiter
import social.aloha.core.network.directory.ServerDirectory
import social.aloha.core.network.probe.ServerProbe
import social.aloha.core.network.tls.ClientCertificateAliases
import social.aloha.core.network.tls.UserTrustStore
import social.aloha.core.testing.MainDispatcherRule
import social.aloha.core.testing.MockServerConfiguration
import social.aloha.core.testing.MockSocialServer

@RunWith(RobolectricTestRunner::class)
class FindServerViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val pair = KeyPairGenerator.getInstance("Ed25519", "SunEC").generateKeyPair()
    private val key = pair.public.encoded.let { base64(it.copyOfRange(it.size - 32, it.size)) }
    private var answering = true
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                !answering -> MockResponse.Builder().code(503).build()

                request.url.encodedPath.endsWith("/keys.json") -> signed("keys", """"keys":[${signer()}]""")

                else -> signed(
                    "servers",
                    """"entries":[${entry("open.example", "open")},${entry("shut.example", "closed")}]""",
                )
            }
        }
        start()
    }
    private val mock = MockSocialServer(MockServerConfiguration.NextcloudWithoutRewrite).start()
    private lateinit var viewModel: FindServerViewModel

    @Before
    fun create() {
        val http = OkHttpClient()
        val limiter = RateLimiter(nowMillis = Clock.systemUTC()::millis)
        viewModel = main.keep(
            FindServerViewModel(
                ServerDirectory(
                    HttpExchange(http, limiter, Dispatchers.IO),
                    File.createTempFile("directory", ".json").apply { delete() },
                    Clock.systemUTC(),
                    Dispatchers.IO,
                    web.url("/lists/v1/"),
                    mapOf("root" to key),
                ),
                ServerFinder(
                    ServerProbe(http, limiter, Dispatchers.IO),
                    UserTrustStore(File.createTempFile("trust", ".p12").apply { delete() }),
                    ClientCertificateAliases(File.createTempFile("aliases", ".properties").apply { delete() }),
                    cleartextAllowed = true,
                    ioDispatcher = Dispatchers.IO,
                ),
            ),
        )
    }

    @After
    fun close() {
        main.clear()
        mock.close()
        web.close()
    }

    private suspend fun <T : Any> await(pick: (FindServerUiState) -> T?): T =
        withTimeout(15.seconds) { viewModel.uiState.mapNotNull(pick).first() }

    @Test
    fun `the servers with free accounts are listed, and asked for once`() = runBlocking {
        viewModel.onShown()
        val list = await { it.list as? ServerList.Loaded }
        assertEquals(listOf("open.example"), list.servers.map { it.domain })
        val asked = web.requestCount
        viewModel.onShown()
        assertEquals(asked, web.requestCount)
    }

    @Test
    fun `a directory that does not answer can be asked again`() = runBlocking {
        answering = false
        viewModel.onShown()
        await { it.list as? ServerList.Failed }
        answering = true
        viewModel.onTryAgain()
        assertEquals(1, await { it.list as? ServerList.Loaded }.servers.size)
    }

    @Test
    fun `an opened server is asked for its contact, its rules and whether it is open`() = runBlocking {
        mock.pin(
            "GET",
            "/api/v2/instance",
            200,
            """{"domain":"nextcloud.local","contact":{"email":"help@nextcloud.local"},""" +
                """"rules":[{"id":"1","text":"Be kind."}],"registrations":{"enabled":false}}""",
        )
        viewModel.onOpen(DirectoryServer(mock.origin.toString()))
        assertEquals(
            ServerAnswer.Answered("help@nextcloud.local", listOf("Be kind."), open = false),
            await { it.opened?.answer as? ServerAnswer.Answered },
        )
        viewModel.onClose()
        assertNull(viewModel.uiState.value.opened)
    }

    @Test
    fun `an opened server is open only with a sign-up page of its own`() = runBlocking {
        suspend fun open(page: String): Boolean {
            val registrations = """{"enabled":true,"url":"$page"}"""
            val body = """{"domain":"nextcloud.local","registrations":$registrations}"""
            mock.pin("GET", "/api/v2/instance", 200, body)
            viewModel.onOpen(DirectoryServer(mock.origin.toString()))
            return await { it.opened?.answer as? ServerAnswer.Answered }.open
        }
        assertTrue(open(mock.origin.resolve("/signup").toString()))
        assertFalse(open("https://elsewhere.example/signup"))
    }

    @Test
    fun `an opened server that does not answer says so`() = runBlocking {
        viewModel.onOpen(DirectoryServer("http://127.0.0.1:1/"))
        assertEquals(ServerAnswer.Silent, await { it.opened?.answer as? ServerAnswer.Silent })
    }

    private fun signer() = """{"kid":"root","alg":"Ed25519","public_key":"$key","status":"active"}"""

    private fun entry(domain: String, signUp: String) =
        """{"domain":"$domain","name":"$domain","signup":{"state":"$signUp"}}"""

    /** One of the directory's files, signed with this test's key. */
    private fun signed(list: String, content: String): MockResponse {
        val payload = """{"list":"$list","version":1,"serial":1,"issued_at":"${Instant.now()}",$content}"""
            .toByteArray()
        val signature = Signature.getInstance("Ed25519", "SunEC").run {
            initSign(pair.private)
            update(payload)
            sign()
        }
        val envelope = """{"payload":"${base64(payload)}","signatures":""" +
            """[{"kid":"root","alg":"Ed25519","sig":"${base64(signature)}"}]}"""
        return MockResponse.Builder().body(envelope).build()
    }

    private companion object {
        fun base64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
