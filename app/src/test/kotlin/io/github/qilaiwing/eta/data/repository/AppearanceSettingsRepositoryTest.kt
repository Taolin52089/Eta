package io.github.qilaiwing.eta.data.repository

import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
class AppearanceSettingsRepositoryTest {
    @Test
    fun appearanceRoundTripPreservesExistingSettingsFields() = runBlocking {
        val before = SettingsDataStore.settings()
        val providerId = "provider-${UUID.randomUUID()}"
        val modelId = "model-${UUID.randomUUID()}"
        val appearance = AppearanceSettings(
            themeMode = AppearanceThemeMode.DARK,
            monetEnabled = true,
            accentColor = AppearanceAccentColor.TEAL,
        )

        try {
            SettingsDataStore.updateSettings {
                it.copy(
                    selectedProviderId = providerId,
                    selectedModelId = modelId,
                    memoryEnabled = false,
                )
            }
            AppearanceSettingsRepository.update(appearance)

            assertEquals(appearance, AppearanceSettingsRepository.settingsFlow().first())
            val after = SettingsDataStore.settings()
            assertEquals(providerId, after.selectedProviderId)
            assertEquals(modelId, after.selectedModelId)
            assertEquals(false, after.memoryEnabled)
        } finally {
            SettingsDataStore.updateSettings { before }
        }
    }

    @Test
    fun conversationDisplayFlagsPersistIndependentlyAndSurviveFlowCollection() = runBlocking {
        val before = AppearanceSettingsRepository.settings()
        try {
            AppearanceSettingsRepository.update { it.copy(showAssistantBubble = false) }
            val bubbleOff = AppearanceSettingsRepository.settingsFlow().first()
            assertEquals(false, bubbleOff.showAssistantBubble)
            assertEquals(true, bubbleOff.showThinkingProcess)

            AppearanceSettingsRepository.update { it.copy(showThinkingProcess = false) }
            val bothOff = SettingsDataStore.settings().appearance
            assertEquals(false, bothOff.showAssistantBubble)
            assertEquals(false, bothOff.showThinkingProcess)

            AppearanceSettingsRepository.update { it.copy(showAssistantBubble = true) }
            val bubbleOn = AppearanceSettingsRepository.settings()
            assertEquals(true, bubbleOn.showAssistantBubble)
            assertEquals(false, bubbleOn.showThinkingProcess)
        } finally {
            AppearanceSettingsRepository.update(before)
        }
    }

    @Test
    fun transformUpdatesDoNotOverwriteEarlierAppearanceChanges() = runBlocking {
        val before = AppearanceSettingsRepository.settings()
        try {
            AppearanceSettingsRepository.update { it.copy(monetEnabled = true) }
            AppearanceSettingsRepository.update { it.copy(pureBlackEnabled = true) }
            AppearanceSettingsRepository.update { it.copy(progressiveBlurEnabled = false) }

            val actual = AppearanceSettingsRepository.settings()
            assertEquals(true, actual.monetEnabled)
            assertEquals(true, actual.pureBlackEnabled)
            assertEquals(false, actual.progressiveBlurEnabled)
        } finally {
            AppearanceSettingsRepository.update(before)
        }
    }
}
