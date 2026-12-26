package io.github.qilaiwing.eta.ui.screens.providers

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.provider.CustomBodyFilter
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

private const val CUSTOM_BODY_PLACEHOLDER = "{\"temperature\": 0.7}"

internal fun customBodyValidationMessage(
    context: Context,
    rawJson: String,
): String? = when (val parsed = CustomBodyFilter.parseJsonObject(rawJson)) {
    is CustomBodyFilter.ParseResult.Valid -> null
    is CustomBodyFilter.ParseResult.Invalid -> customBodyErrorMessage(context, parsed.error)
}

internal fun customBodyErrorMessage(
    context: Context,
    error: CustomBodyFilter.CustomBodyValidationError,
): String = when (error) {
    CustomBodyFilter.CustomBodyValidationError.TooLarge ->
        context.getString(R.string.provider_i18n_custom_body_err_too_large)
    CustomBodyFilter.CustomBodyValidationError.InvalidJson ->
        context.getString(R.string.provider_i18n_custom_body_err_invalid_json)
    CustomBodyFilter.CustomBodyValidationError.NotJsonObject ->
        context.getString(R.string.provider_i18n_custom_body_err_not_object)
    CustomBodyFilter.CustomBodyValidationError.BlankKey ->
        context.getString(R.string.provider_i18n_custom_body_err_blank_key)
    is CustomBodyFilter.CustomBodyValidationError.ProtectedKey ->
        context.getString(R.string.provider_i18n_custom_body_err_protected_key, error.key)
}

internal fun LazyListScope.providerCustomBodyEditor(
    customBodyJson: String,
    onCustomBodyJsonChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    @StringRes summaryRes: Int = R.string.provider_i18n_custom_body_summary,
    thinkingEnabled: Boolean = true,
    enabled: Boolean = true,
) {
    item(key = "custom_body") {
        ProviderCustomBodySection(
            customBodyJson = customBodyJson,
            onCustomBodyJsonChange = onCustomBodyJsonChange,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            summary = stringResource(summaryRes),
            thinkingEnabled = thinkingEnabled,
            enabled = enabled,
        )
    }
}

@Composable
internal fun ProviderCustomBodySection(
    customBodyJson: String,
    onCustomBodyJsonChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    summary: String = stringResource(R.string.provider_i18n_custom_body_summary),
    thinkingEnabled: Boolean = true,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val parsed = remember(customBodyJson) { CustomBodyFilter.parseJsonObject(customBodyJson) }
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f)
    val countTitle = when (parsed) {
        is CustomBodyFilter.ParseResult.Valid -> if (parsed.entries.isEmpty()) {
            stringResource(R.string.provider_i18n_custom_body_unset)
        } else {
            pluralStringResource(
                R.plurals.provider_i18n_custom_body_count,
                parsed.entries.size,
                parsed.entries.size,
            )
        }
        is CustomBodyFilter.ParseResult.Invalid ->
            stringResource(R.string.provider_i18n_custom_body_invalid_title)
    }
    val titleColor = if (parsed is CustomBodyFilter.ParseResult.Invalid) StatusError else androidx.compose.ui.graphics.Color.Unspecified
    val toggleDescription = stringResource(if (expanded) R.string.speech_collapse else R.string.speech_expand)

    ProviderSection(title = stringResource(R.string.provider_i18n_custom_body)) {
        Item(
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            onClick = { onExpandedChange(!expanded) },
            title = { EtaItemTitle(text = countTitle, enabled = enabled, color = titleColor) },
            summary = {
                EtaItemSummary(
                    text = summary,
                    color = EtaTheme.colors.onSurfaceVariantSummary,
                )
            },
            trailing = {
                EtaIcon(
                    imageVector = EtaIcons.ExpandList,
                    contentDescription = toggleDescription,
                    tint = EtaTheme.colors.onSurfaceVariantActions,
                    modifier = Modifier.size(EtaIconSizes.ListAction).rotate(chevronRotation),
                )
            },
            dark = CouiTheme.isDark,
        )
        if (expanded) {
            val textState = rememberDraftTextFieldState(customBodyJson, onCustomBodyJsonChange)
            val formatted = remember(parsed) {
                (parsed as? CustomBodyFilter.ParseResult.Valid)
                    ?.entries
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(CustomBodyFilter::formatJsonObject)
            }
            val errorMessage = (parsed as? CustomBodyFilter.ParseResult.Invalid)?.let {
                customBodyErrorMessage(context, it.error)
            }
            val hasThinkingKeys = (parsed as? CustomBodyFilter.ParseResult.Valid)?.hasThinkingKeys == true
            val helperText = when {
                errorMessage != null -> errorMessage
                hasThinkingKeys && !thinkingEnabled ->
                    stringResource(R.string.provider_i18n_custom_body_thinking_disabled_hint)
                hasThinkingKeys ->
                    stringResource(R.string.provider_i18n_custom_body_thinking_hint)
                else ->
                    stringResource(R.string.provider_i18n_custom_body_hint)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 16.dp),
            ) {
                TextField(
                    state = textState,
                    enabled = enabled,
                    title = CUSTOM_BODY_PLACEHOLDER,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 12,
                )
                EtaText(
                    text = helperText,
                    style = EtaTheme.textStyles.footnote2,
                    color = if (errorMessage != null) StatusError else EtaTheme.colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
                if (formatted != null && formatted != customBodyJson.trim()) {
                    EtaText(
                        text = stringResource(R.string.provider_i18n_custom_body_format),
                        style = EtaTheme.textStyles.body2,
                        color = EtaTheme.colors.primary,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = enabled) { onCustomBodyJsonChange(formatted) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
