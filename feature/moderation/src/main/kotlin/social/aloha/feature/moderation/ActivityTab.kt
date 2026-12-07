// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.moderation

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.NumberFormat
import java.util.Date
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.AdminCohort
import social.aloha.core.model.AdminDimension
import social.aloha.core.model.AdminMeasure
import social.aloha.core.model.ServerActivity
import social.aloha.core.ui.readingColumn

@Composable
internal fun ActivityTab(readerId: String) {
    val viewModel = hiltViewModel<ActivityViewModel, ActivityViewModel.Factory>(key = "activity-$readerId") {
        it.create(readerId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Activity(state, viewModel::load)
}

/** The last month's numbers against the month before, the lists behind them, and who keeps posting. */
@Composable
internal fun Activity(state: ActivityState, onRetry: () -> Unit) {
    val activity = state.activity
    LazyColumn(Modifier.readingColumn().fillMaxSize()) {
        when {
            activity != null -> activity(activity)

            state.failed -> item {
                Note(stringResource(R.string.moderation_failed))
                Button(onClick = onRetry, modifier = Modifier.padding(horizontal = AlohaSpacing.l)) {
                    Text(stringResource(R.string.moderation_retry))
                }
            }

            else -> item { Loading() }
        }
    }
}

private fun LazyListScope.activity(activity: ServerActivity) {
    item { Heading(stringResource(R.string.moderation_activity_month)) }
    items(activity.measures.filter { measureName(it.key) != null }, key = { "measure-${it.key}" }) { Measure(it) }
    activity.dimensions.forEach { dimension ->
        val title = dimensionName(dimension.key) ?: return@forEach
        item(key = "heading-${dimension.key}") { Heading(stringResource(title)) }
        dimension(dimension)
    }
    item(key = "heading-cohorts") {
        Heading(stringResource(R.string.moderation_activity_retention))
        Note(stringResource(R.string.moderation_activity_retention_about))
    }
    if (activity.cohorts.isEmpty()) item { Note(stringResource(R.string.moderation_activity_none)) }
    items(activity.cohorts, key = { "cohort-${it.period}" }) { Cohort(it) }
}

private fun LazyListScope.dimension(dimension: AdminDimension) {
    if (dimension.entries.isEmpty()) item { Note(stringResource(R.string.moderation_activity_none)) }
    items(dimension.entries) { entry ->
        ListItem(trailingContent = { Text(entry.value) }) { Text(entry.label) }
    }
}

@Composable
private fun Measure(measure: AdminMeasure) {
    val format = remember { NumberFormat.getIntegerInstance() }
    val name = measureName(measure.key) ?: return
    val days = if (measure.key == ACTIVE) measure.daily.size.coerceAtLeast(1) else 1
    ListItem(
        supportingContent = {
            Text(stringResource(R.string.moderation_activity_before, format.format(measure.previousTotal / days)))
        },
        trailingContent = { Text(format.format(measure.total / days)) },
    ) { Text(stringResource(name)) }
}

@Composable
private fun Cohort(cohort: AdminCohort) {
    val month = remember(cohort.period) {
        DateFormat.getInstanceForSkeleton("MMMMyyyy")
            .apply { timeZone = TimeZone.GMT_ZONE }
            .format(Date.from(cohort.period))
    }
    val percent = remember { NumberFormat.getPercentInstance() }
    ListItem(supportingContent = { Text(cohort.rates.joinToString(" · ") { percent.format(it) }) }) { Text(month) }
}

/** Summed over the days, so a person counts once for each day they posted; shown as a day's average. */
private const val ACTIVE = "active_users"

private fun measureName(key: String): Int? = when (key) {
    ACTIVE -> R.string.moderation_activity_active
    "new_users" -> R.string.moderation_activity_new
    "interactions" -> R.string.moderation_activity_interactions
    "opened_reports" -> R.string.moderation_activity_reports_opened
    "resolved_reports" -> R.string.moderation_activity_reports_resolved
    else -> null
}

private fun dimensionName(key: String): Int? = when (key) {
    "servers" -> R.string.moderation_activity_servers
    "software_versions" -> R.string.moderation_activity_software
    else -> null
}
