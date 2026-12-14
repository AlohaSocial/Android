// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val lenient = Json { ignoreUnknownKeys = true }

class BreakReminderClockTest {
    private var now = Instant.parse("2026-12-14T09:00:00Z")

    private fun pass(minutes: Long) {
        now = now.plus(Duration.ofMinutes(minutes))
    }

    private fun clock(saved: BreakReminderRecord = BreakReminderRecord()) = BreakReminderClock({ now }, saved)

    @Test
    fun `time in sight counts towards the limit and is due once it is reached`() {
        val clock = clock()
        clock.foreground()
        pass(29)
        assertFalse(clock.isDue(30))
        assertEquals(Duration.ofMinutes(1), clock.untilDue(30))
        pass(1)
        assertTrue(clock.isDue(30))
        assertEquals(Duration.ZERO, clock.untilDue(30))
    }

    @Test
    fun `time away does not count, and a short absence keeps the count`() {
        val clock = clock()
        clock.foreground()
        pass(20)
        clock.background()
        pass(9)
        assertEquals(Duration.ofMinutes(20), clock.elapsed())
        clock.foreground()
        assertEquals(Duration.ofMinutes(20), clock.elapsed())
        pass(10)
        assertTrue(clock.isDue(30))
    }

    @Test
    fun `ten minutes away in one go start the count again`() {
        val clock = clock()
        clock.foreground()
        pass(25)
        clock.background()
        pass(10)
        clock.foreground()
        assertEquals(Duration.ZERO, clock.elapsed())
        pass(29)
        assertFalse(clock.isDue(30))
    }

    @Test
    fun `a limit of 0 or less turns the reminder off, and an absent one is 30 minutes`() {
        val clock = clock()
        clock.foreground()
        pass(24 * 60)
        assertFalse(clock.isDue(0))
        assertFalse(clock.isDue(-5))
        assertNull(clock.untilDue(0))
        assertNull(BreakReminderClock.limitOf(0))
        assertNull(BreakReminderClock.limitOf(-1))
        assertEquals(Duration.ofMinutes(30), BreakReminderClock.limitOf(null))
        assertEquals(Duration.ofMinutes(45), BreakReminderClock.limitOf(45))
    }

    @Test
    fun `capabilities stored before the limit existed, as from a Mastodon server, read as 30 minutes`() {
        val stored = """{"apiBase":"https://mastodon.example/","softwareName":"mastodon"}"""
        val capabilities = lenient.decodeFromString(ServerCapabilities.serializer(), stored)
        assertEquals(30, capabilities.breakReminderMinutes)
        assertEquals(30, InstanceDescription(domain = "mastodon.example").breakReminderMinutes)
    }

    @Test
    fun `dismissing starts a fresh count, so the next reminder comes after another full limit`() {
        val clock = clock()
        clock.foreground()
        pass(30)
        clock.hold(true)
        // held while it shows: reading it takes no time from the next stretch
        pass(3)
        assertEquals(Duration.ofMinutes(30), clock.elapsed())
        clock.restart()
        clock.hold(false)
        assertFalse(clock.isDue(30))
        pass(29)
        assertFalse(clock.isDue(30))
        pass(1)
        assertTrue(clock.isDue(30))
    }

    @Test
    fun `time held while the reminder shows is not a break, however long`() {
        val clock = clock()
        clock.foreground()
        pass(30)
        clock.hold(true)
        pass(15)
        clock.background()
        pass(2)
        clock.foreground()
        assertTrue(clock.isDue(30))
    }

    @Test
    fun `the count survives the process, and a break taken while it was gone still resets it`() {
        val first = clock()
        first.foreground()
        pass(20)
        first.background()
        val kept = first.record()
        assertEquals(BreakReminderRecord(20 * 60, now), kept)

        pass(5)
        val soon = clock(kept)
        soon.foreground()
        assertEquals(Duration.ofMinutes(20), soon.elapsed())
        pass(10)
        assertTrue(soon.isDue(30))

        pass(1)
        val later = clock(soon.record())
        pass(12)
        later.foreground()
        assertEquals(Duration.ZERO, later.elapsed())
    }

    @Test
    fun `a record taken in sight names now as the last time in sight`() {
        val clock = clock()
        clock.foreground()
        pass(7)
        assertEquals(BreakReminderRecord(7 * 60, now), clock.record())
    }

    @Test
    fun `a clock turned back counts no time rather than negative time`() {
        val clock = clock()
        clock.foreground()
        pass(10)
        now = now.minus(Duration.ofHours(1))
        assertEquals(Duration.ZERO, clock.elapsed())
    }
}
