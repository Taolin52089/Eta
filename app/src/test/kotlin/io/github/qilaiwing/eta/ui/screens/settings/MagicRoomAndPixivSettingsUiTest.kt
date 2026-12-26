package io.github.qilaiwing.eta.ui.screens.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaAccountStore
import io.github.qilaiwing.eta.agent.manga.MangaConfigStore
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.agent.pixiv.PixivAccountStore
import io.github.qilaiwing.eta.agent.pixiv.PixivConfigStore
import io.github.qilaiwing.eta.agent.pixiv.PixivRuntime
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import io.github.qilaiwing.eta.ui.screens.extensions.ExtensionHubScreen
import io.github.qilaiwing.eta.ui.screens.manga.MangaSettingsScreen
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivSettingsScreen
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Magic Room / Pixiv 画廊更名、二级页去大卡片、Pixiv 设置页图标与排版统一、
 * 禁漫/Pixiv 输入框与 COUI 对话框协调的 UI 与源码守卫测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MagicRoomAndPixivSettingsUiTest {

    @Before
    fun setUp() {
        resetStores()
    }

    @After
    fun tearDown() {
        resetStores()
    }

    private fun resetStores() {
        val app = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(app)
        MangaAccountStore.resetDefaultForTesting(app)
        MangaRuntime.resetForTesting()
        PixivConfigStore.resetForTesting(app)
        PixivAccountStore.resetDefaultForTesting(app)
        PixivRuntime.resetForTesting()
    }

    private fun projectRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.absoluteFile.normalize() }
        return candidates.firstOrNull { File(it, "app/src/main/kotlin").isDirectory }
            ?: candidates.firstOrNull { File(it, "src/main/kotlin").isDirectory }?.parentFile
            ?: error("Cannot locate project root from ${File(".").absolutePath}")
    }

    private fun mainSource(rel: String): String =
        File(projectRoot(), "app/src/main/kotlin/io/github/qilaiwing/eta/$rel").readText()

    private fun editableNodes(h: ComposeTestHarness): List<SemanticsNode> =
        h.allNodes.filter { it.config.contains(SemanticsActions.SetText) }

    private fun scrollDown(h: ComposeTestHarness, amount: Float = 1200f) {
        val scrollable = h.allNodes.firstOrNull { it.config.contains(SemanticsActions.ScrollBy) } ?: return
        scrollable.config[SemanticsActions.ScrollBy].action?.invoke(0f, amount)
        h.pump(frames = 6)
    }

    private fun scrollUntilTextVisible(h: ComposeTestHarness, text: String, maxSteps: Int = 8) {
        repeat(maxSteps) {
            if (h.allTexts.any { it.contains(text) }) return
            scrollDown(h)
        }
    }

    // ---------------------------------------------------------------------
    // 1. 更名与文案（三语言 + 引导路径）
    // ---------------------------------------------------------------------

    @Test
    fun magicRoomAndPixivGalleryStringsUpdatedAcrossAllLocalesAndOldNamesRemoved() {
        val resDir = File(projectRoot(), "app/src/main/res")
        val valuesDirs = resDir.listFiles { file -> file.isDirectory && file.name.startsWith("values") }
            .orEmpty()
            .filter { File(it, "strings_extensions.xml").isFile }
        assertTrue("Expected values + 2 Chinese BCP-47 dirs, got ${valuesDirs.map { it.name }}", valuesDirs.size >= 3)

        val validSubtitles = setOf(
            "Native App Plugin Management Center",
            "原生应用插件管理中心",
            "原生應用插件管理中心",
        )
        val validPixivTitles = setOf("Pixiv Gallery", "Pixiv 画廊", "Pixiv 畫廊")
        var zhHansFound = false
        var zhHantFound = false
        for (dir in valuesDirs) {
            val extensions = File(dir, "strings_extensions.xml").readText()
            val pixiv = File(dir, "strings_pixiv.xml").readText()
            val manga = File(dir, "strings_manga.xml").readText()
            assertTrue("[${dir.name}] extension_hub_title must be Magic Room", extensions.contains(">Magic Room<"))
            val subtitle = Regex("""name="extension_hub_hero_subtitle">([^<]*)<""").find(extensions)?.groupValues?.get(1)
            assertTrue("[${dir.name}] unexpected hero subtitle: $subtitle", subtitle in validSubtitles)
            if (subtitle == "原生应用插件管理中心") zhHansFound = true
            if (subtitle == "原生應用插件管理中心") zhHantFound = true
            val hubPixivTitle = Regex("""name="extension_hub_pixiv_title">([^<]*)<""").find(extensions)?.groupValues?.get(1)
            assertTrue("[${dir.name}] unexpected hub pixiv title: $hubPixivTitle", hubPixivTitle in validPixivTitles)
            val settingsPixivTitle = Regex("""name="pixiv_settings_title">([^<]*)<""").find(pixiv)?.groupValues?.get(1)
            assertTrue("[${dir.name}] unexpected pixiv settings title: $settingsPixivTitle", settingsPixivTitle in validPixivTitles)
            assertEquals("[${dir.name}] hub/settings pixiv title should match", hubPixivTitle, settingsPixivTitle)
            assertTrue(
                "[${dir.name}] missing session verifying string",
                manga.contains("""name="manga_settings_account_session_verifying""""),
            )
        }
        assertTrue("Expected Simplified Chinese values dir", zhHansFound)
        assertTrue("Expected Traditional Chinese values dir", zhHantFound)

        // 用户可见文案中不再出现旧名（纯注释除外）
        val oldNames = listOf("异次元", "Pixiv 浏览器")
        val mainRoot = File(projectRoot(), "app/src/main")
        mainRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    val isComment = trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
                    if (!isComment) {
                        for (old in oldNames) {
                            assertFalse(
                                "Old name '$old' still visible at ${file.relativeTo(mainRoot)}:${index + 1}: $trimmed",
                                line.contains(old),
                            )
                        }
                    }
                }
            }

        // 引导路径统一指向 Magic Room / Pixiv 画廊 / 禁漫阅读器
        val expectedPixivGuide = "设置 → Magic Room → Pixiv 画廊"
        val expectedMangaGuide = "设置 → Magic Room → 禁漫阅读器"
        for (rel in listOf(
            "agent/pixiv/PixivToolLlmPayload.kt",
            "agent/pixiv/PixivToolExecutor.kt",
            "agent/pixiv/PixivToolCatalog.kt",
            "agent/pixiv/PixivRuntime.kt",
            "agent/pixiv/PixivBatchPager.kt",
            "agent/pixiv/PixivAuthApi.kt",
        )) {
            val source = mainSource(rel)
            assertTrue("$rel should guide to Magic Room / Pixiv 画廊", source.contains(expectedPixivGuide))
        }
        for (rel in listOf(
            "agent/manga/JmClient.kt",
            "agent/manga/MangaRepository.kt",
            "agent/manga/MangaToolExecutor.kt",
            "agent/manga/MangaToolExecutorFavoriteHandlers.kt",
            "agent/manga/MangaToolCatalog.kt",
        )) {
            val source = mainSource(rel)
            assertTrue("$rel should guide to Magic Room / 禁漫阅读器", source.contains(expectedMangaGuide))
        }
    }

    @Test
    fun extensionHubRemovesHeroCardAndRendersModuleListWithUnifiedIcons() {
        val source = mainSource("ui/screens/extensions/ExtensionHubScreen.kt")
        assertFalse("Hero card must be removed", source.contains("DimensionHeroCard"))
        assertFalse("Hero item must be removed", source.contains("dimension_hero"))
        assertFalse("Hero subtitle must not be rendered in hub", source.contains("extension_hub_hero_subtitle"))
        assertTrue("Module rows should use 24dp leading icon", source.contains("Modifier.size(24.dp)"))
        assertFalse("Legacy 38dp icon box should be gone", source.contains("size(38.dp)"))
        assertTrue("Both modules should remain", source.contains("extension_hub_manga_title") && source.contains("extension_hub_pixiv_title"))

        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, monetEnabled = false),
                    provideGlassHost = true,
                ) {
                    ExtensionHubScreen(context = h.activity, onBack = {})
                }
            }
            h.pump(frames = 6)
            val title = h.activity.getString(R.string.extension_hub_title)
            assertEquals("Magic Room", title)
            assertTrue("Hub title should be Magic Room: ${h.allTexts}", h.allTexts.any { it.contains(title) })
            assertTrue(h.allTexts.contains(h.activity.getString(R.string.extension_hub_manga_title)))
            assertTrue(h.allTexts.contains(h.activity.getString(R.string.extension_hub_pixiv_title)))
            val subtitle = h.activity.getString(R.string.extension_hub_hero_subtitle)
            assertFalse("Hub must not render hero subtitle card", h.allTexts.any { it.contains(subtitle) })

            val switches = h.allNodes.filter { node ->
                node.config.contains(SemanticsProperties.ToggleableState)
            }
            assertTrue("Expected two module switches, got ${switches.size}", switches.size >= 2)
        }
    }

    // ---------------------------------------------------------------------
    // 2. Pixiv 设置页图标与布局统一
    // ---------------------------------------------------------------------

    @Test
    fun pixivSettingsUsesUnified24dpLeadingIconSlotAndRendersInLightAndDark() {
        val source = mainSource("ui/screens/pixiv/PixivSettingsScreen.kt")
        assertFalse("Switch row should use unified PixivSettingsRow instead of EtaSwitchItem", source.contains("EtaSwitchItem("))
        assertFalse("Leading icon must not add its own end padding", source.contains("padding(end = 12.dp)"))
        assertFalse("Pixiv screen should not use legacy SecureTextField", source.contains("SecureTextField"))
        assertFalse("Pixiv screen should not wrap COUI TextField in EtaTextFieldSurface", source.contains("EtaTextFieldSurface"))
        assertTrue("Leading icon must use 24dp Standard token", source.contains("modifier = Modifier.size(EtaIconSizes.Standard)"))
        assertTrue("Divider should align with COUI Item title indent", source.contains("private fun PixivSettingsDivider()"))
        assertTrue("hide_r18 should use unified row", source.contains("icon = EtaIcons.Shield"))
        assertTrue("quality should use startAction leading icon", source.contains("startAction = { PixivSettingsLeadingIcon(EtaIcons.HighQuality) }"))
        assertTrue("restrict should use startAction leading icon", source.contains("startAction = { PixivSettingsLeadingIcon(EtaIcons.BookmarkBorder) }"))
        assertTrue("cache limit should use startAction leading icon", source.contains("startAction = { PixivSettingsLeadingIcon(EtaIcons.Storage) }"))
        assertTrue("cache clear should use unified row", source.contains("icon = EtaIcons.CleaningServices"))
        assertTrue("Pixiv token field should use COUI TextField with mask transformation", source.contains("outputTransformation ="))

        for ((label, mode) in listOf(
            "light" to AppearanceThemeMode.LIGHT,
            "dark" to AppearanceThemeMode.DARK,
        )) {
            ComposeTestHarness().use { h ->
                h.setContent {
                    AgentAppTheme(
                        appearance = AppearanceSettings(themeMode = mode, monetEnabled = false),
                        provideGlassHost = true,
                    ) {
                        PixivSettingsScreen(context = h.activity, onBack = {})
                    }
                }
                h.pump(frames = 8)
                val seenTexts = mutableSetOf<String>()
                seenTexts += h.allTexts
                repeat(3) {
                    scrollDown(h, amount = 900f)
                    seenTexts += h.allTexts
                }
                for (res in listOf(
                    R.string.pixiv_settings_title,
                    R.string.pixiv_settings_group_account,
                    R.string.pixiv_settings_group_preferences,
                    R.string.pixiv_settings_group_cache,
                    R.string.pixiv_settings_hide_r18_title,
                    R.string.pixiv_settings_quality_title,
                    R.string.pixiv_settings_restrict_title,
                    R.string.pixiv_settings_cache_limit_title,
                    R.string.pixiv_settings_cache_clear_title,
                )) {
                    val expected = h.activity.getString(res)
                    assertTrue("[$label] missing '$expected' in $seenTexts", seenTexts.any { it.contains(expected) })
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 4. Pixiv / 禁漫输入框与 COUI 对话框协调
    // ---------------------------------------------------------------------

    @Test
    fun mangaLoginDialogUsesMatchingCouiFieldsWithPasswordMaskingAndSecureFlag() {
        val source = mainSource("ui/screens/manga/MangaSettingsScreen.kt")
        assertFalse("Manga login dialog should not use EtaTextFieldSurface double container", source.contains("EtaTextFieldSurface"))
        assertFalse("Manga login dialog should not use legacy SecureTextField", source.contains("SecureTextField"))
        assertTrue("Password uses COUI TextField outputTransformation", source.contains("MangaSecretMaskOutputTransformation"))
        assertTrue("FLAG_SECURE hook must remain", source.contains("onSecureInputActiveChange(showLoginDialog)"))

        ComposeTestHarness().use { h ->
            var secureActive = false
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, monetEnabled = false),
                    provideGlassHost = true,
                ) {
                    MangaSettingsScreen(
                        context = h.activity,
                        onBack = {},
                        onSecureInputActiveChange = { secureActive = it },
                    )
                }
            }
            h.pump(frames = 8)
            assertTrue(h.allTexts.any { it.contains(h.activity.getString(R.string.manga_settings_title)) })

            h.clickByText(h.activity.getString(R.string.manga_settings_account_login_title))
            h.pump(frames = 8, settleMs = 120)
            assertTrue("Login dialog should enable FLAG_SECURE", secureActive)

            val usernameLabel = h.activity.getString(R.string.manga_settings_account_username_label)
            val passwordLabel = h.activity.getString(R.string.manga_settings_account_password_label)
            assertTrue("Missing username label: ${h.allTexts}", h.allTexts.any { it.contains(usernameLabel) })
            assertTrue("Missing password label: ${h.allTexts}", h.allTexts.any { it.contains(passwordLabel) })

            val fields = editableNodes(h)
            assertEquals("Login dialog should expose username + password fields: ${h.allTexts}", 2, fields.size)
            val password = fields.firstOrNull { it.config.contains(SemanticsProperties.Password) }
            val username = fields.firstOrNull { !it.config.contains(SemanticsProperties.Password) }
            assertNotNull("Password field must expose Password semantics", password)
            assertNotNull("Username field must be editable", username)

            // 同一弹窗内两个输入框尺寸、左边距、宽度完全一致（均为 COUI TextField）
            val density = h.activity.resources.displayMetrics.density
            val uBounds = username!!.boundsInRoot
            val pBounds = password!!.boundsInRoot
            assertEquals(
                "Username/password heights must match. username=$uBounds password=$pBounds " +
                    "nodes=" + h.allNodes.joinToString(separator = " | ") { node ->
                        "${node.boundsInRoot}:cd=${node.config.getOrNull(SemanticsProperties.ContentDescription)}:" +
                            "text=${node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }}"
                    },
                uBounds.height,
                pBounds.height,
                1f,
            )
            assertEquals("Username/password left edges must match", uBounds.left, pBounds.left, 1f)
            assertEquals("Username/password widths must match", uBounds.width, pBounds.width, 1f)
            assertTrue(
                "COUI TextField min height should be >= 50dp, got ${pBounds.height}px @ ${density}x",
                pBounds.height >= 50f * density,
            )
            assertEquals(true, password.config.getOrNull(SemanticsProperties.IsPasswordObfuscated))
            assertTrue(
                "Password contentDescription should carry label",
                password.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == passwordLabel },
            )

            // 输入后隐藏态以圆点遮蔽，原文不暴露在 EditableText
            val setPassword = password.config[SemanticsActions.SetText].action
            assertNotNull("Password field should support SetText", setPassword)
            setPassword!!.invoke(AnnotatedString("secret123"))
            h.pump(frames = 4)
            val masked = editableNodes(h).firstOrNull { it.config.contains(SemanticsProperties.Password) }
            assertNotNull(masked)
            val maskedText = masked!!.config.getOrNull(SemanticsProperties.EditableText)?.text
            assertEquals("Masked password should show bullets", "•••••••••", maskedText)

            // 显隐切换保留语义与按钮尺寸
            val showDesc = h.activity.getString(R.string.manga_settings_account_show_password)
            val hideDesc = h.activity.getString(R.string.manga_settings_account_hide_password)
            val toggle = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(showDesc) }
            } ?: error("Missing show-password button: ${h.allTexts}")
            assertTrue(h.onClick(toggle))
            h.pump(frames = 4)
            val revealed = editableNodes(h).firstOrNull { it.config.contains(SemanticsProperties.Password) }
            assertNotNull(revealed)
            assertEquals(false, revealed!!.config.getOrNull(SemanticsProperties.IsPasswordObfuscated))
            assertEquals("secret123", revealed.config.getOrNull(SemanticsProperties.EditableText)?.text)
            assertTrue(
                "After toggle, hide button should be present",
                h.allNodes.any { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(hideDesc) }
                },
            )

            // 关闭弹窗后释放 FLAG_SECURE 并清空密码内存
            h.clickByText(h.activity.getString(R.string.action_cancel))
            h.pump(frames = 8, settleMs = 450)
            assertFalse("Closing login dialog must clear FLAG_SECURE", secureActive)
            assertTrue("Dialog fields should be gone after cancel", editableNodes(h).isEmpty())
        }
    }

    @Test
    fun mangaDomainDialogUsesNativeCouiTextFieldWithReadableHeight() {
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, monetEnabled = false),
                    provideGlassHost = true,
                ) {
                    MangaSettingsScreen(context = h.activity, onBack = {})
                }
            }
            h.pump(frames = 8)
            val customApiTitle = h.activity.getString(R.string.manga_settings_custom_api_title)
            scrollUntilTextVisible(h, customApiTitle)
            h.clickByText(customApiTitle)
            h.pump(frames = 8, settleMs = 120)

            val fields = editableNodes(h)
            assertEquals("Domain dialog should expose one editable field: ${h.allTexts}", 1, fields.size)
            val density = h.activity.resources.displayMetrics.density
            val bounds = fields.single().boundsInRoot
            assertTrue(
                "Domain COUI TextField height should be >= 50dp, got ${bounds.height}px @ ${density}x",
                bounds.height >= 50f * density,
            )
            // 输入域名文本后仍保持单行高度
            fields.single().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("https://api.example.com"))
            h.pump(frames = 4)
            val updated = editableNodes(h).single()
            assertEquals("https://api.example.com", updated.config.getOrNull(SemanticsProperties.EditableText)?.text)
            assertEquals("Single-line field height should stay stable", bounds.height, updated.boundsInRoot.height, 1f)
        }
    }

    @Test
    fun pixivTokenDialogUsesCouiMaskedFieldMatchingMangaFieldMetrics() {
        ComposeTestHarness().use { h ->
            var secureActive = false
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, monetEnabled = false),
                    provideGlassHost = true,
                ) {
                    PixivSettingsScreen(
                        context = h.activity,
                        onBack = {},
                        onSecureInputActiveChange = { secureActive = it },
                    )
                }
            }
            h.pump(frames = 8)
            val tokenTitle = h.activity.getString(R.string.pixiv_settings_login_token_title)
            scrollUntilTextVisible(h, tokenTitle)
            h.clickByText(tokenTitle)
            h.pump(frames = 8, settleMs = 120)
            assertTrue("Token dialog should enable FLAG_SECURE", secureActive)

            val fields = editableNodes(h)
            assertEquals("Pixiv token dialog should expose one editable field: ${h.allTexts}", 1, fields.size)
            val tokenField = fields.single()
            val density = h.activity.resources.displayMetrics.density
            assertTrue(
                "Token COUI TextField height should be >= 50dp, got ${tokenField.boundsInRoot.height}px @ ${density}x",
                tokenField.boundsInRoot.height >= 50f * density,
            )
            assertTrue("Token field should expose Password semantics", tokenField.config.contains(SemanticsProperties.Password))
            assertEquals(true, tokenField.config.getOrNull(SemanticsProperties.IsPasswordObfuscated))
            val tokenLabel = h.activity.getString(R.string.pixiv_settings_token_hint)
            assertTrue(
                "Token field contentDescription should carry label",
                tokenField.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == tokenLabel },
            )

            tokenField.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("tok_abc_123"))
            h.pump(frames = 4)
            val masked = editableNodes(h).single()
            assertEquals("•••••••••••", masked.config.getOrNull(SemanticsProperties.EditableText)?.text)

            val showDesc = h.activity.getString(R.string.page_show_71b677)
            val toggle = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(showDesc) }
            } ?: error("Missing token show button: ${h.allTexts}")
            assertTrue(h.onClick(toggle))
            h.pump(frames = 4)
            val revealed = editableNodes(h).single()
            assertEquals(false, revealed.config.getOrNull(SemanticsProperties.IsPasswordObfuscated))
            assertEquals("tok_abc_123", revealed.config.getOrNull(SemanticsProperties.EditableText)?.text)
        }
    }
}
