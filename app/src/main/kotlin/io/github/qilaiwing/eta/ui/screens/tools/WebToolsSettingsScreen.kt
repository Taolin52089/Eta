package io.github.qilaiwing.eta.ui.screens.tools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.WebHttpMethod
import io.github.qilaiwing.eta.data.model.WebToolBackend
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.SettingsTextField
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaFooter
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun WebToolsSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { WebToolsSettingsStore(context, scope) }
    val settings = store.settings
    val usesDeepSeek = settings.searchBackend == WebToolBackend.DEEPSEEK ||
        settings.fetchBackend == WebToolBackend.DEEPSEEK
    val usesRemote = settings.searchBackend != WebToolBackend.BUILTIN ||
        settings.fetchBackend != WebToolBackend.BUILTIN
    val searchBackendLabels = WebToolBackend.entries.map { it.searchLabel() }
    val fetchBackendLabels = WebToolBackend.entries.map { it.fetchLabel() }

    ScaffoldPage(
        title = stringResource(R.string.web_tools_settings_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (!store.loaded) {
            item(key = "loading") { WebToolsLoadingState(store.message) }
            return@ScaffoldPage
        }
        item(key = "service") {
            Column {
                EtaSettingsGroup(title = stringResource(R.string.web_tools_group_service)) {
                    EtaDropdownPreference(
                        title = stringResource(R.string.web_tools_search_service),
                        items = searchBackendLabels.map { label -> EtaDropdownItem(text = label) },
                        selectedIndex = settings.searchBackend.ordinal,
                        onSelectedIndexChange = { index ->
                            WebToolBackend.entries.getOrNull(index)?.let {
                                store.edit(settings.copy(searchBackend = it))
                            }
                        },
                    )
                    EtaDivider()
                    EtaDropdownPreference(
                        title = stringResource(R.string.web_tools_fetch_service),
                        items = fetchBackendLabels.map { label -> EtaDropdownItem(text = label) },
                        selectedIndex = settings.fetchBackend.ordinal,
                        onSelectedIndexChange = { index ->
                            WebToolBackend.entries.getOrNull(index)?.let {
                                store.edit(settings.copy(fetchBackend = it))
                            }
                        },
                    )
                }
                if (usesRemote) {
                    WebToolsNote(stringResource(R.string.web_tools_overview_remote_note))
                }
            }
        }
        if (usesDeepSeek) {
            item(key = "deepseek") {
                DeepSeekWebSection(store)
            }
        }
        if (settings.searchBackend == WebToolBackend.CUSTOM) {
            item(key = "custom_search") {
                CustomSearchSection(store)
            }
        }
        if (settings.fetchBackend == WebToolBackend.CUSTOM) {
            item(key = "custom_fetch") {
                CustomFetchSection(store)
            }
        }
        item(key = "save") {
            WebToolsSaveBlock(store)
        }
    }
}

@Composable
private fun DeepSeekWebSection(store: WebToolsSettingsStore) {
    val settings = store.settings
    val credentials = store.credentials
    var advanced by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(if (advanced) 180f else 0f)
    val linked = store.hasProviderDeepSeekKey && credentials.deepSeekApiKey.isBlank()

    Column {
        WebSectionGroup(title = stringResource(R.string.web_tools_backend_deepseek)) {
            WebToolsFieldColumn {
                SettingsTextField(
                    label = if (store.hasProviderDeepSeekKey) {
                        stringResource(R.string.web_tools_api_key_optional)
                    } else {
                        "API Key"
                    },
                    value = credentials.deepSeekApiKey,
                    secret = true,
                    onChange = { store.editCredentials(credentials.copy(deepSeekApiKey = it.trim())) },
                )
            }
            ExpandableHeaderRow(
                title = stringResource(R.string.speech_advanced),
                expanded = advanced,
                chevronRotation = chevronRotation,
                onClick = { advanced = !advanced },
            )
            AnimatedVisibility(visible = advanced) {
                WebToolsFieldColumn {
                    SettingsTextField(
                        label = "Base URL",
                        value = settings.deepSeek.baseUrl,
                        onChange = {
                            store.edit(settings.copy(deepSeek = settings.deepSeek.copy(baseUrl = it.trim())))
                        },
                    )
                }
            }
        }
        WebToolsNote(
            stringResource(
                if (linked) R.string.web_tools_deepseek_linked_note
                else R.string.web_tools_deepseek_note,
            ),
        )
    }
}

