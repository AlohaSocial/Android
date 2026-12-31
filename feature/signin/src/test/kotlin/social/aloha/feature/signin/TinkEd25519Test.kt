// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.HexFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.directory.DirectoryAnswer
import social.aloha.core.data.directory.SignedServerDirectory
import social.aloha.core.network.RateLimiter

@RunWith(RobolectricTestRunner::class)
class TinkEd25519Test {
    private val tink = TinkEd25519()

    /** Test 3 of RFC 8032, section 7.1. */
    @Test
    fun `the signature of RFC 8032 is accepted, and nothing near it`() {
        val key = hex("fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025")
        val message = hex("af82")
        val signature = hex(
            "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac" +
                "18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a",
        )
        assertTrue(tink.verifies(signature, message, key))
        assertFalse(tink.verifies(signature, hex("af83"), key))
        assertFalse(tink.verifies(signature.copyOf().also { it[0] = 0 }, message, key))
        assertFalse(tink.verifies(ByteArray(64), message, key))
        assertFalse(tink.verifies(signature, message, key.copyOf().also { it[0] = 0 }))
    }

    /** The app's own address, root key and library, over the lists the directory published on 31 December 2026. */
    @Test
    fun `the directory's lists verify as the app asks for them`() {
        assertEquals(DirectoryAnswer.Listed(emptyList(), asOf = null), load("live-keys.json", "live-servers.json"))
        assertEquals(DirectoryAnswer.Refused, load("keys.json", "servers.json"))
    }

    private fun load(keys: String, servers: String): DirectoryAnswer {
        val answers = mapOf(
            "https://directory.aloha.social/lists/v1/keys.json" to keys,
            "https://directory.aloha.social/lists/v1/servers.json" to servers,
        )
        val http = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val name = answers.getValue(chain.request().url.toString())
                val body = checkNotNull(javaClass.getResourceAsStream("/fixtures/directory/$name")).readBytes()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(body.toResponseBody()).build()
            },
        ).build()
        val clock = Clock.fixed(Instant.parse("2026-12-31T12:00:00Z"), ZoneOffset.UTC)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.noBackupFilesDir.resolve("directory").deleteRecursively()
        return runBlocking {
            SignedServerDirectory(context, http, RateLimiter(clock::millis), tink, clock, Dispatchers.IO).load()
        }
    }

    private fun hex(text: String): ByteArray = HexFormat.of().parseHex(text)
}
