package io.github.qilaiwing.eta.ui.screens.providers

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.ProviderAuthModes
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun ProviderAccountControls(
    state: ProviderLoginState,
    authMode: String,
    enabled: Boolean,
    browserError: String?,
    onOpenBrowser: () -> Unit,
    onManageUsage: () -> Unit,
    onLogin: () -> Unit,
    onDisconnect: () -> Unit,
    onCancel: () -> Unit,
) {
    val prompt = state.prompt
    val account = state.account
    val loggedIn = account != null && !account.needsReauthentication
    val needsLogin = !loggedIn || !account.planEnabled
    val brand = if (authMode == ProviderAuthModes.XAI_GROK) "Grok" else "Codex"
    val title = account?.email ?: account?.displayName ?: stringResource(R.string.provider_i18n_account_title, brand)
    val summary = browserError ?: state.message ?: when (state.phase) {
        ProviderLoginPhase.Loading -> stringResource(R.string.provider_i18n_login_loading)
        ProviderLoginPhase.Saving -> stringResource(R.string.provider_i18n_login_saving)
        ProviderLoginPhase.Disconnecting -> stringResource(R.string.provider_i18n_login_disconnecting)
        ProviderLoginPhase.Authorizing -> stringResource(
            if (prompt == null) R.string.provider_i18n_login_preparing else R.string.provider_i18n_login_browser_prompt,
        )
        ProviderLoginPhase.SyncingModels -> stringResource(R.string.provider_i18n_login_syncing_models)
        ProviderLoginPhase.Idle -> when {
            account == null -> stringResource(
                if (authMode == ProviderAuthModes.OPENAI_CHATGPT) {
                    R.string.provider_i18n_login_chatgpt_hint
                } else {
                    R.string.provider_i18n_login_grok_hint
                },
            )
            account.needsReauthentication -> stringResource(R.string.provider_i18n_login_reauth)
            !account.planEnabled -> stringResource(R.string.provider_i18n_login_plan_disabled)
            authMode == ProviderAuthModes.OPENAI_CHATGPT -> stringResource(R.string.provider_i18n_logged_in_codex)
            else -> stringResource(R.string.provider_i18n_logged_in_grok)
        }
    }
    val openBrowserText = stringResource(R.string.provider_i18n_open_browser)
    val cancelText = stringResource(R.string.action_cancel)
    val loginActionText = if (loggedIn) {
        stringResource(R.string.provider_i18n_reauthorize)
    } else {
        stringResource(R.string.provider_i18n_sign_in_with, brand)
    }
    val manageUsageText = stringResource(R.string.provider_i18n_manage_usage)
    val signOutText = stringResource(R.string.provider_i18n_sign_out)

    Item(
        modifier = Modifier.fillMaxWidth(),
        title = { EtaItemTitle(text = title) },
        summary = {
            EtaItemSummary(
                text = summary,
                color = EtaTheme.colors.onSurfaceVariantSummary,
            )
        },
        dark = CouiTheme.isDark,
    )
    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        prompt?.userCode?.let { userCode ->
            SelectionContainer {
                EtaText(
                    text = userCode,
                    style = EtaTheme.textStyles.headline1,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.isBusy) {
                if (prompt != null) {
                    EtaButton(
                        onClick = onOpenBrowser,
                        modifier = Modifier.weight(1f),
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = openBrowserText, kind = CouiTextKind.Button)
                    }
                }
                if (state.phase in setOf(ProviderLoginPhase.Saving, ProviderLoginPhase.Authorizing, ProviderLoginPhase.SyncingModels)) {
                    EtaButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = cancelText, kind = CouiTextKind.Button)
                    }
                }
            } else {
                if (needsLogin) {
                    EtaButton(
                        onClick = onLogin,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        style = CouiButtonStyle.Primary,
                    ) {
                        Text(text = loginActionText, kind = CouiTextKind.Button)
                    }
                } else if (authMode == ProviderAuthModes.OPENAI_CHATGPT) {
                    EtaButton(
                        onClick = onManageUsage,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = manageUsageText, kind = CouiTextKind.Button)
                    }
                }
                if (loggedIn) {
                    EtaButton(
                        onClick = onDisconnect,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = signOutText, kind = CouiTextKind.Button)
                    }
                }
            }
        }
    }
}

internal fun openProviderAccountLink(context: Context, url: String): String? = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    null
} catch (_: ActivityNotFoundException) {
    context.getString(R.string.provider_i18n_no_browser)
} catch (_: SecurityException) {
    context.getString(R.string.provider_i18n_cannot_open_browser)
}
