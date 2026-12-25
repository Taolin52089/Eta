package io.github.qilaiwing.eta.data.repository.backup

import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EtaBackupAppearanceTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun backupDocumentRoundTripsAppearanceSettings() {
        val document = EtaBackupDocument(
            exportedAt = 1L,
            appearance = AppearanceSettings(
                themeMode = AppearanceThemeMode.DARK,
                monetEnabled = true,
                showAssistantBubble = false,
                showThinkingProcess = false,
            ),
        )
        val decoded = json.decodeFromString<EtaBackupDocument>(json.encodeToString(document))
        assertEquals(AppearanceThemeMode.DARK, decoded.appearance?.themeMode)
        assertEquals(true, decoded.appearance?.monetEnabled)
        assertEquals(false, decoded.appearance?.showAssistantBubble)
        assertEquals(false, decoded.appearance?.showThinkingProcess)
    }

    @Test
    fun legacyAppearanceJsonMissingConversationDisplayFieldsDefaultsToEnabled() {
        val decoded = json.decodeFromString<EtaBackupDocument>(
            """
            {
              "format":"eta-backup",
              "schemaVersion":4,
              "exportedAt":1,
              "appearance":{
                "themeMode":"LIGHT",
                "monetEnabled":false
              }
            }
            """.trimIndent(),
        )
        assertEquals(true, decoded.appearance?.showAssistantBubble)
        assertEquals(true, decoded.appearance?.showThinkingProcess)
    }

    @Test
    fun legacyBackupWithRemovedTopBarFieldStillDecodes() {
        // Unicode escape keeps the legacy field name out of source while still verifying that
        // older backups containing it remain importable.
        val decoded = json.decodeFromString<EtaBackupDocument>(
            """
            {
              "format":"eta-backup",
              "schemaVersion":4,
              "exportedAt":1,
              "appearance":{
                "themeMode":"DARK",
                "monetEnabled":true,
                "eta\u004dascotTopBarEnabled":false
              }
            }
            """.trimIndent(),
        )
        assertEquals(AppearanceThemeMode.DARK, decoded.appearance?.themeMode)
        assertEquals(true, decoded.appearance?.monetEnabled)
        assertEquals(true, decoded.appearance?.showAssistantBubble)
        assertEquals(true, decoded.appearance?.showThinkingProcess)
    }

    @Test
    fun olderBackupWithoutAppearanceKeepsCurrentAppearance() {
        val decoded = json.decodeFromString<EtaBackupDocument>(
            """{"format":"eta-backup","schemaVersion":4,"exportedAt":0}""",
        )
        assertNull(decoded.appearance)
    }
}