@Composable
private fun CustomSearchSection(store: WebToolsSettingsStore) {
    val settings = store.settings
    val config = settings.customSearch
    val credentials = store.credentials
    var advanced by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(if (advanced) 180f else 0f)

    Column {
        WebSectionGroup(title = stringResource(R.string.web_tools_group_custom_search)) {
            EtaDropdownPreference(
                title = stringResource(R.string.web_tools_http_method),
                items = WebHttpMethod.entries.map { it.name }.map { label -> EtaDropdownItem(text = label) },
                selectedIndex = config.method.ordinal,
                onSelectedIndexChange = { index ->
                    WebHttpMethod.entries.getOrNull(index)?.let {
                        store.edit(settings.copy(customSearch = config.copy(method = it)))
                    }
                },
            )
            EtaDivider()
            WebToolsFieldColumn {
                SettingsTextField(
                    label = stringResource(R.string.web_tools_endpoint_url),
                    value = config.url,
                    onChange = { store.edit(settings.copy(customSearch = config.copy(url = it.trim()))) },
                )
                SettingsTextField(
                    label = stringResource(R.string.web_tools_api_key_optional),
                    value = credentials.customSearchApiKey,
                    secret = true,
                    onChange = { store.editCredentials(credentials.copy(customSearchApiKey = it.trim())) },
                )
            }
            ExpandableHeaderRow(
                title = stringResource(R.string.web_tools_mapping_and_template),
                expanded = advanced,
                chevronRotation = chevronRotation,
                onClick = { advanced = !advanced },
            )
            AnimatedVisibility(visible = advanced) {
                WebToolsFieldColumn {
                    if (config.method == WebHttpMethod.POST) {
                        SettingsTextField(
                            label = stringResource(R.string.web_tools_body_template),
                            value = config.bodyTemplate,
                            singleLine = false,
                            onChange = {
                                store.edit(settings.copy(customSearch = config.copy(bodyTemplate = it)))
                            },
                        )
                    }
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_results_path),
                        value = config.resultsPath,
                        onChange = {
                            store.edit(settings.copy(customSearch = config.copy(resultsPath = it.trim())))
                        },
                    )
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_title_field),
                        value = config.titleField,
                        onChange = {
                            store.edit(settings.copy(customSearch = config.copy(titleField = it.trim())))
                        },
                    )
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_url_field),
                        value = config.urlField,
                        onChange = {
                            store.edit(settings.copy(customSearch = config.copy(urlField = it.trim())))
                        },
                    )
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_snippet_field),
                        value = config.snippetField,
                        onChange = {
                            store.edit(settings.copy(customSearch = config.copy(snippetField = it.trim())))
                        },
                    )
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_custom_headers),
                        value = config.headersText,
                        singleLine = false,
                        onChange = {
                            store.edit(settings.copy(customSearch = config.copy(headersText = it)))
                        },
                    )
                }
            }
        }
        WebToolsNote(stringResource(R.string.web_tools_custom_search_note))
    }
}

