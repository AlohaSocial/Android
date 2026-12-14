// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Duration
import java.time.Instant

/**
 * What the break reminder keeps across launches: the time counted towards it so far, and when the app
 * was last in sight. [lastForeground] is null before the app was ever in sight.
 */
public data class BreakReminderRecord(val accumulatedSeconds: Long = 0, val lastForeground: Instant? = null)

/**
 * The time counted towards the break reminder. It counts while the app is in sight with an account
 * signed in ([foreground]) and nothing holds it ([hold]: the reminder is showing, or the server turned it
 * off), pauses while the app is away ([background]), and starts again from zero once the app comes back
 * after [BREAK] or more away in one go, also when the process ended in between. [restart] is the reader
 * dismissing the reminder: a fresh count, so the next one comes after another full limit.
 *
 * [now] is the wall clock, so the count survives the process; a clock turned back counts as no time.
 * Not thread-safe: one caller drives it.
 */
public class BreakReminderClock(private val now: () -> Instant, saved: BreakReminderRecord = BreakReminderRecord()) {
    private var accumulated: Duration = Duration.ofSeconds(saved.accumulatedSeconds.coerceAtLeast(0))
    private var lastSeen: Instant? = saved.lastForeground
    private var present = false
    private var held = false

    // counting since; null while away or held
    private var since: Instant? = null

    /** The app came into sight: after [BREAK] or more away the count starts from zero. */
    public fun foreground() {
        if (present) return
        val time = now()
        val last = lastSeen
        if (last != null && Duration.between(last, time) >= BREAK) accumulated = Duration.ZERO
        present = true
        if (!held) since = time
    }

    /** The app went out of sight. */
    public fun background() {
        if (!present) return
        fold()
        present = false
        lastSeen = now()
    }

    /** Stops counting while [on], without the app being away: the reminder is showing, or it is off. */
    public fun hold(on: Boolean) {
        if (held == on) return
        if (on) fold()
        held = on
        if (!on && present) since = now()
    }

    /** The reader dismissed the reminder: the count starts again from zero. */
    public fun restart() {
        accumulated = Duration.ZERO
        since = if (present && !held) now() else null
    }

    /** The time counted so far. */
    public fun elapsed(): Duration = accumulated + (since?.let { counted(it, now()) } ?: Duration.ZERO)

    /** Whether the reminder is due with a limit of [limitMinutes]; never where the limit turns it off. */
    public fun isDue(limitMinutes: Int): Boolean = untilDue(limitMinutes)?.isZero == true

    /** How long until the reminder is due, zero once it is; null where [limitMinutes] turns it off. */
    public fun untilDue(limitMinutes: Int): Duration? =
        limitOf(limitMinutes)?.minus(elapsed())?.coerceAtLeast(Duration.ZERO)

    /** What to keep for the next launch; while in sight, now is the last time the app was. */
    public fun record(): BreakReminderRecord = BreakReminderRecord(elapsed().seconds, if (present) now() else lastSeen)

    private fun fold() {
        since?.let { accumulated += counted(it, now()) }
        since = null
    }

    public companion object {
        /** The limit where the server names none, as Mastodon does: 30 minutes. */
        public const val DEFAULT_MINUTES: Int = 30

        /** Away this long in one go is a break, and the count starts again. */
        public val BREAK: Duration = Duration.ofMinutes(10)

        /** The limit [minutes] stands for: [DEFAULT_MINUTES] where absent, none where 0 or less. */
        public fun limitOf(minutes: Int?): Duration? =
            (minutes ?: DEFAULT_MINUTES).takeIf { it > 0 }?.let { Duration.ofMinutes(it.toLong()) }

        private fun counted(from: Instant, to: Instant): Duration =
            Duration.between(from, to).coerceAtLeast(Duration.ZERO)
    }
}
