package io.github.qilaiwing.eta.ui.screens.manga

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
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
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaAccountStore
import io.github.qilaiwing.eta.agent.manga.MangaConfig
import io.github.qilaiwing.eta.agent.manga.MangaConfigStore
import io.github.qilaiwing.eta.agent.manga.MangaConnectivityResult
import io.github.qilaiwing.eta.agent.manga.MangaConnectivityTester
import io.github.qilaiwing.eta.agent.manga.MangaReadingMode
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.agent.manga.MangaVaultLoadFailure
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
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class DomainDialogTarget {
    API,
    IMAGE_HOST,
}

@Composable
internal fun MangaSettingsScreen(
    context: Context,
    onBack: () -> Unit,
    onSecureInputActiveChange: (Boolean) -> Unit = {},
) {
    val appContext = remember(context) { context.applicationContext }
    val configFlow = remember(appContext) { MangaConfigStore.configFlow(appContext) }
    val config by configFlow.collectAsStateWithLifecycle()
    val accountStore = remember(appContext) { MangaAccountStore.default(appContext) }
    val accountFlow = remember(accountStore) { accountStore.accountFlow }
    val account by accountFlow.collectAsStateWithLifecycle()
    val loadFailureFlow = remember(accountStore) { accountStore.loadFailureFlow }
    val loadFailure by loadFailureFlow.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

    var usedCacheBytes by remember { mutableLongStateOf(0L) }
    var testingConnectivity by remember { mutableStateOf(false) }
    var latestTestResult by remember { mutableStateOf<MangaConnectivityResult?>(null) }

    var editingTarget by remember { mutableStateOf<DomainDialogTarget?>(null) }
    var retainedTarget by remember { mutableStateOf<DomainDialogTarget?>(null) }
    if (editingTarget != null) retainedTarget = editingTarget
    var domainTextState by remember { mutableStateOf(TextFieldState("")) }
    var domainError by remember { mutableStateOf<String?>(null) }

    var showClearCacheDialog by remember { mutableStateOf(false) }

    // 账号登录 / 登出 / 签到状态
    var showLoginDialog by remember { mutableStateOf(false) }
    var usernameState by remember { mutableStateOf(TextFieldState("")) }
    var passwordState by remember { mutableStateOf(TextFieldState("")) }
    var passwordVisible by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var checkingIn by remember { mutableStateOf(false) }
    var checkinMessage by remember { mutableStateOf<String?>(null) }
    var refreshingAccount by remember { mutableStateOf(false) }
    var retryingVault by remember { mutableStateOf(false) }

    fun clearPasswordMemory() {
        passwordState.edit { replace(0, length, "") }
        passwordVisible = false
    }

    // 登录弹窗开启期间启用 FLAG_SECURE，关闭或页面销毁立即恢复并清空内存中的密码缓冲
    DisposableEffect(showLoginDialog) {
        onSecureInputActiveChange(showLoginDialog)
        onDispose {
            onSecureInputActiveChange(false)
            if (!showLoginDialog) {
                clearPasswordMemory()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            clearPasswordMemory()
            onSecureInputActiveChange(false)
        }
    }

    LaunchedEffect(Unit) {
        usedCacheBytes = withContext(Dispatchers.IO) {
            MangaRuntime.get(appContext).usedCacheBytes()
        }
    }

    val readingModes = remember { MangaReadingMode.entries }
    val readingModeLabels = listOf(
        stringResource(R.string.manga_reading_mode_vertical),
        stringResource(R.string.manga_reading_mode_ltr),
        stringResource(R.string.manga_reading_mode_rtl),
    )
    val cacheOptionsMb = MangaConfig.CACHE_LIMIT_OPTIONS_MB
    val cacheOptionLabels = remember(cacheOptionsMb) {
        cacheOptionsMb.map { mb ->
            if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"
        }
    }
    val selectedCacheIndex = remember(config.maxDiskCacheMb) {
        cacheOptionsMb.indexOfFirst { it >= config.maxDiskCacheMb }
            .takeIf { it >= 0 } ?: cacheOptionsMb.lastIndex
    }

    val connectivitySummary = when {
        testingConnectivity -> stringResource(R.string.manga_settings_test_running)
        latestTestResult != null -> {
            val r = latestTestResult!!
            if (r.ok) {
                stringResource(
                    R.string.manga_settings_test_ok,
                    r.latencyMs,
                    r.apiDomain,
                    r.serverVersion.ifBlank { "-" },
                )
            } else {
                stringResource(R.string.manga_settings_test_failed, r.errorMessage.orEmpty())
            }
        }
        config.lastTestOk == true -> stringResource(
            R.string.manga_settings_test_ok_no_version,
            config.lastTestLatencyMs,
            config.lastTestMessage.ifBlank { "-" },
        )
        config.lastTestOk == false && config.lastTestMessage.isNotBlank() ->
            stringResource(R.string.manga_settings_test_failed, config.lastTestMessage)
        else -> stringResource(R.string.manga_settings_test_idle)
    }

    ScaffoldPage(
        title = stringResource(R.string.manga_settings_title),
        onBack = onBack,
        overlay = {
            val backdrop = currentGlassOverlayBackdrop()
            val activeTarget = retainedTarget

            // 登录禁漫账号弹窗（含 FLAG_SECURE 防截屏与密码可见性切换）
            GlassDialog(
                show = showLoginDialog,
                backdrop = backdrop,
                title = stringResource(R.string.manga_settings_account_login_dialog_title),
                summary = stringResource(R.string.manga_settings_account_login_dialog_desc),
                onDismissRequest = {
                    if (!loggingIn) {
                        clearPasswordMemory()
                        loginError = null
                        showLoginDialog = false
                    }
                },
                onDismissFinished = {
                    if (!showLoginDialog) {
                        clearPasswordMemory()
                        loginError = null
                    }
                },
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    GlassTextField(
                        state = usernameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        enabled = !loggingIn,
                        label = stringResource(R.string.manga_settings_account_username_label),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SecureTextField(
                        state = passwordState,
                        label = stringResource(R.string.manga_settings_account_password_label),
                        visible = passwordVisible,
                        enabled = !loggingIn,
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                enabled = !loggingIn,
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (passwordVisible) {
                                            R.string.manga_settings_account_hide_password
                                        } else {
                                            R.string.manga_settings_account_show_password
                                        },
                                    ),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                    loginError?.let { err ->
                        Text(
                            text = err,
                            style = MiuixTheme.textStyles.footnote1,
                            color = StatusError,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    DialogActions(
                        confirmText = stringResource(
                            if (loggingIn) {
                                R.string.manga_settings_account_login_submitting
                            } else {
                                R.string.manga_settings_account_login_submit
                            },
                        ),
                        cancelEnabled = !loggingIn,
                        confirmEnabled = !loggingIn,
                        onCancel = {
                            if (!loggingIn) {
                                clearPasswordMemory()
                                loginError = null
                                showLoginDialog = false
                            }
                        },
                        onConfirm = {
                            if (loggingIn) return@DialogActions
                            val rawUser = usernameState.text.toString().trim()
                            val rawPass = passwordState.text.toString()
                            if (rawUser.isEmpty() || rawPass.isEmpty()) {
                                loginError = appContext.getString(R.string.manga_settings_account_login_empty_error)
                                return@DialogActions
                            }
                            // 提交瞬间立即清空密码输入态内存，绝不留存
                            clearPasswordMemory()
                            loginError = null
                            loggingIn = true
                            coroutineScope.launch {
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        MangaRuntime.get(appContext).login(rawUser, rawPass)
                                    }
                                }
                                loggingIn = false
                                result.fold(
                                    onSuccess = { loggedAccount ->
                                        checkinMessage = null
                                        showLoginDialog = false
                                        Toast.makeText(
                                            appContext,
                                            appContext.getString(
                                                R.string.manga_settings_account_login_success,
                                                loggedAccount.username,
                                            ),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        loginError = err.message ?: appContext.getString(R.string.manga_settings_account_login_failed)
                                    },
                                )
                            }
                        },
                    )
                }
            }

            // 退出登录二次确认弹窗
            GlassDialog(
                show = showLogoutDialog,
                backdrop = backdrop,
                title = stringResource(R.string.manga_settings_account_logout_confirm_title),
                summary = stringResource(R.string.manga_settings_account_logout_confirm_msg),
                onDismissRequest = { showLogoutDialog = false },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.manga_settings_account_logout_title),
                    destructive = true,
                    onCancel = { showLogoutDialog = false },
                    onConfirm = {
                        showLogoutDialog = false
                        checkinMessage = null
                        coroutineScope.launch {
                            withContext(NonCancellable + Dispatchers.IO) {
                                MangaRuntime.get(appContext).logout()
                            }
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.manga_settings_account_logged_out),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }

            // 自定义 API / 图床域名弹窗
            GlassDialog(
                show = editingTarget != null,
                backdrop = backdrop,
                title = stringResource(
                    if (activeTarget == DomainDialogTarget.IMAGE_HOST) {
                        R.string.manga_settings_custom_image_title
                    } else {
                        R.string.manga_settings_custom_api_title
                    },
                ),
                summary = stringResource(
                    if (activeTarget == DomainDialogTarget.IMAGE_HOST) {
                        R.string.manga_settings_custom_image_desc
                    } else {
                        R.string.manga_settings_custom_api_desc
                    },
                ),
                onDismissRequest = { editingTarget = null },
                onDismissFinished = {
                    if (editingTarget == null) {
                        retainedTarget = null
                        domainError = null
                    }
                },
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    GlassTextField(
                        state = domainTextState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = stringResource(
                            if (activeTarget == DomainDialogTarget.IMAGE_HOST) {
                                R.string.manga_settings_custom_image_hint
                            } else {
                                R.string.manga_settings_custom_api_hint
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (activeTarget == DomainDialogTarget.API) {
                        Text(
                            text = stringResource(R.string.manga_settings_custom_api_security_note),
                            style = MiuixTheme.textStyles.footnote1,
                            color = StatusWarning,
                        )
                    }
                    domainError?.let { err ->
                        Text(
                            text = err,
                            style = MiuixTheme.textStyles.footnote1,
                            color = StatusError,
                        )
                    }
                    if (domainTextState.text.isNotBlank()) {
                        GlassDialogButton(
                            onClick = {
                                val target = editingTarget ?: return@GlassDialogButton
                                MangaConfigStore.update(appContext) { cur ->
                                    if (target == DomainDialogTarget.API) {
                                        cur.copy(customApiDomain = "")
                                    } else {
                                        cur.copy(customImageHost = "")
                                    }
                                }
                                editingTarget = null
                            },
                            role = GlassDialogButtonRole.Normal,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.manga_settings_clear_override),
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    DialogActions(
                        confirmText = stringResource(R.string.action_save),
                        onCancel = { editingTarget = null },
                        onConfirm = {
                            val target = editingTarget ?: return@DialogActions
                            val raw = domainTextState.text.toString()
                            val validation = MangaConfig.validateOrigin(raw)
                            validation.fold(
                                onSuccess = { normalized ->
                                    MangaConfigStore.update(appContext) { cur ->
                                        if (target == DomainDialogTarget.API) {
                                            cur.copy(customApiDomain = normalized)
                                        } else {
                                            cur.copy(customImageHost = normalized)
                                        }
                                    }
                                    domainError = null
                                    editingTarget = null
                                },
                                onFailure = { err ->
                                    domainError = err.message
                                },
                            )
                        },
                    )
                }
            }

            // 清理漫画缓存确认弹窗
            GlassDialog(
                show = showClearCacheDialog,
                backdrop = backdrop,
                title = stringResource(R.string.manga_settings_cache_clear_confirm_title),
                summary = stringResource(R.string.manga_settings_cache_clear_confirm_msg),
                onDismissRequest = { showClearCacheDialog = false },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.manga_settings_cache_clear_title),
                    destructive = true,
                    onCancel = { showClearCacheDialog = false },
                    onConfirm = {
                        showClearCacheDialog = false
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                MangaRuntime.get(appContext).clearAllCaches()
                            }
                            usedCacheBytes = 0L
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.manga_settings_cache_cleared),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }
        },
    ) {
        item(key = "section_account") {
            SmallTitle(text = stringResource(R.string.manga_settings_group_account))
            MangaSettingsCard {
                val acc = account
                when {
                    acc == null -> {
                        if (loadFailure == MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR) {
                            BasicComponent(
                                title = stringResource(R.string.manga_settings_account_vault_unavailable_title),
                                summary = stringResource(R.string.manga_settings_account_vault_unavailable_summary),
                                startAction = {
                                    MangaSettingsIcon(
                                        icon = Icons.Rounded.WarningAmber,
                                        tint = StatusWarning,
                                    )
                                },
                                enabled = !retryingVault,
                                onClick = {
                                    if (retryingVault) return@BasicComponent
                                    retryingVault = true
                                    coroutineScope.launch {
                                        val restored = withContext(Dispatchers.IO) {
                                            MangaRuntime.get(appContext).retryRestoreSessionFromStore()
                                        }
                                        retryingVault = false
                                        Toast.makeText(
                                            appContext,
                                            appContext.getString(
                                                if (restored) {
                                                    R.string.manga_settings_account_vault_retry_ok
                                                } else {
                                                    R.string.manga_settings_account_vault_retry_failed
                                                },
                                            ),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            )
                        }
                        ArrowPreference(
                            title = stringResource(R.string.manga_settings_account_login_title),
                            summary = stringResource(R.string.manga_settings_account_login_summary),
                            startAction = { MangaSettingsIcon(Icons.AutoMirrored.Rounded.Login) },
                            onClick = {
                                usernameState = TextFieldState("")
                                clearPasswordMemory()
                                loginError = null
                                showLoginDialog = true
                            },
                        )
                    }
                    acc.expired -> {
                        ArrowPreference(
                            title = stringResource(
                                R.string.manga_settings_account_expired_title,
                                acc.username.ifBlank { "JM#${acc.uid}" },
                            ),
                            summary = stringResource(R.string.manga_settings_account_expired_summary),
                            startAction = {
                                MangaSettingsIcon(
                                    icon = Icons.Rounded.WarningAmber,
                                    tint = StatusWarning,
                                )
                            },
                            onClick = {
                                usernameState = TextFieldState(acc.username)
                                clearPasswordMemory()
                                loginError = null
                                showLoginDialog = true
                            },
                        )
                        BasicComponent(
                            title = stringResource(R.string.manga_settings_account_logout_title),
                            summary = stringResource(R.string.manga_settings_account_logout_summary),
                            startAction = { MangaSettingsIcon(Icons.AutoMirrored.Rounded.Logout) },
                            onClick = { showLogoutDialog = true },
                        )
                    }
                    else -> {
                        BasicComponent(
                            title = acc.username.ifBlank { "JM#${acc.uid}" },
                            summary = stringResource(
                                R.string.manga_settings_account_profile_summary,
                                acc.level,
                                acc.coin,
                                acc.albumFavorites,
                                acc.albumFavoritesMax,
                            ),
                            startAction = {
                                MangaSettingsIcon(
                                    icon = Icons.Rounded.AccountCircle,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                        )
                        BasicComponent(
                            title = stringResource(R.string.manga_settings_account_checkin_title),
                            summary = when {
                                checkingIn -> stringResource(R.string.manga_settings_account_checkin_running)
                                !checkinMessage.isNullOrBlank() -> checkinMessage!!
                                else -> stringResource(R.string.manga_settings_account_checkin_summary)
                            },
                            startAction = { MangaSettingsIcon(Icons.Rounded.EventAvailable) },
                            enabled = !checkingIn,
                            onClick = {
                                if (checkingIn) return@BasicComponent
                                checkingIn = true
                                coroutineScope.launch {
                                    val res = runCatching {
                                        withContext(Dispatchers.IO) {
                                            MangaRuntime.get(appContext).dailyCheckin()
                                        }
                                    }
                                    checkingIn = false
                                    res.fold(
                                        onSuccess = { chk ->
                                            checkinMessage = chk.message
                                            Toast.makeText(appContext, chk.message, Toast.LENGTH_SHORT).show()
                                            // 签到刚刚验证过登录态有效，此处仅尽力刷新金币与经验值，绝不因偶发波动反标会话过期
                                            launch(Dispatchers.IO) {
                                                runCatching {
                                                    MangaRuntime.get(appContext)
                                                        .refreshAccount(markExpiredOnAuthFailure = false)
                                                }
                                            }
                                        },
                                        onFailure = { err ->
                                            val errText = err.message ?: appContext.getString(R.string.manga_settings_account_checkin_failed)
                                            checkinMessage = errText
                                            Toast.makeText(appContext, errText, Toast.LENGTH_SHORT).show()
                                        },
                                    )
                                }
                            },
                        )
                        BasicComponent(
                            title = stringResource(R.string.manga_settings_account_refresh_title),
                            summary = stringResource(R.string.manga_settings_account_refresh_summary),
                            startAction = { MangaSettingsIcon(Icons.Rounded.Refresh) },
                            enabled = !refreshingAccount,
                            onClick = {
                                if (refreshingAccount) return@BasicComponent
                                refreshingAccount = true
                                coroutineScope.launch {
                                    val res = runCatching {
                                        withContext(Dispatchers.IO) {
                                            MangaRuntime.get(appContext).refreshAccount()
                                        }
                                    }
                                    refreshingAccount = false
                                    res.fold(
                                        onSuccess = {
                                            Toast.makeText(
                                                appContext,
                                                appContext.getString(R.string.manga_settings_account_refresh_done),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(
                                                appContext,
                                                err.message ?: appContext.getString(R.string.manga_settings_account_refresh_failed),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                    )
                                }
                            },
                        )
                        BasicComponent(
                            title = stringResource(R.string.manga_settings_account_logout_title),
                            summary = stringResource(R.string.manga_settings_account_logout_summary),
                            startAction = {
                                MangaSettingsIcon(
                                    icon = Icons.AutoMirrored.Rounded.Logout,
                                    tint = StatusError,
                                )
                            },
                            onClick = { showLogoutDialog = true },
                        )
                    }
                }
            }
        }

        item(key = "section_network") {
            SmallTitle(text = stringResource(R.string.manga_settings_group_network))
            MangaSettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.manga_settings_custom_api_title),
                    summary = config.customApiDomain.ifBlank {
                        stringResource(R.string.manga_settings_custom_api_empty)
                    },
                    startAction = { MangaSettingsIcon(Icons.Rounded.Cloud) },
                    onClick = {
                        domainTextState = TextFieldState(config.customApiDomain)
                        domainError = null
                        editingTarget = DomainDialogTarget.API
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.manga_settings_custom_image_title),
                    summary = config.customImageHost.ifBlank {
                        stringResource(R.string.manga_settings_custom_image_empty)
                    },
                    startAction = { MangaSettingsIcon(Icons.Rounded.Image) },
                    onClick = {
                        domainTextState = TextFieldState(config.customImageHost)
                        domainError = null
                        editingTarget = DomainDialogTarget.IMAGE_HOST
                    },
                )
                BasicComponent(
                    title = stringResource(R.string.manga_settings_test_title),
                    summary = connectivitySummary,
                    startAction = { MangaSettingsIcon(Icons.Rounded.NetworkCheck) },
                    enabled = !testingConnectivity,
                    onClick = {
                        if (testingConnectivity) return@BasicComponent
                        testingConnectivity = true
                        coroutineScope.launch {
                            val result = MangaConnectivityTester.testAndRecord(appContext)
                            latestTestResult = result
                            testingConnectivity = false
                        }
                    },
                )
            }
        }

        item(key = "section_reading") {
            val backdrop = currentGlassOverlayBackdrop()
            SmallTitle(text = stringResource(R.string.manga_settings_group_reading))
            MangaSettingsCard {
                GlassDropdownPreference(
                    title = stringResource(R.string.manga_settings_reading_mode_title),
                    items = readingModeLabels,
                    selectedIndex = config.readingModeEnum.ordinal,
                    backdrop = backdrop,
                    onSelectedIndexChange = { idx ->
                        readingModes.getOrNull(idx)?.let { mode ->
                            MangaConfigStore.update(appContext) {
                                it.copy(defaultReadingMode = mode.wireValue)
                            }
                        }
                    },
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.manga_settings_cache_limit_title),
                    items = cacheOptionLabels,
                    selectedIndex = selectedCacheIndex,
                    backdrop = backdrop,
                    onSelectedIndexChange = { idx ->
                        cacheOptionsMb.getOrNull(idx)?.let { mb ->
                            MangaConfigStore.update(appContext) {
                                it.copy(maxDiskCacheMb = mb)
                            }
                            coroutineScope.launch {
                                val updatedBytes = withContext(Dispatchers.IO) {
                                    val repo = MangaRuntime.get(appContext)
                                    repo.diskCache.evictToLimit()
                                    repo.usedCacheBytes()
                                }
                                usedCacheBytes = updatedBytes
                            }
                        }
                    },
                )
                BasicComponent(
                    title = stringResource(R.string.manga_settings_cache_clear_title),
                    summary = stringResource(
                        R.string.manga_settings_cache_used,
                        formatByteSize(usedCacheBytes),
                    ),
                    startAction = { MangaSettingsIcon(Icons.Rounded.CleaningServices) },
                    onClick = { showClearCacheDialog = true },
                )
            }
        }
    }
}

@Composable
private fun MangaSettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        content()
    }
}

@Composable
private fun MangaSettingsIcon(
    icon: ImageVector,
    tint: Color = MiuixTheme.colorScheme.onBackground,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier
            .padding(end = 8.dp)
            .size(24.dp),
        tint = tint,
    )
}

private fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
