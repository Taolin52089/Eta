package io.github.qilaiwing.eta.ui.screens.providers

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.SecureTextField
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal fun LazyListScope.providerHeadersEditor(
    headers: List<ProviderHeaderDraft>,
    onHeadersChange: (List<ProviderHeaderDraft>) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    item(key = "custom_headers") {
        ProviderHeadersSection(
            headers = headers,
            onHeadersChange = onHeadersChange,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
        )
    }
}

@Composable
internal fun ProviderHeadersSection(
    headers: List<ProviderHeaderDraft>,
    onHeadersChange: (List<ProviderHeaderDraft>) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    ProviderSection(title = stringResource(R.string.provider_i18n_custom_headers)) {
        val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f)
        val headersCountTitle = if (headers.isEmpty()) {
            stringResource(R.string.provider_i18n_headers_unset)
        } else {
            pluralStringResource(R.plurals.provider_i18n_headers_count, headers.size, headers.size)
        }
        val headersSummary = stringResource(R.string.provider_i18n_headers_summary)
        val toggleDescription = stringResource(if (expanded) R.string.speech_collapse else R.string.speech_expand)
        val addHeaderTitle = stringResource(R.string.provider_i18n_add_header)
        Item(
            modifier = Modifier.fillMaxWidth(),
            title = { EtaItemTitle(text = headersCountTitle) },
            summary = {
                EtaItemSummary(
                    text = headersSummary,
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
            onClick = { onExpandedChange(!expanded) },
            dark = CouiTheme.isDark,
        )
        if (expanded) {
            headers.forEach { row ->
                key(row.id) {
                    ProviderHeaderRow(
                        row = row,
                        onNameChange = { value ->
                            onHeadersChange(headers.map {
                                if (it.id == row.id) it.copy(header = it.header.copy(name = value)) else it
                            })
                        },
                        onValueChange = { value ->
                            onHeadersChange(headers.map {
                                if (it.id == row.id) it.copy(header = it.header.copy(value = value)) else it
                            })
                        },
                        onRemove = { onHeadersChange(headers.filterNot { it.id == row.id }) },
                    )
                }
            }
            Item(
                modifier = Modifier.fillMaxWidth(),
                icon = {
                    EtaIcon(
                        imageVector = EtaIcons.Add,
                        contentDescription = null,
                        tint = EtaTheme.colors.primary,
                        modifier = Modifier.padding(end = 8.dp).size(EtaIconSizes.ListAction),
                    )
                },
                title = { EtaItemTitle(text = addHeaderTitle, color = EtaTheme.colors.primary) },
                onClick = { onHeadersChange(headers + ProviderHeaderDraft()) },
                dark = CouiTheme.isDark,
            )
        }
    }
}

@Composable
private fun ProviderHeaderRow(
    row: ProviderHeaderDraft,
    onNameChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val nameState = rememberDraftTextFieldState(row.header.name, onNameChange)
    val valueState = rememberDraftTextFieldState(row.header.value, onValueChange)
    var visible by remember(row.id) { mutableStateOf(false) }
    val nameLabel = stringResource(R.string.provider_i18n_header_name)
    val valueLabel = stringResource(R.string.provider_i18n_header_value)
    Row(
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                state = nameState,
                title = nameLabel,
                modifier = Modifier.fillMaxWidth(),
                minLines = 1,
                maxLines = 1,
            )
            SecureTextField(
                state = valueState,
                label = valueLabel,
                visible = visible,
                trailingIcon = {
                    EtaIconButton(onClick = { visible = !visible }) {
                        EtaIcon(
                            modifier = Modifier.size(EtaIconSizes.ListAction),
                            imageVector = if (visible) EtaIcons.Show else EtaIcons.Hide,
                            contentDescription = if (visible) {
                                stringResource(R.string.page_hide_bb0e7e)
                            } else {
                                stringResource(R.string.page_show_71b677)
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        EtaIconButton(onClick = onRemove) {
            EtaIcon(
                modifier = Modifier.size(EtaIconSizes.ListAction),
                imageVector = EtaIcons.Delete,
                contentDescription = stringResource(R.string.ui_delete_3755f5),
                tint = EtaTheme.colors.onSurfaceVariantActions,
            )
        }
    }
}
