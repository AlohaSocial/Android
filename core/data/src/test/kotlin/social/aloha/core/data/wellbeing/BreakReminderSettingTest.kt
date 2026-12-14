// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.wellbeing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.datastore.AccountSettings
import social.aloha.core.datastore.AccountSettingsStore
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.SignedInAccount
import social.aloha.core.testing.InMemoryDataStore
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
class BreakReminderSettingTest {
    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val server = MockWebServer().apply { start() }
    private val settings = AccountSettingsStore(InMemoryDataStore(emptyMap<String, AccountSettings>()))
    private val setting = BreakReminderSetting(fixture.clients, settings)

    @After
    fun close() {
        fixture.close()
        server.close()
    }

    private suspend fun social(): SignedInAccount {
        val base = server.url("/")
        return fixture.signIn(base, ServerCapabilities.minimal(base.toString()).copy(softwareName = "nextcloud-social"))
    }

    private fun answer(code: Int, body: String) = server.enqueue(
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build(),
    )

    @Test
    fun `30 minutes until anyone chose`() = runBlocking {
        val reader = social()
        assertEquals(30, setting.minutes(reader.id).first())
    }

    @Test
    fun `Aloha Social keeps it for the person, read from the preferences and changed with PATCH`() = runBlocking {
        val reader = social()
        answer(200, """{"wellbeing:break_reminder_minutes":45}""")
        setting.refresh(reader)
        assertEquals(45, setting.minutes(reader.id).first())
        assertEquals("/api/v1/preferences", server.takeRequest().url.encodedPath)

        answer(200, """{"minutes":90}""")
        assertTrue(setting.choose(reader, 90))
        val sent = server.takeRequest()
        assertEquals("PATCH", sent.method)
        assertEquals("/api/v1/social/break_reminder", sent.url.encodedPath)
        assertEquals("""{"minutes":90}""", sent.body?.utf8())
        assertEquals(90, setting.minutes(reader.id).first())
    }

    @Test
    fun `a change the server refuses changes nothing`() = runBlocking {
        val reader = social()
        answer(200, """{"wellbeing:break_reminder_minutes":45}""")
        setting.refresh(reader)
        answer(422, """{"error":"minutes out of range"}""")
        assertFalse(setting.choose(reader, 15))
        assertEquals(45, setting.minutes(reader.id).first())
    }

    @Test
    fun `another server keeps nothing, so the device keeps it per account without asking`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        answer(200, """{"posting:default:visibility":"public"}""")
        setting.refresh(reader)
        val asked = server.requestCount
        assertTrue(setting.choose(reader, 0))
        assertEquals(0, setting.minutes(reader.id).first())
        assertEquals(asked, server.requestCount)
    }

    @Test
    fun `an Aloha Social without the setting answers 404, and the device keeps it`() = runBlocking {
        val reader = social()
        answer(200, "{}")
        answer(404, """{"error":"Not found"}""")
        setting.refresh(reader)
        assertEquals(
            "/api/v1/social/break_reminder",
            server.run {
                takeRequest()
                takeRequest()
            }.url.encodedPath,
        )
        val asked = server.requestCount
        assertTrue(setting.choose(reader, 60))
        assertEquals(60, setting.minutes(reader.id).first())
        assertEquals(asked, server.requestCount)
    }

    @Test
    fun `a change answered 404 before anything was read is kept on the device`() = runBlocking {
        val reader = social()
        answer(404, """{"error":"Not found"}""")
        assertTrue(setting.choose(reader, 120))
        assertEquals(120, setting.minutes(reader.id).first())
    }

    @Test
    fun `a preferences request that fails leaves what was known`() = runBlocking {
        val reader = social()
        settings.update(reader.id) { it.copy(breakReminderMinutes = 15) }
        answer(403, "{}")
        setting.refresh(reader)
        assertEquals(15, setting.minutes(reader.id).first())
    }
}