@Composable
private fun CustomFetchSection(store: WebToolsSettingsStore) {
    val settings = store.settings
    val config = settings.customFetch
    val credentials = store.credentials
    var advanced by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(if (advanced) 180f else 0f)

    Column {
        WebSectionGroup(title = stringResource(R.string.web_tools_group_custom_fetch)) {
            EtaDropdownPreference(
                title = stringResource(R.string.web_tools_http_method),
                items = WebHttpMethod.entries.map { it.name }.map { label -> EtaDropdownItem(text = label) },
                selectedIndex = config.method.ordinal,
                onSelectedIndexChange = { index ->
                    WebHttpMethod.entries.getOrNull(index)?.let {
                        store.edit(settings.copy(customFetch = config.copy(method = it)))
                    }
                },
            )
            EtaDivider()
            WebToolsFieldColumn {
                SettingsTextField(
                    label = stringResource(R.string.web_tools_endpoint_url),
                    value = config.url,
                    onChange = { store.edit(settings.copy(customFetch = config.copy(url = it.trim()))) },
                )
                SettingsTextField(
                    label = stringResource(R.string.web_tools_api_key_optional),
                    value = credentials.customFetchApiKey,
                    secret = true,
                    onChange = { store.editCredentials(credentials.copy(customFetchApiKey = it.trim())) },
                )
            }
            ExpandableHeaderRow(
                title = stringResource(R.string.web_tools_mapping_and_template),
                expanded = advanced,
                chevronRotation = chevronRotation,
                onClick = { advanced = !advanced },
            )
            AnimatedVisibility(visible = advanced) {
                WebToolsFieldColumn {
                    if (config.method == WebHttpMethod.POST) {
                        SettingsTextField(
                            label = stringResource(R.string.web_tools_body_template),
                            value = config.bodyTemplate,
                            singleLine = false,
                            onChange = {
                                store.edit(settings.copy(customFetch = config.copy(bodyTemplate = it)))
                            },
                        )
                    }
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_content_field),
                        value = config.contentField,
                        onChange = {
                            store.edit(settings.copy(customFetch = config.copy(contentField = it.trim())))
                        },
                    )
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_title_field),
                        value = config.titleField,
                        onChange = {
                            store.edit(settings.copy(customFetch = config.copy(titleField = it.trim())))
                        },
                    )
                    SettingsTextField(
                        label = stringResource(R.string.web_tools_custom_headers),
                        value = config.headersText,
                        singleLine = false,
                        onChange = {
                            store.edit(settings.copy(customFetch = config.copy(headersText = it)))
                        },
                    )
                }
            }
        }
        WebToolsNote(stringResource(R.string.web_tools_custom_fetch_note))
    }
}

@Composable
private fun WebSectionGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    EtaSettingsGroup(title = title) {
        content()
    }
}

@Composable
private fun ExpandableHeaderRow(
    title: String,
    expanded: Boolean,
    chevronRotation: Float,
    onClick: () -> Unit,
) {
    val colors = EtaTheme.colors
    EtaNavItem(
        title = title,
        onClick = onClick,
        showChevron = false,
        trailing = {
            EtaIcon(
                imageVector = EtaIcons.ExpandList,
                contentDescription = stringResource(
                    if (expanded) R.string.speech_collapse else R.string.speech_expand,
                ),
                tint = colors.onSurfaceVariantActions,
                modifier = Modifier.size(EtaIconSizes.ListAction).rotate(chevronRotation),
            )
        },
    )
}

@Composable
private fun WebToolBackend.searchLabel(): String = when (this) {
    WebToolBackend.BUILTIN -> "DuckDuckGo"
    WebToolBackend.DEEPSEEK -> stringResource(R.string.web_tools_backend_deepseek)
    WebToolBackend.CUSTOM -> stringResource(R.string.web_tools_backend_custom)
}

@Composable
private fun WebToolBackend.fetchLabel(): String = stringResource(
    when (this) {
        WebToolBackend.BUILTIN -> R.string.web_tools_backend_builtin
        WebToolBackend.DEEPSEEK -> R.string.web_tools_backend_deepseek
        WebToolBackend.CUSTOM -> R.string.web_tools_backend_custom
    },
)

@Composable
private fun WebToolsNote(text: String, modifier: Modifier = Modifier) {
    EtaFooter(text = text, modifier = modifier.padding(horizontal = 16.dp))
}

@Composable
private fun WebToolsLoadingState(failure: String?) {
    if (failure != null) {
        val colors = EtaTheme.colors
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            contentAlignment = Alignment.Center,
        ) {
            EtaCouiText(
                text = failure,
                kind = CouiTextKind.ItemSummary,
                color = colors.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            EtaLoadingIndicator(size = 24.dp)
        }
    }
}

@Composable
private fun WebToolsFieldColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun WebToolsSaveBlock(store: WebToolsSettingsStore) {
    val colors = EtaTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val text = stringResource(if (store.saving) R.string.speech_saving else R.string.speech_save)
        EtaButton(
            modifier = Modifier.fillMaxWidth(),
            text = text,
            enabled = store.loaded && !store.saving,
            style = CouiButtonStyle.Primary,
            onClick = store::save,
        )
        store.message?.let { message ->
            EtaCouiText(
                text = message,
                kind = CouiTextKind.ItemSummary,
                color = if (store.messageIsError) StatusError else StatusSuccess,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}
