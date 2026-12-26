package io.github.qilaiwing.eta.ui.screens.pixiv

import android.app.Activity
import android.content.Context
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivAccountStore
import io.github.qilaiwing.eta.agent.pixiv.PixivBookmarkRestrict
import io.github.qilaiwing.eta.agent.pixiv.PixivConfig
import io.github.qilaiwing.eta.agent.pixiv.PixivConfigStore
import io.github.qilaiwing.eta.agent.pixiv.PixivConnectivityResult
import io.github.qilaiwing.eta.agent.pixiv.PixivImageQuality
import io.github.qilaiwing.eta.agent.pixiv.PixivPkce
import io.github.qilaiwing.eta.agent.pixiv.PixivRuntime
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.layout.Item
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.screens.browser.AgentBrowserActivity
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitch
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PixivSettingsScreen(
    context: Context,
    onBack: () -> Unit,
    onSecureInputActiveChange: (Boolean) -> Unit = {},
) {
    val appContext = remember(context) { context.applicationContext }
    val configFlow = remember(appContext) { PixivConfigStore.configFlow(appContext) }
    val config by configFlow.collectAsStateWithLifecycle()
    val accountFlow = remember(appContext) { PixivAccountStore.default(appContext).accountFlow }
    val account by accountFlow.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    val viewModel: PixivSettingsViewModel = viewModel()
    val activePkceSession = viewModel.pendingPkceSession
    val exchangingCode = viewModel.exchangingCode

    var usedCacheBytes by remember { mutableLongStateOf(0L) }
    var testingConnection by remember { mutableStateOf(false) }
    var latestTestResult by remember { mutableStateOf<PixivConnectivityResult?>(null) }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val pkce = viewModel.pendingPkceSession
        val authCode = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(AgentBrowserActivity.EXTRA_AUTH_RESULT)?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val hadBrowserError = result.data?.getStringExtra(AgentBrowserActivity.EXTRA_AUTH_ERROR) != null
        cleanupPixivAuthBrowserSession()
        clearPixivDomainCookies()
        if (authCode == null || pkce == null) {
            viewModel.clearPendingPkce()
            when {
                hadBrowserError -> Toast.makeText(
                    appContext,
                    appContext.getString(R.string.pixiv_settings_oauth_browser_failed),
                    Toast.LENGTH_LONG,
                ).show()
                authCode != null -> Toast.makeText(
                    appContext,
                    appContext.getString(R.string.pixiv_settings_oauth_exchange_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
            return@rememberLauncherForActivityResult
        }
        viewModel.markExchanging(true)
        viewModel.viewModelScope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    PixivRuntime.get(appContext).loginWithAuthCode(
                        code = authCode,
                        codeVerifier = pkce.codeVerifier,
                    )
                }
            }
            cleanupPixivAuthBrowserSession()
            clearPixivDomainCookies()
            viewModel.clearPendingPkce()
            outcome.fold(
                onSuccess = { logged ->
                    val display = logged.name.ifBlank { logged.account.ifBlank { logged.userId } }
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.pixiv_settings_login_success, display),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onFailure = { err ->
                    Toast.makeText(
                        appContext,
                        err.message ?: appContext.getString(R.string.pixiv_settings_oauth_exchange_failed),
                        Toast.LENGTH_LONG,
                    ).show()
                },
            )
        }
    }

    var showTokenDialog by remember { mutableStateOf(false) }
    var tokenState by remember { mutableStateOf(TextFieldState("")) }
    var tokenVisible by remember { mutableStateOf(false) }
    var tokenSubmitting by remember { mutableStateOf(false) }
    var tokenError by remember { mutableStateOf<String?>(null) }

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showClearCacheDialog by remember { mutableStateOf(false) }

    fun clearTokenMemory() {
        tokenState.edit { delete(0, length) }
        tokenVisible = false
    }

    val secureActive = activePkceSession != null || showTokenDialog
    DisposableEffect(secureActive) {
        onSecureInputActiveChange(secureActive)
        onDispose {
            onSecureInputActiveChange(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            clearTokenMemory()
        }
    }

    LaunchedEffect(Unit) {
        usedCacheBytes = withContext(Dispatchers.IO) {
            PixivRuntime.get(appContext).cacheUsageBytes()
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.pixiv_settings_title),
        onBack = onBack,
        overlay = {
            // 手动 refresh_token 登录兜底弹窗
            EtaDialog(
                visible = showTokenDialog,
                title = stringResource(R.string.pixiv_settings_token_dialog_title),
                message = stringResource(R.string.pixiv_settings_token_dialog_desc),
                onDismissRequest = {
                    if (!tokenSubmitting) {
                        clearTokenMemory()
                        tokenError = null
                        showTokenDialog = false
                    }
                },
                onDismissFinished = {
                    if (!showTokenDialog) {
                        clearTokenMemory()
                        tokenError = null
                    }
                },
                confirmAction = CouiDialogAction(
                    text = stringResource(R.string.pixiv_common_confirm),
                    enabled = !tokenSubmitting,
                    style = com.itos.coui.button.CouiButtonStyle.Primary,
                    onClick = {
                        if (!tokenSubmitting) {
                            val rawToken = tokenState.text.toString().trim()
                            if (rawToken.isEmpty()) {
                                tokenError = appContext.getString(R.string.pixiv_settings_token_hint)
                            } else {
                                tokenSubmitting = true
                                tokenError = null
                                coroutineScope.launch {
                                    val result = runCatching {
                                        withContext(Dispatchers.IO) {
                                            PixivRuntime.get(appContext).loginWithRefreshToken(rawToken)
                                        }
                                    }
                                    tokenSubmitting = false
                                    result.fold(
                                        onSuccess = { logged ->
                                            clearTokenMemory()
                                            tokenError = null
                                            showTokenDialog = false
                                            val display = logged.name.ifBlank { logged.account.ifBlank { logged.userId } }
                                            Toast.makeText(
                                                appContext,
                                                appContext.getString(R.string.pixiv_settings_login_success, display),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                        onFailure = { err ->
                                            tokenError = err.message ?: appContext.getString(R.string.pixiv_settings_token_verify_failed)
                                        },
                                    )
                                }
                            }
                        }
                    },
                ),
                dismissAction = CouiDialogAction(
                    text = stringResource(R.string.action_cancel),
                    enabled = !tokenSubmitting,
                    onClick = {
                        if (!tokenSubmitting) {
                            clearTokenMemory()
                            tokenError = null
                            showTokenDialog = false
                        }
                    },
                ),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val tokenLabel = stringResource(R.string.pixiv_settings_token_hint)
                    TextField(
                        state = tokenState,
                        title = tokenLabel,
                        enabled = !tokenSubmitting,
                        minLines = 1,
                        maxLines = 1,
                        keyboardOptions = PixivSecretKeyboardOptions,
                        outputTransformation = if (tokenVisible) {
                            null
                        } else {
                            PixivSecretMaskOutputTransformation
                        },
                        trailing = {
                            PixivSecretVisibilityButton(
                                visible = tokenVisible,
                                enabled = !tokenSubmitting,
                                showDescription = stringResource(R.string.page_show_71b677),
                                hideDescription = stringResource(R.string.page_hide_bb0e7e),
                                onToggle = { tokenVisible = !tokenVisible },
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = tokenLabel
                                password()
                                this[SemanticsProperties.IsPasswordObfuscated] = !tokenVisible
                            },
                    )
                    tokenError?.let { err ->
                        EtaText(
                            text = err,
                            style = EtaTheme.textStyles.footnote1,
                            color = StatusError,
                        )
                    }
                }
            }

            // 退出登录确认弹窗
            EtaConfirmDialog(
                visible = showLogoutDialog,
                title = stringResource(R.string.pixiv_settings_logout_confirm_title),
                message = stringResource(R.string.pixiv_settings_logout_confirm_desc),
                confirmText = stringResource(R.string.pixiv_settings_logout_title),
                destructive = true,
                onConfirm = {
                    showLogoutDialog = false
                    latestTestResult = null
                    coroutineScope.launch {
                        val logoutRes = runCatching {
                            withContext(NonCancellable + Dispatchers.IO) {
                                PixivRuntime.get(appContext).logout()
                            }
                        }
                        clearPixivDomainCookies()
                        usedCacheBytes = withContext(Dispatchers.IO) {
                            PixivRuntime.get(appContext).cacheUsageBytes()
                        }
                        logoutRes.fold(
                            onSuccess = {
                                Toast.makeText(
                                    appContext,
                                    appContext.getString(R.string.pixiv_settings_logout_success),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(
                                    appContext,
                                    err.message ?: appContext.getString(R.string.pixiv_settings_logout_failed),
                                    Toast.LENGTH_LONG,
                                ).show()
                            },
                        )
                    }
                },
                onDismissRequest = { showLogoutDialog = false },
                cancelText = stringResource(R.string.action_cancel),
            )

            // 清理缓存确认弹窗
            EtaConfirmDialog(
                visible = showClearCacheDialog,
                title = stringResource(R.string.pixiv_settings_cache_clear_title),
                message = stringResource(
                    R.string.pixiv_settings_cache_usage,
                    formatBytes(usedCacheBytes),
                    config.cacheLimitMb,
                ),
                confirmText = stringResource(R.string.pixiv_common_confirm),
                destructive = true,
                onConfirm = {
                    showClearCacheDialog = false
                    coroutineScope.launch {
                        withContext(Dispatchers.IO) {
                            PixivRuntime.get(appContext).clearImageCaches()
                        }
                        usedCacheBytes = 0L
                        Toast.makeText(
                            appContext,
                            appContext.getString(R.string.pixiv_settings_cache_cleared),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onDismissRequest = { showClearCacheDialog = false },
                cancelText = stringResource(R.string.action_cancel),
            )
        },
    ) {
        // 1. 账号与认证
        item(key = "section_account") {
            EtaSettingsGroup(title = stringResource(R.string.pixiv_settings_group_account)) {
                val acc = account
                when {
                    acc == null -> {
                        PixivSettingsRow(
                            title = stringResource(R.string.pixiv_settings_account_logged_out),
                            summary = stringResource(R.string.pixiv_settings_account_logged_out_summary),
                            icon = EtaIcons.AccountCircle,
                        )
                    }
                    acc.expired -> {
                        PixivSettingsRow(
                            title = acc.name.ifBlank { acc.account.ifBlank { "Pixiv #${acc.userId}" } },
                            summary = stringResource(R.string.pixiv_settings_account_expired),
                            icon = EtaIcons.Warning,
                            iconTint = StatusWarning,
                        )
                    }
                    else -> {
                        val baseTitle = acc.name.ifBlank { acc.account.ifBlank { "Pixiv #${acc.userId}" } }
                        val titleWithBadge = if (acc.isPremium) {
                            "$baseTitle · ${stringResource(R.string.pixiv_settings_account_premium_badge)}"
                        } else {
                            baseTitle
                        }
                        PixivSettingsRow(
                            title = titleWithBadge,
                            summary = stringResource(
                                R.string.pixiv_settings_account_logged_in_summary,
                                acc.userId.ifBlank { "-" },
                                acc.account.ifBlank { "-" },
                            ),
                            icon = EtaIcons.AccountCircle,
                            iconTint = EtaTheme.colors.primary,
                        )
                    }
                }

                PixivSettingsDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_login_webview_title),
                    summary = stringResource(R.string.pixiv_settings_login_webview_summary),
                    icon = EtaIcons.Login,
                    enabled = !exchangingCode,
                    onClick = {
                        if (!exchangingCode) {
                            clearPixivDomainCookies()
                            cleanupPixivAuthBrowserSession()
                            val session = PixivPkce.createSession()
                            val request = preparePixivAuthFlow(session)
                            viewModel.beginPkceLogin(session)
                            try {
                                authLauncher.launch(
                                    AgentBrowserActivity.createAuthIntent(appContext, request.sessionKey),
                                )
                            } catch (failure: Exception) {
                                cleanupPixivAuthBrowserSession()
                                clearPixivDomainCookies()
                                viewModel.clearPendingPkce()
                                Toast.makeText(
                                    appContext,
                                    failure.message
                                        ?: appContext.getString(R.string.pixiv_settings_oauth_browser_failed),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                )

                PixivSettingsDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_login_token_title),
                    summary = stringResource(R.string.pixiv_settings_login_token_summary),
                    icon = EtaIcons.Key,
                    onClick = {
                        tokenState = TextFieldState("")
                        tokenVisible = false
                        tokenError = null
                        showTokenDialog = true
                    },
                )

                val testSummary = when {
                    testingConnection -> stringResource(R.string.pixiv_settings_test_running)
                    latestTestResult != null -> {
                        val r = latestTestResult!!
                        if (r.ok) {
                            stringResource(R.string.pixiv_settings_test_ok, r.latencyMs, r.accountName.ifBlank { "OK" })
                        } else {
                            stringResource(R.string.pixiv_settings_test_fail, r.errorMessage.orEmpty())
                        }
                    }
                    config.lastTestOk == true -> stringResource(
                        R.string.pixiv_settings_test_ok,
                        config.lastTestLatencyMs,
                        config.lastTestMessage.ifBlank { "OK" },
                    )
                    config.lastTestOk == false -> stringResource(
                        R.string.pixiv_settings_test_fail,
                        config.lastTestMessage,
                    )
                    else -> stringResource(R.string.pixiv_settings_test_idle)
                }

                PixivSettingsDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_test_title),
                    summary = testSummary,
                    icon = EtaIcons.NetworkCheck,
                    enabled = !testingConnection,
                    onClick = {
                        if (!testingConnection) {
                            testingConnection = true
                            coroutineScope.launch {
                                try {
                                    val res = withContext(Dispatchers.IO) {
                                        PixivRuntime.get(appContext).testConnection()
                                    }
                                    latestTestResult = res
                                    PixivConfigStore.update(appContext) {
                                        it.copy(
                                            lastTestOk = res.ok,
                                            lastTestLatencyMs = res.latencyMs,
                                            lastTestMessage = if (res.ok) res.accountName else res.errorMessage.orEmpty(),
                                        )
                                    }
                                } finally {
                                    testingConnection = false
                                }
                            }
                        }
                    },
                )

                if (acc != null) {
                    PixivSettingsDivider()
                    PixivSettingsRow(
                        title = stringResource(R.string.pixiv_settings_logout_title),
                        summary = stringResource(R.string.pixiv_settings_logout_summary),
                        icon = EtaIcons.Logout,
                        iconTint = StatusError,
                        onClick = { showLogoutDialog = true },
                    )
                }
            }
        }

        // 3. 内容与浏览偏好
        item(key = "section_preferences") {
            EtaSettingsGroup(title = stringResource(R.string.pixiv_settings_group_preferences)) {
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_hide_r18_title),
                    summary = stringResource(R.string.pixiv_settings_hide_r18_summary),
                    icon = EtaIcons.Shield,
                    checked = config.hideR18,
                    onCheckedChange = { checked ->
                        PixivConfigStore.update(appContext) { it.copy(hideR18 = checked) }
                    },
                )

                val qualityOptions = listOf(
                    stringResource(R.string.pixiv_settings_quality_large),
                    stringResource(R.string.pixiv_settings_quality_original),
                )
                val qualityIndex = if (config.imageQuality == PixivImageQuality.ORIGINAL) 1 else 0
                PixivSettingsDivider()
                EtaDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_quality_title),
                    items = qualityOptions.map { EtaDropdownItem(text = it) },
                    selectedIndex = qualityIndex,
                    startAction = { PixivSettingsLeadingIcon(EtaIcons.HighQuality) },
                    onSelectedIndexChange = { idx ->
                        val next = if (idx == 1) PixivImageQuality.ORIGINAL else PixivImageQuality.LARGE
                        PixivConfigStore.update(appContext) { it.copy(imageQuality = next) }
                    },
                )

                val restrictOptions = listOf(
                    stringResource(R.string.pixiv_settings_restrict_private),
                    stringResource(R.string.pixiv_settings_restrict_public),
                )
                val restrictIndex = if (config.bookmarkRestrict == PixivBookmarkRestrict.PUBLIC) 1 else 0
                PixivSettingsDivider()
                EtaDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_restrict_title),
                    items = restrictOptions.map { EtaDropdownItem(text = it) },
                    selectedIndex = restrictIndex,
                    startAction = { PixivSettingsLeadingIcon(EtaIcons.BookmarkBorder) },
                    onSelectedIndexChange = { idx ->
                        val next = if (idx == 1) PixivBookmarkRestrict.PUBLIC else PixivBookmarkRestrict.PRIVATE
                        PixivConfigStore.update(appContext) { it.copy(bookmarkRestrict = next) }
                    },
                )
            }
        }

        // 4. 缓存管理
        item(key = "section_cache") {
            EtaSettingsGroup(title = stringResource(R.string.pixiv_settings_group_cache)) {
                val limitOptions = PixivConfig.CACHE_LIMIT_OPTIONS_MB.map { "$it MB" }
                val selectedLimitIndex = PixivConfig.CACHE_LIMIT_OPTIONS_MB
                    .indexOf(config.cacheLimitMb)
                    .takeIf { it >= 0 } ?: 2
                EtaDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_cache_limit_title),
                    items = limitOptions.map { EtaDropdownItem(text = it) },
                    selectedIndex = selectedLimitIndex,
                    startAction = { PixivSettingsLeadingIcon(EtaIcons.Storage) },
                    onSelectedIndexChange = { idx ->
                        val nextMb = PixivConfig.CACHE_LIMIT_OPTIONS_MB.getOrElse(idx) {
                            PixivConfig.DEFAULT_CACHE_LIMIT_MB
                        }
                        PixivConfigStore.update(appContext) { it.copy(cacheLimitMb = nextMb) }
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                PixivRuntime.get(appContext).diskCache.evictToLimit()
                            }
                            usedCacheBytes = withContext(Dispatchers.IO) {
                                PixivRuntime.get(appContext).cacheUsageBytes()
                            }
                        }
                    },
                )

                PixivSettingsDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_cache_clear_title),
                    summary = stringResource(
                        R.string.pixiv_settings_cache_usage,
                        formatBytes(usedCacheBytes),
                        config.cacheLimitMb,
                    ),
                    icon = EtaIcons.CleaningServices,
                    onClick = { showClearCacheDialog = true },
                )
            }
        }
    }
}

