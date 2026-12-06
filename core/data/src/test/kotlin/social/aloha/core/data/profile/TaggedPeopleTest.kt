// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.profile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.Answer
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
class TaggedPeopleTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fixture = SignedInFixture(context)
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/api/v1/statuses/5" -> MockResponse.Builder().code(200).body(STATUS)
                    .addHeader("content-type", "application/json").build()

                else -> MockResponse.Builder().code(500).body("{}").build()
            }
        }
        start()
    }
    private val tags = PhotoTags(fixture.clients, fixture.statuses)

    @After
    fun close() {
        fixture.close()
        server.close()
    }

    @Test
    fun `a post not stored here is asked of the server, and a failure is no empty list`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        val found = tags.taggedPeople(reader, "5")
        assertEquals(listOf("ana@cloud.example"), (found as Answer.Got).value.map { it.acct })
        assertTrue(tags.taggedPeople(reader, "6") is Answer.Missed)
    }

    private companion object {
        const val STATUS = """{"id":"5","created_at":"2026-09-28T10:00:00.000Z","visibility":"public",""" +
            """"account":{"id":"1","username":"alice","acct":"alice"},""" +
            """"tagged_people":[{"id":"7","acct":"ana@cloud.example","display_name":"Ana"}]}"""
    }
}
