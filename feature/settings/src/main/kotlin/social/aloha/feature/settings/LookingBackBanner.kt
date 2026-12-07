// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.temporal.IsoFields
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.nextcloud.NextcloudExtras
import social.aloha.core.datastore.HomeCardPreferences
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.WeeklyRecap

/** Home's looking-back cards for [readerId]: posts from this day in earlier years, and the weekly recap. */
@Immutable
internal data class HomeCards(val readerId: String? = null, val memories: Int = 0, val recap: WeeklyRecap? = null)

/**
 * Asks once for the active account's posts from this day and its recap, where the account reaches them,
 * leaving out a card the reader put away today, or this week for the recap.
 */
@HiltViewModel
internal class LookingBackBannerViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val extras: NextcloudExtras,
    private val preferences: HomeCardPreferences,
) : ViewModel() {
    private val state = MutableStateFlow(HomeCards())
    val cards: StateFlow<HomeCards> = state.asStateFlow()

    init {
        viewModelScope.launch {
            val account = accounts.activeAccount.filterNotNull().first()
            if (pageStatusOf(account) != null) return@launch
            val memoriesAway = preferences.dismissed(account.id, MEMORIES).first() == today()
            val recapAway = preferences.dismissed(account.id, RECAP).first() == thisWeek()
            val memories = async {
                if (memoriesAway) 0 else (extras.onThisDay(account) as? Answer.Got)?.value?.size ?: 0
            }
            val recap = if (recapAway) null else (extras.recap(account) as? Answer.Got)?.value?.takeIf { it.enabled }
            state.value = HomeCards(account.id, memories.await(), recap)
        }
    }

    fun onDismissMemories() = dismiss(MEMORIES, today()) { it.copy(memories = 0) }

    fun onDismissRecap() = dismiss(RECAP, thisWeek()) { it.copy(recap = null) }

    private fun dismiss(card: String, period: String, change: (HomeCards) -> HomeCards) {
        val readerId = state.value.readerId ?: return
        state.update(change)
        viewModelScope.launch { preferences.dismiss(readerId, card, period) }
    }

    private companion object {
        const val MEMORIES = "memories"
        const val RECAP = "recap"

        fun today(): String = LocalDate.now().toString()

        fun thisWeek(): String = LocalDate.now().let {
            "${it.get(IsoFields.WEEK_BASED_YEAR)}-W${it.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
        }
    }
}

/**
 * On Home, where the reader's server keeps them: a card for the posts from this day in earlier years and
 * one for the weekly recap, each opening Looking back through [onOpen], each put away for the day or week.
 */
@Composable
public fun LookingBackBanner(onOpen: (readerId: String) -> Unit, modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<LookingBackBannerViewModel>()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val readerId = cards.readerId ?: return
    if (cards.memories > 0) {
        HomeCard(
            AlohaIcons.OnThisDay,
            stringResource(R.string.looking_back_day),
            pluralStringResource(R.plurals.home_card_memories, cards.memories, cards.memories),
            stringResource(R.string.home_card_hide_today),
            onOpen = { onOpen(readerId) },
            onDismiss = viewModel::onDismissMemories,
            modifier = modifier,
        )
    }
    cards.recap?.let { recap ->
        val (headline, comparison) = recapText(recap)
        HomeCard(
            AlohaIcons.Statistics,
            headline,
            comparison,
            stringResource(R.string.home_card_hide_week),
            onOpen = { onOpen(readerId) },
            onDismiss = viewModel::onDismissRecap,
            modifier = modifier,
        )
    }
}

@Composable
private fun HomeCard(
    icon: ImageVector,
    title: String,
    text: String,
    hide: String,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    OutlinedCard(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs),
    ) {
        ListItem(
            leadingContent = { Icon(icon, contentDescription = null) },
            supportingContent = { Text(text) },
            trailingContent = { IconButton(onClick = onDismiss) { Icon(AlohaIcons.Close, hide) } },
        ) { Text(title) }
    }
}