/**
 * 仅定向清理 Pixiv 自身域名 Cookie，绝不调用全局 WebStorage 清理或误伤第三方域，
 * 避免影响应用内 AgentBrowser 等其他 WebView 页面的登录态与站点存储。
 */
internal fun clearPixivDomainCookies() {
    runCatching {
        val cm = CookieManager.getInstance()
        val domains = listOf(
            "https://pixiv.net",
            "https://www.pixiv.net",
            "https://accounts.pixiv.net",
            "https://app-api.pixiv.net",
            "https://oauth.secure.pixiv.net",
            "https://touch.pixiv.net",
        )
        for (domain in domains) {
            val raw = cm.getCookie(domain) ?: continue
            val names = raw.split(';')
                .mapNotNull { part -> part.trim().substringBefore('=', "").trim().takeIf { it.isNotEmpty() } }
            for (name in names) {
                cm.setCookie(domain, "$name=; Max-Age=0; Path=/")
                cm.setCookie(domain, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/")
                cm.setCookie(domain, "$name=; Max-Age=0; Domain=.pixiv.net; Path=/")
            }
        }
        cm.flush()
    }
}

/**
 * 与 COUI `Item` 分隔线缩进对齐（divider 默认 startIndent 16dp + 40dp = 56dp = 16dp 行内边距 + 24dp 图标 + 16dp 图标间距）。
 */
@Composable
private fun PixivSettingsDivider() {
    EtaDivider(modifier = Modifier.padding(start = 40.dp))
}

@Composable
private fun PixivSettingsLeadingIcon(
    imageVector: ImageVector,
    tint: Color = Color.Unspecified,
    enabled: Boolean = true,
) {
    val colors = EtaTheme.colors
    EtaIcon(
        imageVector = imageVector,
        contentDescription = null,
        tint = when {
            !enabled -> colors.disabledOnSurface
            tint.isSpecified -> tint
            else -> colors.onSurfaceVariantActions
        },
        modifier = Modifier.size(EtaIconSizes.Standard),
    )
}

/**
 * Pixiv 设置页统一样式行：Switch、Dropdown（通过 startAction）与普通点击行均使用 COUI `Item` 的
 * 24dp icon 槽 + 24dp `EtaIconSizes.Standard` 图标（不叠加额外 end padding），保证三组行的图标大小、
 * 左边缘 x 坐标、垂直居中与右侧 Chevron/Switch 整列一致。
 */
@Composable
private fun PixivSettingsRow(
    title: String,
    icon: ImageVector,
    summary: String? = null,
    iconTint: Color = Color.Unspecified,
    enabled: Boolean = true,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val dark = CouiTheme.isDark
    val colors = EtaTheme.colors
    val rowClick: (() -> Unit)? = when {
        !enabled -> null
        checked != null && onCheckedChange != null -> ({ onCheckedChange(checked) })
        else -> onClick
    }
    Item(
        modifier = Modifier.fillMaxWidth(),
        icon = {
            PixivSettingsLeadingIcon(
                imageVector = icon,
                tint = iconTint,
                enabled = enabled,
            )
        },
        title = { EtaItemTitle(text = title, enabled = enabled) },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            { EtaItemSummary(text = text, enabled = enabled, maxLines = 3) }
        },
        trailing = {
            when {
                checked != null && onCheckedChange != null -> EtaSwitch(
                    checked = checked,
                    onCheckedChange = { next -> if (enabled) onCheckedChange(next) },
                    enabled = enabled,
                    dark = dark,
                )
                onClick != null -> EtaIcon(
                    imageVector = EtaIcons.ChevronForward,
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.Inline),
                    tint = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface,
                )
            }
        },
        onClick = rowClick,
        enabled = enabled,
        dark = dark,
    )
}

private val PixivSecretKeyboardOptions = KeyboardOptions(
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Ascii,
)

/**
 * 密钥显隐切换：20dp 图标与 20dp 高的点击容器不会撑高 COUI `TextField` 单行输入行，
 * 保持对话框内输入框高度与 COUI 原生 52dp 最小高度 + 浮动标题布局一致。
 */
@Composable
private fun PixivSecretVisibilityButton(
    visible: Boolean,
    enabled: Boolean,
    showDescription: String,
    hideDescription: String,
    onToggle: () -> Unit,
) {
    val colors = EtaTheme.colors
    val description = if (visible) hideDescription else showDescription
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = EtaIconSizes.ListAction)
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        EtaIcon(
            imageVector = if (visible) EtaIcons.Hide else EtaIcons.Show,
            contentDescription = null,
            tint = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface,
            modifier = Modifier.size(EtaIconSizes.ListAction),
        )
    }
}

private val PixivSecretMaskOutputTransformation = object : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val count = length
        if (count > 0) {
            replace(0, count, "•".repeat(count))
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb < 0.1) {
        String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
