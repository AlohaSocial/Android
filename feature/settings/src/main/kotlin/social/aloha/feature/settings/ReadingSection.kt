// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import android.icu.text.NumberFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import social.aloha.core.datastore.ReadingPreferences
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.model.ReadingStyle
import social.aloha.core.model.WarningReveal
import social.aloha.core.ui.ChoiceRows
import social.aloha.core.ui.SettingsSection
import social.aloha.core.ui.SwitchRow

@HiltViewModel
internal class ReadingViewModel @Inject constructor(private val reading: ReadingPreferences) : ViewModel() {
    val style: StateFlow<ReadingStyle> =
        reading.style.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MILLIS), ReadingStyle())

    fun change(made: (ReadingStyle) -> ReadingStyle) {
        viewModelScope.launch { reading.setStyle(made(reading.style.first())) }
    }

    private companion object {
        const val STOP_MILLIS = 5_000L
    }
}

internal object ReadingSection : SettingsSection {
    override val key: String = "reading"
    override val order: Int = 60
    override val title: Int = R.string.reading_title
    override val icon: ImageVector = AlohaIcons.Feed
    override val searchTerms: List<Int> = listOf(
        R.string.reading_compact,
        R.string.reading_compact_summary,
        R.string.reading_serif,
        R.string.reading_relaxed,
        R.string.reading_lines,
        R.string.reading_rounded,
        R.string.reading_counts,
        R.string.reading_counts_summary,
        R.string.reading_absolute_times,
        R.string.reading_absolute_times_summary,
        R.string.reading_trends,
        R.string.reading_trends_summary,
        R.string.reading_boost_carousel,
        R.string.reading_boost_carousel_summary,
        R.string.reading_badge,
        R.string.reading_reduce_motion,
        R.string.reading_reduce_motion_summary,
        R.string.reading_collapse,
        R.string.reading_missing_alt,
        R.string.reading_previewless,
        R.string.reading_reveal_title,
        R.string.reading_reveal_never,
        R.string.reading_reveal_author,
        R.string.reading_reveal_everyone,
        R.string.reading_text_size,
        R.string.break_reminder_setting,
        R.string.break_reminder_setting_summary,
    )

    @Composable
    override fun Content() {
        val viewModel: ReadingViewModel = hiltViewModel()
        val style by viewModel.style.collectAsStateWithLifecycle()
        val numbersViewModel: NumbersSettingViewModel = hiltViewModel()
        val numbers by numbersViewModel.state.collectAsStateWithLifecycle()
        val breaks: BreakReminderSettingViewModel = hiltViewModel()
        val breakReminder by breaks.state.collectAsStateWithLifecycle()
        Column {
            ReadingContent(style, viewModel::change, numbers) { numbersViewModel.choose(it) }
            BreakReminderRows(breakReminder, breaks::choose)
        }
    }
}

/** How posts read, each a switch, as every timeline then shows them. */
@Composable
internal fun ReadingContent(
    style: ReadingStyle,
    onChange: ((ReadingStyle) -> ReadingStyle) -> Unit,
    numbers: NumbersState,
    onNumbers: (Boolean) -> Unit,
) {
    Column {
        SwitchRow(stringResource(R.string.reading_compact), style.compact, { on ->
            onChange { it.copy(compact = on) }
        }, stringResource(R.string.reading_compact_summary))
        TextSizeRow(style.textScale) { scale -> onChange { it.copy(textScale = scale) } }
        SwitchRow(stringResource(R.string.reading_serif), style.serif, { on -> onChange { it.copy(serif = on) } })
        SwitchRow(stringResource(R.string.reading_relaxed), style.relaxed, { on ->
            onChange { it.copy(relaxed = on) }
        })
        SwitchRow(stringResource(R.string.reading_lines), style.postLines, { on ->
            onChange { it.copy(postLines = on) }
        })
        SwitchRow(stringResource(R.string.reading_rounded), style.roundedAvatars, { on ->
            onChange { it.copy(roundedAvatars = on) }
        })
        NumbersRow(numbers, onNumbers)
        SwitchRow(stringResource(R.string.reading_absolute_times), style.absoluteTimes, { on ->
            onChange { it.copy(absoluteTimes = on) }
        }, stringResource(R.string.reading_absolute_times_summary))
        SwitchRow(stringResource(R.string.reading_trends), style.showTrends, { on ->
            onChange { it.copy(showTrends = on) }
        }, stringResource(R.string.reading_trends_summary))
        SwitchRow(stringResource(R.string.reading_boost_carousel), style.boostCarousel, { on ->
            onChange { it.copy(boostCarousel = on) }
        }, stringResource(R.string.reading_boost_carousel_summary))
        SwitchRow(stringResource(R.string.reading_badge), style.unreadBadge, { on ->
            onChange { it.copy(unreadBadge = on) }
        })
        SwitchRow(stringResource(R.string.reading_reduce_motion), style.reduceMotion, { on ->
            onChange { it.copy(reduceMotion = on) }
        }, stringResource(R.string.reading_reduce_motion_summary))
        SwitchRow(stringResource(R.string.reading_collapse), style.collapseLong, { on ->
            onChange { it.copy(collapseLong = on) }
        })
        SwitchRow(stringResource(R.string.reading_missing_alt), style.missingAltBadge, { on ->
            onChange { it.copy(missingAltBadge = on) }
        })
        SwitchRow(stringResource(R.string.reading_previewless), style.previewless, { on ->
            onChange { it.copy(previewless = on) }
        }, stringResource(R.string.reading_previewless_summary))
        ChoiceRows(
            stringResource(R.string.reading_reveal_title),
            listOf(
                WarningReveal.Never to stringResource(R.string.reading_reveal_never),
                WarningReveal.SameAuthor to stringResource(R.string.reading_reveal_author),
                WarningReveal.Everyone to stringResource(R.string.reading_reveal_everyone),
            ),
            style.revealWarnings,
        ) { reveal -> onChange { it.copy(revealWarnings = reveal) } }
    }
}

/** How large a post's text reads, in tenths from four fifths to half again, on top of the system's size. */
@Composable
private fun TextSizeRow(scale: Float, onScale: (Float) -> Unit) {
    // kept here while the thumb moves and saved once it is let go: every step saved would redraw the app
    var shown by remember(scale) { mutableFloatStateOf(scale) }
    val percent = NumberFormat.getPercentInstance().format(shown.toDouble())
    val range = ReadingStyle.MIN_TEXT_SCALE..ReadingStyle.MAX_TEXT_SCALE
    val slider = remember(range) { SliderState(steps = TEXT_SIZE_STEPS, trackRange = range) }.apply {
        value = shown
    }
    ListItem(
        supportingContent = {
            Slider(
                state = slider,
                onValueChange = { shown = (it * TENTHS).roundToInt() / TENTHS },
                onValueChangeFinished = { onScale(shown) },
                modifier = Modifier.semantics { stateDescription = percent },
            )
        },
    ) {
        Row {
            Text(stringResource(R.string.reading_text_size), Modifier.weight(1f))
            Text(percent)
        }
    }
}

private const val TENTHS = 10f
private const val TEXT_SIZE_STEPS = 6
