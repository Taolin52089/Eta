package io.github.qilaiwing.eta.ui.screens.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.voice.audio.validateSpeechSettings
import io.github.qilaiwing.eta.data.model.AsrProvider
import io.github.qilaiwing.eta.data.model.SpeechSettings
import io.github.qilaiwing.eta.data.provider.SpeechModelCatalog
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.SettingsTextField
import io.github.qilaiwing.eta.ui.components.SpeechLifecycle
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.rememberSpeechPermission
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaTextButton
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun SpeechRecognitionScreen(onBack: () -> Unit, onOpenOss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SpeechSettingsStore(context, scope) }
    SpeechLifecycle { store.stop() }
    val settings = store.settings
    val capabilities = SpeechModelCatalog.asrCapabilities(settings.asr)
    val asrLabels = AsrProvider.entries.map { it.label() }
    val asrNoteRes = when (settings.asr) {
        AsrProvider.QWEN_REALTIME, AsrProvider.DOUBAO -> R.string.speech_asr_note_streaming
        AsrProvider.QWEN_FLASH -> R.string.speech_asr_note_flash
        AsrProvider.QWEN_FILE -> R.string.speech_asr_note_file
        AsrProvider.MIMO -> R.string.speech_asr_note_mimo
        AsrProvider.DEEPSEEK -> R.string.speech_asr_note_deepseek
        AsrProvider.OPENAI_COMPATIBLE -> R.string.speech_asr_note_openai
    }

    ScaffoldPage(
        title = stringResource(R.string.speech_recognition_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (!store.loaded) {
            item(key = "loading") { SpeechLoadingState(store.message) }
            return@ScaffoldPage
        }
        item(key = "recognition_enabled") {
            SpeechGroupCard {
                EtaSwitchItem(
                    title = stringResource(R.string.speech_recognition_enabled),
                    checked = settings.recognitionEnabled,
                    onCheckedChange = { store.edit(settings.copy(recognitionEnabled = it)) },
                )
            }
        }
        if (settings.recognitionEnabled) {
            item(key = "service") {
                Column {
                    SpeechGroupCard(title = stringResource(R.string.speech_group_service)) {
                        EtaDropdownPreference(
                            title = stringResource(R.string.speech_service_and_model),
                            items = asrLabels.map { label -> EtaDropdownItem(text = label) },
                            selectedIndex = settings.asr.ordinal,
                            onSelectedIndexChange = { index ->
                                AsrProvider.entries.getOrNull(index)?.let { store.edit(settings.copy(asr = it)) }
                            },
                        )
                        SpeechAsrModelRow(store)
                    }
                    SpeechNote(stringResource(asrNoteRes))
                }
            }
            item(key = "connection") {
                SpeechConnectionSection(store, synthesis = false)
            }
            if (capabilities.supportsQwenLanguage) {
                item(key = "language") {
                    SpeechGroupCard {
                        SpeechFieldColumn {
                            SettingsTextField(
                                label = stringResource(R.string.speech_language_hint),
                                value = settings.language,
                                onChange = { store.edit(settings.copy(language = it.trim())) },
                            )
                        }
                    }
                }
            }
            if (capabilities.supportsOpenAiLanguage) {
                item(key = "openai_language") {
                    SpeechGroupCard {
                        SpeechFieldColumn {
                            SettingsTextField(
                                label = stringResource(R.string.speech_language_hint),
                                value = settings.openaiAsr.language,
                                onChange = {
                                    store.edit(settings.copy(openaiAsr = settings.openaiAsr.copy(language = it.trim())))
                                },
                            )
                        }
                    }
                }
            }
            item(key = "result") {
                SpeechResultSection(store, streaming = capabilities.streaming)
            }
            if (capabilities.requiresOss) {
                item(key = "oss") {
                    SpeechGroupCard {
                        EtaNavItem(
                            title = stringResource(R.string.speech_oss_title),
                            summary = settings.oss.bucket.ifBlank { stringResource(R.string.speech_oss_configure) },
                            onClick = onOpenOss,
                        )
                    }
                }
            }
            item(key = "test") {
                SpeechRecognitionTestSection(store)
            }
        } else {
            item(key = "recognition_disabled_note") {
                SpeechNote(stringResource(R.string.speech_recognition_disabled_note))
            }
        }
        item(key = "save") {
            SpeechSaveBlock(store) {
                validateSpeechSettings(
                    store.settings,
                    store.credentials,
                    synthesis = false,
                    hasProviderDeepSeekKey = store.hasProviderDeepSeekKey,
                )
            }
        }
    }
}

@Composable
private fun SpeechResultSection(store: SpeechSettingsStore, streaming: Boolean) {
    val settings = store.settings
    val options = SpeechSettings.AUTO_SEND_SILENCE_OPTIONS
    val optionLabels = options.map { millis ->
        if (millis == 0) {
            stringResource(R.string.speech_auto_send_off)
        } else {
            stringResource(R.string.speech_auto_send_seconds, (millis / 1_000f).toString().removeSuffix(".0"))
        }
    }
    val selectedOptionIndex = options.indexOf(settings.autoSendSilenceMs)
        .takeIf { it >= 0 }
        ?: options.indexOf(SpeechSettings.DEFAULT_AUTO_SEND_SILENCE_MS)

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_group_result)) {
            if (streaming) {
                EtaDropdownPreference(
                    title = stringResource(R.string.speech_auto_send_title),
                    items = optionLabels.map { label -> EtaDropdownItem(text = label) },
                    selectedIndex = selectedOptionIndex,
                    onSelectedIndexChange = { index ->
                        options.getOrNull(index)?.let { store.edit(settings.copy(autoSendSilenceMs = it)) }
                    },
                )
            }
            EtaSwitchItem(
                title = stringResource(R.string.speech_refine_title),
                summary = stringResource(R.string.speech_refine_summary),
                checked = settings.refineTranscript,
                onCheckedChange = { store.edit(settings.copy(refineTranscript = it)) },
            )
        }
        if (streaming) SpeechNote(stringResource(R.string.speech_auto_send_note))
    }
}

@Composable
private fun SpeechRecognitionTestSection(store: SpeechSettingsStore) {
    val state by store.recognition.state.collectAsStateWithLifecycle()
    val request = rememberSpeechPermission { store.recognition.start(store.settings, store.credentials) }
    val summary = state.error
        ?: state.preview.take(200).ifBlank { state.progress }.ifBlank { null }
    val title = stringResource(if (state.active) R.string.speech_test_finish else R.string.speech_test_recognition)

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_test_recognition)) {
            val colors = EtaTheme.colors
            Item(
                modifier = Modifier.fillMaxWidth(),
                title = { EtaItemTitle(text = title) },
                summary = summary?.let { text ->
                    {
                        EtaItemSummary(
                            text = text,
                            color = if (state.error != null) StatusError else colors.onSurfaceVariantSummary,
                        )
                    }
                },
                trailing = {
                    if (state.active) {
                        EtaTextButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { store.recognition.cancel() },
                        )
                    }
                },
                enabled = !store.saving,
                onClick = { if (state.active) store.recognition.finish() else request() },
                dark = CouiTheme.isDark,
            )
        }
        SpeechNote(stringResource(R.string.speech_test_note))
    }
}
