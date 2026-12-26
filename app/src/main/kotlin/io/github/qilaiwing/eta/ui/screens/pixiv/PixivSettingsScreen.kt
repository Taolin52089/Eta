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
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.style.TextOverflow
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.ui.screens.browser.AgentBrowserActivity
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.SecureTextField
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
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
                    SecureTextField(
                        state = tokenState,
                        label = stringResource(R.string.pixiv_settings_token_hint),
                        visible = tokenVisible,
                        enabled = !tokenSubmitting,
                        trailingIcon = {
                            EtaIconButton(
                                onClick = { tokenVisible = !tokenVisible },
                                enabled = !tokenSubmitting,
                            ) {
                                EtaIcon(
                                    imageVector = if (tokenVisible) {
                                        EtaIcons.Hide
                                    } else {
                                        EtaIcons.Show
                                    },
                                    contentDescription = null,
                                    tint = EtaTheme.colors.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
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
                            icon = Icons.Rounded.AccountCircle,
                        )
                    }
                    acc.expired -> {
                        PixivSettingsRow(
                            title = acc.name.ifBlank { acc.account.ifBlank { "Pixiv #${acc.userId}" } },
                            summary = stringResource(R.string.pixiv_settings_account_expired),
                            icon = Icons.Rounded.WarningAmber,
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
                            icon = Icons.Rounded.AccountCircle,
                            iconTint = EtaTheme.colors.primary,
                        )
                    }
                }

                EtaDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_login_webview_title),
                    summary = stringResource(R.string.pixiv_settings_login_webview_summary),
                    icon = Icons.AutoMirrored.Rounded.Login,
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

                EtaDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_login_token_title),
                    summary = stringResource(R.string.pixiv_settings_login_token_summary),
                    icon = Icons.Rounded.Key,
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

                EtaDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_test_title),
                    summary = testSummary,
                    icon = Icons.Rounded.NetworkCheck,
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
                    EtaDivider()
                    PixivSettingsRow(
                        title = stringResource(R.string.pixiv_settings_logout_title),
                        summary = stringResource(R.string.pixiv_settings_logout_summary),
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        iconTint = StatusError,
                        onClick = { showLogoutDialog = true },
                    )
                }
            }
        }

        // 3. 内容与浏览偏好
        item(key = "section_preferences") {
            EtaSettingsGroup(title = stringResource(R.string.pixiv_settings_group_preferences)) {
                EtaSwitchItem(
                    title = stringResource(R.string.pixiv_settings_hide_r18_title),
                    summary = stringResource(R.string.pixiv_settings_hide_r18_summary),
                    icon = Icons.Rounded.Shield,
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
                EtaDivider()
                EtaDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_quality_title),
                    items = qualityOptions.map { EtaDropdownItem(text = it) },
                    selectedIndex = qualityIndex,
                    startAction = { PixivSettingsLeadingIcon(Icons.Rounded.HighQuality) },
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
                EtaDivider()
                EtaDropdownPreference(
                    title = stringResource(R.string.pixiv_settings_restrict_title),
                    items = restrictOptions.map { EtaDropdownItem(text = it) },
                    selectedIndex = restrictIndex,
                    startAction = { PixivSettingsLeadingIcon(Icons.Rounded.BookmarkBorder) },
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
                    startAction = { PixivSettingsLeadingIcon(Icons.Rounded.Storage) },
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

                EtaDivider()
                PixivSettingsRow(
                    title = stringResource(R.string.pixiv_settings_cache_clear_title),
                    summary = stringResource(
                        R.string.pixiv_settings_cache_usage,
                        formatBytes(usedCacheBytes),
                        config.cacheLimitMb,
                    ),
                    icon = Icons.Rounded.CleaningServices,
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
private fun PixivSettingsLeadingIcon(
    imageVector: ImageVector,
    tint: Color = Color.Unspecified,
) {
    val colors = EtaTheme.colors
    EtaIcon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint.takeIf { it.isSpecified } ?: colors.onSurfaceVariantActions,
        modifier = Modifier.padding(end = 12.dp).size(22.dp),
    )
}

@Composable
private fun PixivSettingsRow(
    title: String,
    icon: ImageVector,
    summary: String? = null,
    iconTint: Color = Color.Unspecified,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val dark = CouiTheme.isDark
    val colors = EtaTheme.colors
    val resolvedTint = iconTint.takeIf { it.isSpecified }
        ?: if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface
    Item(
        modifier = Modifier.fillMaxWidth(),
        icon = {
            EtaIcon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = resolvedTint,
            )
        },
        title = {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.onSurface else colors.disabledOnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            {
                CouiText(
                    text = text,
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailing = {
            if (onClick != null) {
                EtaIcon(
                    imageVector = EtaIcons.ChevronForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface,
                )
            }
        },
        onClick = if (enabled) onClick else null,
        enabled = enabled,
        dark = dark,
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
