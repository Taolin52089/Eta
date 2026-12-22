package io.github.qilaiwing.eta.ui.screens.pixiv

import android.app.Activity
import android.content.Context
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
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
import io.github.qilaiwing.eta.ui.screens.browser.AgentBrowserActivity
import io.github.qilaiwing.eta.ui.components.DialogActions
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.SecureTextField
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.currentGlassOverlayBackdrop
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
            val backdrop = currentGlassOverlayBackdrop()

            // 手动 refresh_token 登录兜底弹窗
            GlassDialog(
                show = showTokenDialog,
                backdrop = backdrop,
                title = stringResource(R.string.pixiv_settings_token_dialog_title),
                summary = stringResource(R.string.pixiv_settings_token_dialog_desc),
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
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SecureTextField(
                        state = tokenState,
                        label = stringResource(R.string.pixiv_settings_token_hint),
                        visible = tokenVisible,
                        enabled = !tokenSubmitting,
                        trailingIcon = {
                            IconButton(
                                onClick = { tokenVisible = !tokenVisible },
                                enabled = !tokenSubmitting,
                            ) {
                                Icon(
                                    imageVector = if (tokenVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                    tokenError?.let { err ->
                        Text(
                            text = err,
                            style = MiuixTheme.textStyles.footnote1,
                            color = StatusError,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    DialogActions(
                        confirmText = stringResource(R.string.pixiv_common_confirm),
                        cancelEnabled = !tokenSubmitting,
                        confirmEnabled = !tokenSubmitting,
                        onCancel = {
                            if (!tokenSubmitting) {
                                clearTokenMemory()
                                tokenError = null
                                showTokenDialog = false
                            }
                        },
                        onConfirm = {
                            if (tokenSubmitting) return@DialogActions
                            val rawToken = tokenState.text.toString().trim()
                            if (rawToken.isEmpty()) {
                                tokenError = appContext.getString(R.string.pixiv_settings_token_hint)
                                return@DialogActions
                            }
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
                        },
                    )
                }
            }

            // 退出登录确认弹窗
            GlassDialog(
                show = showLogoutDialog,
                backdrop = backdrop,
                title = stringResource(R.string.pixiv_settings_logout_confirm_title),
                summary = stringResource(R.string.pixiv_settings_logout_confirm_desc),
                onDismissRequest = { showLogoutDialog = false },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.pixiv_settings_logout_title),
                    destructive = true,
                    onCancel = { showLogoutDialog = false },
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
                )
            }

            // 清理缓存确认弹窗
            GlassDialog(
                show = showClearCacheDialog,
                backdrop = backdrop,
                title = stringResource(R.string.pixiv_settings_cache_clear_title),
                summary = stringResource(
                    R.string.pixiv_settings_cache_usage,
                    formatBytes(usedCacheBytes),
                    config.cacheLimitMb,
                ),
                onDismissRequest = { showClearCacheDialog = false },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.pixiv_common_confirm),
                    destructive = true,
                    onCancel = { showClearCacheDialog = false },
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
                )
            }
        },
    ) {
        // 1. 账号与认证
        item(key = "section_account") {
            SmallTitle(text = stringResource(R.string.pixiv_settings_group_account))
            PixivSettingsCard {
                val acc = account
                when {
                    acc == null -> {
                        BasicComponent(
                            title = stringResource(R.string.pixiv_settings_account_logged_out),
                            summary = stringResource(R.string.pixiv_settings_account_logged_out_summary),
                            startAction = { PixivSettingsIcon(Icons.Rounded.AccountCircle) },
                        )
                    }
                    acc.expired -> {
                        BasicComponent(
                            title = acc.name.ifBlank { acc.account.ifBlank { "Pixiv #${acc.userId}" } },
                            summary = stringResource(R.string.pixiv_settings_account_expired),
                            startAction = { PixivSettingsIcon(Icons.Rounded.WarningAmber, tint = StatusWarning) },
                        )
                    }
                    else -> {
                        val baseTitle = acc.name.ifBlank { acc.account.ifBlank { "Pixiv #${acc.userId}" } }
                        val titleWithBadge = if (acc.isPremium) {
                            "$baseTitle · ${stringResource(R.string.pixiv_settings_account_premium_badge)}"
                        } else {
                            baseTitle
                        }
                        BasicComponent(
                            title = titleWithBadge,
                            summary = stringResource(
                                R.string.pixiv_settings_account_logged_in_summary,
                                acc.userId.ifBlank { "-" },
                                acc.account.ifBlank { "-" },
                            ),
                            startAction = {
                                PixivSettingsIcon(
                                    Icons.Rounded.AccountCircle,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                        )
                    }
                }

                ArrowPreference(
                    title = stringResource(R.string.pixiv_settings_login_webview_title),
                    summary = stringResource(R.string.pixiv_settings_login_webview_summary),
                    startAction = { PixivSettingsIcon(Icons.AutoMirrored.Rounded.Login) },
                    enabled = !exchangingCode,
                    onClick = {
                        if (exchangingCode) return@ArrowPreference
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
                    },
                )

                ArrowPreference(
                    title = stringResource(R.string.pixiv_settings_login_token_title),
                    summary = stringResource(R.string.pixiv_settings_login_token_summary),
                    startAction = { PixivSettingsIcon(Icons.Rounded.Key) },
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

                ArrowPreference(
                    title = stringResource(R.string.pixiv_settings_test_title),
                    summary = testSummary,
                    startAction = { PixivSettingsIcon(Icons.Rounded.NetworkCheck) },
                    enabled = !testingConnection,
                    onClick = {
                        if (testingConnection) return@ArrowPreference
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
                    },
                )

                if (acc != null) {
                    ArrowPreference(
                        title = stringResource(R.string.pixiv_settings_logout_title),
                        summary = stringResource(R.string.pixiv_settings_logout_summary),
                        startAction = { PixivSettingsIcon(Icons.AutoMirrored.Rounded.Logout, tint = StatusError) },
                        onClick = { showLogoutDialog = true },
                    )
                }
            }
        }

        // 3. 内容与浏览偏好
        item(key = "section_preferences") {
            val backdrop = currentGlassOverlayBackdrop()
            SmallTitle(text = stringResource(R.string.pixiv_settings_group_preferences))
            PixivSettingsCard {
                SwitchPreference(
                    title = stringResource(R.string.pixiv_settings_hide_r18_title),
                    summary = stringResource(R.string.pixiv_settings_hide_r18_summary),
                    startAction = { PixivSettingsIcon(Icons.Rounded.Shield) },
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
                GlassDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_quality_title),
                    items = qualityOptions,
                    selectedIndex = qualityIndex,
                    backdrop = backdrop,
                    startAction = { PixivSettingsIcon(Icons.Rounded.HighQuality) },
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
                GlassDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_restrict_title),
                    items = restrictOptions,
                    selectedIndex = restrictIndex,
                    backdrop = backdrop,
                    startAction = { PixivSettingsIcon(Icons.Rounded.BookmarkBorder) },
                    onSelectedIndexChange = { idx ->
                        val next = if (idx == 1) PixivBookmarkRestrict.PUBLIC else PixivBookmarkRestrict.PRIVATE
                        PixivConfigStore.update(appContext) { it.copy(bookmarkRestrict = next) }
                    },
                )
            }
        }

        // 4. 缓存管理
        item(key = "section_cache") {
            val backdrop = currentGlassOverlayBackdrop()
            SmallTitle(text = stringResource(R.string.pixiv_settings_group_cache))
            PixivSettingsCard {
                val limitOptions = PixivConfig.CACHE_LIMIT_OPTIONS_MB.map { "$it MB" }
                val selectedLimitIndex = PixivConfig.CACHE_LIMIT_OPTIONS_MB
                    .indexOf(config.cacheLimitMb)
                    .takeIf { it >= 0 } ?: 2
                GlassDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_cache_limit_title),
                    items = limitOptions,
                    selectedIndex = selectedLimitIndex,
                    backdrop = backdrop,
                    startAction = { PixivSettingsIcon(Icons.Rounded.Storage) },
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

                ArrowPreference(
                    title = stringResource(R.string.pixiv_settings_cache_clear_title),
                    summary = stringResource(
                        R.string.pixiv_settings_cache_usage,
                        formatBytes(usedCacheBytes),
                        config.cacheLimitMb,
                    ),
                    startAction = { PixivSettingsIcon(Icons.Rounded.CleaningServices) },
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

@Composable
private fun PixivSettingsCard(content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        content()
    }
}

@Composable
private fun PixivSettingsIcon(
    imageVector: ImageVector,
    tint: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.padding(end = 12.dp).size(22.dp),
    )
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
