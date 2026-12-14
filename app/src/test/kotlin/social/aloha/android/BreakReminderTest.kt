// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.datastore.preferences.core.emptyPreferences
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import social.aloha.core.datastore.BreakReminderPreferences
import social.aloha.core.testing.InMemoryDataStore

@OptIn(ExperimentalCoroutinesApi::class)
class BreakReminderTest {
    private val limit = MutableStateFlow<Int?>(30)
    private val locked = MutableStateFlow<Boolean?>(false)
    private val store = BreakReminderPreferences(InMemoryDataStore(emptyPreferences()))

    /** The wall clock as the test's virtual time, so nothing sleeps. */
    private fun TestScope.wallClock(): Clock = object : Clock() {
        override fun instant(): Instant = Instant.ofEpochMilli(testScheduler.currentTime)

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this
    }

    private fun TestScope.reminder(scope: CoroutineScope = backgroundScope): BreakReminder =
        BreakReminder(limit, locked, store, wallClock(), scope).also { runCurrent() }

    private fun TestScope.pass(minutes: Int) {
        advanceTimeBy(minutes.minutes)
        runCurrent()
    }

    @Test
    fun `due after the limit in sight, and dismissing starts a fresh count`() = runTest {
        val reminder = reminder()
        reminder.inSight(true)
        pass(29)
        assertNull(reminder.reminder.value)
        advanceTimeBy(1.minutes + 1.seconds)
        runCurrent()
        assertEquals(30, reminder.reminder.value)
        reminder.dismiss()
        runCurrent()
        assertNull(reminder.reminder.value)
        pass(29)
        assertNull(reminder.reminder.value)
        pass(2)
        assertEquals(30, reminder.reminder.value)
    }

    @Test
    fun `time away or locked does not count, and ten minutes away start again`() = runTest {
        val reminder = reminder()
        reminder.inSight(true)
        pass(20)
        reminder.inSight(false)
        pass(4)
        // back behind the lock: locked counts as away, together with the time before it
        reminder.inSight(true)
        locked.value = true
        pass(5)
        locked.value = false
        pass(9)
        assertNull(reminder.reminder.value)
        pass(2)
        assertEquals(30, reminder.reminder.value)
        // away while it shows: gone, and back after a break the count starts again
        reminder.inSight(false)
        runCurrent()
        assertNull(reminder.reminder.value)
        pass(10)
        reminder.inSight(true)
        pass(29)
        assertNull(reminder.reminder.value)
    }

    @Test
    fun `a limit of 0 never shows it, and turning it on applies at once`() = runTest {
        limit.value = 0
        val reminder = reminder()
        reminder.inSight(true)
        pass(120)
        assertNull(reminder.reminder.value)
        limit.value = 1
        pass(2)
        assertEquals(1, reminder.reminder.value)
    }

    @Test
    fun `a new limit applies at once, keeping the time counted`() = runTest {
        val reminder = reminder()
        reminder.inSight(true)
        pass(20)
        // lowered below the 20 minutes counted: shows at once
        limit.value = 15
        runCurrent()
        assertEquals(15, reminder.reminder.value)
        // off: gone
        limit.value = 0
        runCurrent()
        assertNull(reminder.reminder.value)
        // raised: the same 20 minutes count towards it
        limit.value = 45
        pass(24)
        assertNull(reminder.reminder.value)
        pass(2)
        assertEquals(45, reminder.reminder.value)
    }

    @Test
    fun `without an account nothing counts`() = runTest {
        limit.value = null
        val reminder = reminder()
        reminder.inSight(true)
        pass(60)
        assertNull(reminder.reminder.value)
    }

    @Test
    fun `a new process takes up the count it kept`() = runTest {
        val process = Job()
        val first = reminder(CoroutineScope(StandardTestDispatcher(testScheduler) + process))
        first.inSight(true)
        pass(25)
        first.inSight(false)
        runCurrent()
        process.cancel()
        pass(3)
        val second = reminder()
        second.inSight(true)
        pass(4)
        assertNull(second.reminder.value)
        pass(2)
        assertEquals(30, second.reminder.value)
    }
}
