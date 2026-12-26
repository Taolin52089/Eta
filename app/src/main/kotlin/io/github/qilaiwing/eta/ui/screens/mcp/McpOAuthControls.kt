package io.github.qilaiwing.eta.ui.screens.mcp

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.McpAuthorizationType
import io.github.qilaiwing.eta.data.model.McpOAuthCredential
import io.github.qilaiwing.eta.ui.components.ChoiceChip
import io.github.qilaiwing.eta.ui.components.SecretVisibilityToggleButton
import io.github.qilaiwing.eta.ui.components.SecureTextField
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTextFieldSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme

private val OAuthAsciiKeyboardOptions = KeyboardOptions(
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Ascii,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun McpAuthModeSelector(
    selectedMode: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        McpAuthorizationType.NONE to stringResource(R.string.mcp_auth_mode_none),
        McpAuthorizationType.BEARER to stringResource(R.string.mcp_auth_mode_bearer),
        McpAuthorizationType.OAUTH to stringResource(R.string.mcp_auth_mode_oauth),
    )
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (mode, label) ->
            ChoiceChip(
                text = label,
                selected = selectedMode == mode,
                enabled = enabled,
                onClick = { onSelect(mode) },
            )
        }
    }
}

@Composable
internal fun McpOAuthAdvancedFields(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    clientIdState: TextFieldState,
    clientSecretState: TextFieldState,
    scopeState: TextFieldState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onToggleExpanded)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            EtaText(
                text = stringResource(R.string.mcp_oauth_advanced_options),
                style = EtaTheme.textStyles.footnote1.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = EtaTheme.colors.primary,
            )
            EtaIcon(
                imageVector = if (expanded) EtaIcons.CollapseList else EtaIcons.ExpandList,
                contentDescription = null,
                modifier = Modifier.size(EtaIconSizes.Meta),
                tint = EtaTheme.colors.primary,
            )
        }
        if (expanded) {
            EtaText(
                text = stringResource(R.string.mcp_oauth_advanced_summary),
                style = EtaTheme.textStyles.footnote1,
                color = EtaTheme.colors.onSurfaceVariantSummary,
            )
            McpOAuthOverrideInputs(
                clientIdState = clientIdState,
                clientSecretState = clientSecretState,
                scopeState = scopeState,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun McpOAuthOverrideInputs(
    clientIdState: TextFieldState,
    clientSecretState: TextFieldState,
    scopeState: TextFieldState,
    enabled: Boolean,
) {
    var secretVisible by remember { mutableStateOf(false) }
    EtaTextFieldSurface(modifier = Modifier.fillMaxWidth()) {
        TextField(
            state = clientIdState,
            title = stringResource(R.string.mcp_oauth_client_id_optional),
            keyboardOptions = OAuthAsciiKeyboardOptions,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 1,
        )
    }
    SecureTextField(
        state = clientSecretState,
        label = stringResource(R.string.mcp_oauth_client_secret_optional),
        keyboardOptions = OAuthAsciiKeyboardOptions,
        enabled = enabled,
        visible = secretVisible,
        trailingIcon = {
            SecretVisibilityToggleButton(
                visible = secretVisible,
                enabled = enabled,
                onToggle = { secretVisible = !secretVisible },
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
    EtaTextFieldSurface(modifier = Modifier.fillMaxWidth()) {
        TextField(
            state = scopeState,
            title = stringResource(R.string.mcp_oauth_scope_optional),
            keyboardOptions = OAuthAsciiKeyboardOptions,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 1,
        )
    }
}

@Composable
internal fun McpOAuthAccountControls(
    credential: McpOAuthCredential?,
    authorizing: Boolean,
    pendingAuthUrl: String?,
    statusError: String?,
    enabled: Boolean,
    onAuthorize: () -> Unit,
    onClear: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCancel: () -> Unit,
) {
    val authorized = credential?.isAuthorized == true
    val needsReauth = credential?.needsReauthorization == true
    val summary = statusError ?: when {
        authorizing -> stringResource(
            if (pendingAuthUrl != null) R.string.mcp_oauth_waiting_browser else R.string.mcp_oauth_discovering,
        )
        authorized -> {
            val scope = credential.scope.orEmpty().trim()
            if (scope.isNotEmpty()) {
                stringResource(R.string.mcp_oauth_status_authorized_scope, scope)
            } else {
                stringResource(R.string.mcp_oauth_status_authorized)
            }
        }
        needsReauth -> stringResource(R.string.mcp_oauth_status_reauth)
        else -> stringResource(R.string.mcp_oauth_status_unauthorized)
    }

    Item(
        modifier = Modifier.fillMaxWidth(),
        title = { EtaItemTitle(text = stringResource(R.string.mcp_oauth_status_title)) },
        summary = {
            EtaItemSummary(
                text = summary,
                color = EtaTheme.colors.onSurfaceVariantSummary,
            )
        },
        dark = CouiTheme.isDark,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (authorizing) {
            EtaButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f),
                style = CouiButtonStyle.Secondary,
            ) {
                Text(text = stringResource(R.string.action_cancel), kind = CouiTextKind.Button)
            }
            if (pendingAuthUrl != null) {
                EtaButton(
                    onClick = onOpenBrowser,
                    modifier = Modifier.weight(1f),
                    style = CouiButtonStyle.Primary,
                ) {
                    Text(text = stringResource(R.string.mcp_oauth_open_browser), kind = CouiTextKind.Button)
                }
            }
        } else if (authorized) {
            EtaButton(
                onClick = onClear,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                style = CouiButtonStyle.Secondary,
            ) {
                Text(text = stringResource(R.string.mcp_oauth_action_clear), kind = CouiTextKind.Button)
            }
            EtaButton(
                onClick = onAuthorize,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                style = CouiButtonStyle.Secondary,
            ) {
                Text(text = stringResource(R.string.mcp_oauth_action_reauthorize), kind = CouiTextKind.Button)
            }
        } else {
            EtaButton(
                onClick = onAuthorize,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                style = CouiButtonStyle.Primary,
            ) {
                Text(
                    text = stringResource(
                        if (needsReauth) R.string.mcp_oauth_action_reauthorize else R.string.mcp_oauth_action_authorize,
                    ),
                    kind = CouiTextKind.Button,
                )
            }
        }
    }
}

@Composable
internal fun McpOAuthOptionsDialog(
    show: Boolean,
    clientIdState: TextFieldState,
    clientSecretState: TextFieldState,
    scopeState: TextFieldState,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    EtaDialog(
        visible = show,
        title = stringResource(R.string.mcp_oauth_advanced_options),
        message = stringResource(R.string.mcp_oauth_advanced_summary),
        onDismissRequest = onDismiss,
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
        ),
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_save),
            onClick = onSave,
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            McpOAuthOverrideInputs(
                clientIdState = clientIdState,
                clientSecretState = clientSecretState,
                scopeState = scopeState,
                enabled = true,
            )
        }
    }
}

internal fun openMcpOAuthBrowser(context: Context, url: String): String? = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    null
} catch (_: ActivityNotFoundException) {
    context.getString(R.string.provider_i18n_no_browser)
} catch (_: SecurityException) {
    context.getString(R.string.provider_i18n_cannot_open_browser)
}
