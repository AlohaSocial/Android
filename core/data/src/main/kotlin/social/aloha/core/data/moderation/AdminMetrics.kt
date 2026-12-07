// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.moderation

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.ServerActivity
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.AdminMetricsEndpoints

/** The server's activity for its administrator, as Mastodon's dashboard reads it. */
public class AdminMetrics @Inject constructor(private val clients: ClientFactory) {
    /**
     * The last [DAYS] days up to [now], the servers heard from and what the server runs on, and the
     * months since [COHORT_MONTHS] ago by who joined then; null when any of it could not be read.
     */
    public suspend fun activity(account: SignedInAccount, now: Instant): ServerActivity? = coroutineScope {
        val from = now.minus(Duration.ofDays(DAYS))
        val firstMonth = now.atZone(ZoneOffset.UTC).toLocalDate().withDayOfMonth(1)
            .minusMonths(COHORT_MONTHS - 1).atStartOfDay(ZoneOffset.UTC).toInstant()
        val measures = async { clients.answer(account, AdminMetricsEndpoints.measures(from, now)) }
        val dimensions = async { clients.answer(account, AdminMetricsEndpoints.dimensions(from, now)) }
        val cohorts = async { clients.answer(account, AdminMetricsEndpoints.retention(firstMonth, now)) }
        ServerActivity(
            (measures.await() as? Answer.Got)?.value ?: return@coroutineScope null,
            (dimensions.await() as? Answer.Got)?.value ?: return@coroutineScope null,
            (cohorts.await() as? Answer.Got)?.value ?: return@coroutineScope null,
        )
    }

    private companion object {
        const val DAYS = 30L
        const val COHORT_MONTHS = 6L
    }
}
