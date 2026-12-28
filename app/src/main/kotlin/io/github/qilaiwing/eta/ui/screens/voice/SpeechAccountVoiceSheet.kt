package io.github.qilaiwing.eta.ui.screens.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.provider.AccountVoice
import io.github.qilaiwing.eta.data.provider.AccountVoiceCategory
import io.github.qilaiwing.eta.data.provider.SpeechModelCatalog
import io.github.qilaiwing.eta.ui.components.EtaChipTabItem
import io.github.qilaiwing.eta.ui.components.EtaChipTabRow
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.SettingsSearchField
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaTextButton
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun SpeechAccountVoiceSheet(store: SpeechSettingsStore) {
    val currentVoice = SpeechModelCatalog.voiceFor(store.settings, store.settings.tts)
    EtaBottomSheet(
        visible = store.showAccountVoiceSheet,
        title = stringResource(R.string.speech_account_voices_title),
        onDismissRequest = store::dismissAccountVoices,
        scrollableContent = false,
    ) {
        SpeechAccountVoiceSheetContent(
            voices = store.accountVoices,
            loading = store.accountVoicesLoading,
            error = store.accountVoicesError,
            selectedVoiceId = currentVoice,
            onRefresh = store::refreshAccountVoices,
            onSelect = { voice -> store.selectAccountVoice(voice.id) },
        )
    }
}

@Composable
private fun SpeechAccountVoiceSheetContent(
    voices: List<AccountVoice>,
    loading: Boolean,
    error: String?,
    selectedVoiceId: String,
    onRefresh: () -> Unit,
    onSelect: (AccountVoice) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<AccountVoiceCategory?>(null) }

    val availableCategories = remember(voices) {
        voices.mapTo(LinkedHashSet()) { it.category }.toList()
    }
    val activeCategory = selectedCategory?.takeIf { it in availableCategories }
    val filtered = remember(voices, query, activeCategory) {
        val needle = query.trim().lowercase()
        voices.filter { voice ->
            val matchesCategory = activeCategory == null || voice.category == activeCategory
            val matchesQuery = needle.isEmpty() ||
                voice.name.lowercase().contains(needle) ||
                voice.id.lowercase().contains(needle) ||
                voice.description.lowercase().contains(needle) ||
                voice.language.lowercase().contains(needle)
            matchesCategory && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EtaLoadingIndicator(size = 24.dp)
                }
            }
            error != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ListEmptyState(title = error, imageVector = EtaIcons.Error2)
                    EtaTextButton(
                        text = stringResource(R.string.speech_account_voices_retry),
                        primary = true,
                        onClick = onRefresh,
                    )
                }
            }
            voices.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ListEmptyState(
                        title = stringResource(R.string.speech_account_voices_empty),
                        imageVector = EtaIcons.Search,
                    )
                    EtaTextButton(
                        text = stringResource(R.string.speech_account_voices_refresh),
                        onClick = onRefresh,
                    )
                }
            }
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        SettingsSearchField(
                            label = stringResource(R.string.speech_account_voices_search_hint),
                            value = query,
                            onChange = { query = it },
                        )
                    }
                    EtaTextButton(
                        text = stringResource(R.string.speech_account_voices_refresh),
                        onClick = onRefresh,
                    )
                }
                if (availableCategories.size > 1) {
                    val categoryItems = buildList {
                        add(
                            EtaChipTabItem(
                                key = "__all__",
                                label = stringResource(R.string.speech_account_voice_cat_all),
                            ),
                        )
                        availableCategories.forEach { category ->
                            add(EtaChipTabItem(key = category.name, label = category.label()))
                        }
                    }
                    EtaChipTabRow(
                        items = categoryItems,
                        selectedKey = activeCategory?.name ?: "__all__",
                        onSelectedKeyChange = { key ->
                            selectedCategory = availableCategories.firstOrNull { it.name == key }
                        },
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ListEmptyState(
                            title = stringResource(R.string.speech_account_voices_no_match),
                            imageVector = EtaIcons.Search,
                        )
                    }
                } else {
                    LazyColumn(
                        overscrollEffect = rememberCouiOverscrollEffect(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                    ) {
                        items(filtered, key = { it.id }) { voice ->
                            val selected = voice.id == selectedVoiceId
                            val categoryTag = voice.category.label()
                            val summary = buildString {
                                append(categoryTag)
                                if (voice.language.isNotEmpty()) {
                                    append(" · ")
                                    append(voice.language)
                                }
                                if (voice.name != voice.id) {
                                    append(" · ")
                                    append(voice.id)
                                }
                                if (voice.description.isNotEmpty()) {
                                    append("\n")
                                    append(voice.description)
                                }
                            }
                            val colors = EtaTheme.colors
                            Item(
                                modifier = Modifier.fillMaxWidth(),
                                title = { EtaItemTitle(text = voice.name) },
                                summary = {
                                    EtaItemSummary(
                                        text = summary,
                                        color = colors.onSurfaceVariantSummary,
                                    )
                                },
                                trailing = {
                                    if (selected) {
                                        EtaIcon(
                                            modifier = Modifier.size(EtaIconSizes.ListAction),
                                            imageVector = EtaIcons.Ok,
                                            contentDescription = stringResource(R.string.speech_account_voice_selected),
                                            tint = colors.primary,
                                        )
                                    }
                                },
                                onClick = { onSelect(voice) },
                                dark = CouiTheme.isDark,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountVoiceCategory.label(): String = stringResource(
    when (this) {
        AccountVoiceCategory.CLONED -> R.string.speech_account_voice_cat_cloned
        AccountVoiceCategory.DESIGNED -> R.string.speech_account_voice_cat_designed
        AccountVoiceCategory.SYSTEM -> R.string.speech_account_voice_cat_system
        AccountVoiceCategory.OTHER -> R.string.speech_account_voice_cat_other
    },
)
