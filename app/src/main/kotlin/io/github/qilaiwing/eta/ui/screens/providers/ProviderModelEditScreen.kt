package io.github.qilaiwing.eta.ui.screens.providers

import io.github.qilaiwing.eta.ui.coui.EtaIcons

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.provider.CustomBodyFilter
import io.github.qilaiwing.eta.agent.model.provider.ProviderUrls
import io.github.qilaiwing.eta.data.model.ApiProtocol
import io.github.qilaiwing.eta.data.model.Model
import io.github.qilaiwing.eta.data.model.ModelReasoningCapabilities
import io.github.qilaiwing.eta.data.model.ProviderSetting
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.provider.GeminiModelCapabilities
import io.github.qilaiwing.eta.data.provider.effectiveProtocol
import io.github.qilaiwing.eta.data.provider.supportsModelProtocolOverride
import io.github.qilaiwing.eta.data.repository.ModelRepository
import io.github.qilaiwing.eta.data.repository.ProviderRepository
import io.github.qilaiwing.eta.data.repository.RuntimeConfigRepository
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.ui.components.ChoiceChip
import io.github.qilaiwing.eta.ui.components.DecimalDigits
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.TopBarActionButton
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.formatCompactTokenCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val editableReasoningEfforts = listOf(
    ReasoningEffort.OFF,
    ReasoningEffort.MINIMAL,
    ReasoningEffort.LOW,
    ReasoningEffort.MEDIUM,
    ReasoningEffort.HIGH,
    ReasoningEffort.XHIGH,
    ReasoningEffort.MAX,
)

@Composable
internal fun ProviderModelEditScreen(
    providerId: String,
    modelId: String?,
    onBack: () -> Unit,
) {
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = null)
    var deleted by remember(providerId, modelId) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    val isNew = modelId.isNullOrBlank()
    val pageTitle = stringResource(
        if (isNew) R.string.page_add_model_532a64 else R.string.page_edit_model_29e31e,
    )

    val loadedProviders = providers
    if (loadedProviders == null || deleted) {
        ScaffoldPage(title = pageTitle, onBack = onBack) {}
        return
    }

    val provider = remember(loadedProviders, providerId) {
        loadedProviders.firstOrNull { it.id == providerId }
    }
    val existingModel = remember(provider, modelId) {
        modelId?.let { id -> provider?.models?.firstOrNull { it.id == id } }
    }

    if (provider == null || (!isNew && existingModel == null)) {
        val missingText = stringResource(
            if (provider == null) R.string.ui_provider_does_not_exist_83cee6 else R.string.provider_i18n_model_not_found,
        )
        ScaffoldPage(title = pageTitle, onBack = onBack) {
            item(key = "missing_model") {
                Column(
                    modifier = Modifier
                        .fillParentMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EtaText(
                        text = missingText,
                        style = EtaTheme.textStyles.body1,
                        color = EtaTheme.colors.onSurfaceVariantSummary,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    EtaButton(
                        onClick = onBack,
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = stringResource(R.string.ui_return_11d024), kind = CouiTextKind.Button)
                    }
                }
            }
        }
        return
    }

    val defaultDisplayName = stringResource(R.string.page_custom_model_25be0f)
    val initialModel = remember(provider.id, existingModel?.id, isNew, defaultDisplayName) {
        existingModel ?: Model(
            id = "",
            modelId = "",
            displayName = defaultDisplayName,
        )
    }
    ProviderModelEditContent(
        provider = provider,
        initialModel = initialModel,
        isNew = isNew,
        pageTitle = pageTitle,
        onDeleted = {
            deleted = true
            onBack()
        },
        onBack = onBack,
    )
}

@Composable
private fun ProviderModelEditContent(
    provider: ProviderSetting,
    initialModel: Model,
    isNew: Boolean,
    pageTitle: String,
    onDeleted: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val providerProtocol = provider.effectiveProtocol()
    val allowProtocolOverride = provider.supportsModelProtocolOverride()
    val formKey = "${provider.id}:${initialModel.id}:$isNew"

    var protocolOverrideWire by rememberSaveable(formKey) {
        mutableStateOf(initialModel.effectiveApiProtocolOverride?.wireId)
    }
    val protocolOverride = protocolOverrideWire?.let(ApiProtocol::fromWire)
    val effectiveModelProtocol = if (allowProtocolOverride) (protocolOverride ?: providerProtocol) else providerProtocol
    val vertexGemini = effectiveModelProtocol.isVertexAi
    val nativeGemini = effectiveModelProtocol == ApiProtocol.GEMINI_INTERACTIONS || vertexGemini
    val initialCapabilities = remember(initialModel, vertexGemini, nativeGemini, effectiveModelProtocol) {
        when {
            vertexGemini -> GeminiModelCapabilities.resolveVertexReasoning(initialModel)
            nativeGemini -> GeminiModelCapabilities.resolveReasoning(initialModel)
            effectiveModelProtocol == ApiProtocol.GEMINI_GENERATE_CONTENT ->
                GeminiModelCapabilities.resolveGenerateContentReasoning(initialModel)
            else -> initialModel.effectiveReasoningCapabilities
        }
    }

    val displayNameState = remember(formKey) { TextFieldState(initialModel.displayName) }
    val modelIdState = remember(formKey) { TextFieldState(initialModel.modelId) }
    val baseUrlOverrideState = remember(formKey) {
        TextFieldState(initialModel.normalizedBaseUrlOverride.orEmpty())
    }
    val contextWindowState = remember(formKey) {
        // 早先拉取、未写入窗口的模型也带着远端标注，打开编辑时直接预填。
        TextFieldState((initialModel.contextWindowOverride ?: initialModel.contextWindow)?.toString().orEmpty())
    }
    val maxOutputTokensState = remember(formKey) {
        TextFieldState(initialModel.effectiveMaxOutputTokens?.toString().orEmpty())
    }

    var reasoningOverrideActive by rememberSaveable(formKey) {
        mutableStateOf(
            initialModel.reasoningOverride != null || initialModel.reasoningCapabilitiesOverride != null,
        )
    }
    var reasoningEnabled by rememberSaveable(formKey) {
        mutableStateOf(
            if (nativeGemini) {
                initialModel.reasoningOverride ?: initialCapabilities?.supportedEfforts.orEmpty().isNotEmpty()
            } else {
                initialModel.supportsReasoning
            },
        )
    }
    var selectedEffortWires by rememberSaveable(formKey) {
        mutableStateOf(
            (initialCapabilities?.selectableEfforts?.toSet().orEmpty() + ReasoningEffort.DEFAULT)
                .map { it.wireValue },
        )
    }
    val selectedReasoningEfforts = remember(selectedEffortWires) {
        selectedEffortWires.mapNotNull(ReasoningEffort::fromWireValue).toSet() + ReasoningEffort.DEFAULT
    }

    var customBodyJson by rememberSaveable(formKey) {
        mutableStateOf(CustomBodyFilter.formatJsonObject(initialModel.customBody))
    }
    var customBodyExpanded by rememberSaveable(formKey) {
        mutableStateOf(initialModel.customBody.isNotEmpty())
    }
    var isSaving by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val availableEfforts = when {
        vertexGemini -> GeminiModelCapabilities.requestReasoningCapabilities(modelIdState.text.toString()).supportedEfforts
        nativeGemini -> GeminiModelCapabilities.configurableEfforts
        else -> editableReasoningEfforts
    }
    val contextText = contextWindowState.text.toString()
    val contextError = contextWindowInputError(contextText)
    val contextValue = contextText.toIntOrNull()
    val maxOutputText = maxOutputTokensState.text.toString()
    val maxOutputValue = maxOutputText.trim().takeIf(String::isNotEmpty)?.toIntOrNull()
    val maxOutputError = if (maxOutputText.isNotBlank() && (maxOutputValue == null || maxOutputValue <= 0)) {
        stringResource(R.string.provider_i18n_max_output_tokens_invalid)
    } else {
        null
    }
    val rawBaseUrlOverride = baseUrlOverrideState.text.toString().trim()
    val showBaseUrlOverride = protocolOverride != null || rawBaseUrlOverride.isNotEmpty()
    val baseUrlOverrideError = if (
        allowProtocolOverride &&
        rawBaseUrlOverride.isNotEmpty() &&
        !ProviderUrls.isValidHttpBaseUrl(rawBaseUrlOverride)
    ) {
        stringResource(R.string.page_base_url_must_be_a_valid_http_s_address_0e7d58)
    } else {
        null
    }
    val overrideEndpointPreview = if (allowProtocolOverride && showBaseUrlOverride) {
        ProviderUrls.previewInferenceUrl(
            protocol = protocolOverride ?: providerProtocol,
            baseUrl = rawBaseUrlOverride.ifEmpty { provider.baseUrl },
            model = modelIdState.text.toString().trim().ifEmpty { "{model}" },
        )
    } else {
        null
    }
    val modelIdError = if (
        vertexGemini &&
        modelIdState.text.isNotBlank() &&
        !GeminiModelCapabilities.isGemini4(modelIdState.text.toString())
    ) {
        stringResource(R.string.provider_i18n_vertex_gemini4_only)
    } else {
        null
    }
    val customBodyParsed = remember(customBodyJson) {
        CustomBodyFilter.parseJsonObject(customBodyJson)
    }
    val canSave = !isSaving &&
        displayNameState.text.isNotBlank() &&
        modelIdState.text.isNotBlank() &&
        modelIdError == null &&
        baseUrlOverrideError == null &&
        contextError == null &&
        maxOutputError == null &&
        customBodyParsed is CustomBodyFilter.ParseResult.Valid

    fun resetAutomaticReasoning() {
        reasoningOverrideActive = false
        val clearedModel = initialModel.copy(
            modelId = modelIdState.text.toString(),
            reasoningOverride = null,
            reasoningCapabilitiesOverride = null,
        )
        val automaticCapabilities = when {
            nativeGemini -> GeminiModelCapabilities.resolveReasoning(clearedModel)
            effectiveModelProtocol == ApiProtocol.GEMINI_GENERATE_CONTENT ->
                GeminiModelCapabilities.resolveGenerateContentReasoning(clearedModel)
            else -> initialModel.reasoningCapabilities
        }
        reasoningEnabled = if (nativeGemini) {
            automaticCapabilities?.supportedEfforts.orEmpty().isNotEmpty()
        } else {
            initialModel.reasoning == true
        }
        selectedEffortWires = (automaticCapabilities?.selectableEfforts?.toSet().orEmpty() + ReasoningEffort.DEFAULT)
            .map { it.wireValue }
    }

    fun buildUpdatedModel(): Model = initialModel.copy(
        displayName = displayNameState.text.toString().trim(),
        modelId = modelIdState.text.toString().trim(),
        apiProtocolOverride = if (allowProtocolOverride) protocolOverride?.wireId else initialModel.apiProtocolOverride,
        baseUrlOverride = if (allowProtocolOverride) rawBaseUrlOverride.takeIf(String::isNotEmpty) else initialModel.baseUrlOverride,
        contextWindowOverride = contextText.trim().takeIf(String::isNotEmpty)?.toInt(),
        maxOutputTokensOverride = maxOutputValue?.takeUnless { it == initialModel.maxOutputTokens },
        reasoningOverride = reasoningEnabled.takeIf { reasoningOverrideActive },
        reasoningCapabilitiesOverride = if (reasoningOverrideActive && reasoningEnabled) {
            val canDisable = !nativeGemini && ReasoningEffort.OFF in selectedReasoningEfforts
            (initialModel.effectiveReasoningCapabilities ?: ModelReasoningCapabilities()).copy(
                supportedEfforts = availableEfforts.filter { effort ->
                    effort != ReasoningEffort.OFF && effort in selectedReasoningEfforts
                },
                defaultEffort = initialModel.effectiveReasoningCapabilities
                    ?.defaultEffort
                    ?.takeIf { it in selectedReasoningEfforts },
                defaultEnabled = true,
                mandatory = !canDisable,
                canDisable = canDisable,
            )
        } else {
            null
        },
        customBody = (customBodyParsed as? CustomBodyFilter.ParseResult.Valid)?.entries ?: initialModel.customBody,
    )

    val onSave: () -> Unit = {
        if (canSave) {
            scope.launch {
                isSaving = true
                try {
                    val saved = ModelRepository.saveModel(provider.id, buildUpdatedModel())
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    Toast.makeText(
                        context,
                        resources.getString(R.string.provider_model_saved, saved.displayName),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onBack()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    Toast.makeText(
                        context,
                        throwable.message ?: resources.getString(R.string.page_save_failed_40525a),
                        Toast.LENGTH_SHORT,
                    ).show()
                } finally {
                    isSaving = false
                }
            }
        }
    }

    val onConfirmDelete: () -> Unit = {
        if (!isSaving && !isNew) {
            scope.launch {
                isSaving = true
                try {
                    ModelRepository.deleteModel(provider.id, initialModel.id)
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    showDeleteDialog = false
                    Toast.makeText(
                        context,
                        resources.getString(R.string.provider_model_deleted, initialModel.displayName),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onDeleted()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    showDeleteDialog = false
                    Toast.makeText(
                        context,
                        throwable.message ?: resources.getString(R.string.provider_delete_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                } finally {
                    isSaving = false
                }
            }
        }
    }

    val thinkingTitle = stringResource(
        if (nativeGemini) R.string.provider_i18n_gemini_thinking_levels else R.string.ui_support_thinking_5b9e4c,
    )
    val thinkingSummary = if (nativeGemini) {
        stringResource(R.string.provider_i18n_gemini_thinking_summary)
    } else if (reasoningOverrideActive) {
        stringResource(R.string.page_covered_model_automatic_capabilities_3fa7d4)
    } else {
        stringResource(
            if (initialModel.reasoning == true) R.string.provider_auto_reasoning_detected
            else R.string.provider_auto_reasoning_unknown,
        )
    }
    val effortHelp = stringResource(
        when {
            vertexGemini -> R.string.provider_i18n_vertex_effort_help
            nativeGemini -> R.string.provider_i18n_gemini_effort_help
            else -> R.string.ui_only_check_the_ranges_actually_supported_by_the_mode_2c343d
        },
    )
    val deleteConfirmText = stringResource(
        if (isSaving) R.string.page_deleting_6f941d else R.string.page_delete_3755f5,
    )

    ScaffoldPage(
        title = pageTitle,
        onBack = onBack,
        modifier = Modifier.imePadding(),
        actions = {
            TopBarActionButton(
                icon = EtaIcons.Ok,
                contentDescription = stringResource(R.string.action_save),
                enabled = canSave,
                onClick = onSave,
            )
        },
        overlay = {
            if (!isNew) {
                EtaConfirmDialog(
                    visible = showDeleteDialog,
                    title = stringResource(R.string.ui_delete_model_cf24da),
                    message = stringResource(R.string.provider_model_delete_summary, initialModel.displayName),
                    confirmText = deleteConfirmText,
                    cancelText = stringResource(R.string.action_cancel),
                    cancelEnabled = !isSaving,
                    confirmEnabled = !isSaving,
                    destructive = true,
                    onConfirm = onConfirmDelete,
                    onDismissRequest = { if (!isSaving) showDeleteDialog = false },
                )
            }
        },
    ) {
        item(key = "basic") {
            EtaSettingsGroup(title = stringResource(R.string.provider_i18n_model_section_basic)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextField(
                        state = displayNameState,
                        enabled = !isSaving,
                        title = stringResource(R.string.ui_display_name_ed16be),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 1,
                    )
                    TextField(
                        state = modelIdState,
                        enabled = !isSaving,
                        title = "Model ID",
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 1,
                    )
                    modelIdError?.let { errorText ->
                        EtaText(
                            text = errorText,
                            style = EtaTheme.textStyles.footnote2,
                            color = StatusError,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    TextField(
                        state = contextWindowState,
                        enabled = !isSaving,
                        inputTransformation = DecimalDigits,
                        title = stringResource(R.string.ui_context_length_tokens_227860),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 1,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        contextWindowPresets.forEach { preset ->
                            ChoiceChip(
                                text = formatCompactTokenCount(preset),
                                selected = contextValue == preset,
                                onClick = { contextWindowState.setTextAndPlaceCursorAtEnd(preset.toString()) },
                                enabled = !isSaving,
                            )
                        }
                    }
                    TextField(
                        state = maxOutputTokensState,
                        enabled = !isSaving,
                        inputTransformation = DecimalDigits,
                        title = stringResource(R.string.provider_i18n_max_output_tokens_label),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 1,
                    )
                }
            }
            val basicFootnoteError = when {
                contextError != null && contextText.isNotBlank() ->
                    stringResource(R.string.provider_context_window_invalid)
                maxOutputError != null -> maxOutputError
                else -> null
            }
            val basicFootnoteText = basicFootnoteError ?: when {
                contextText.isBlank() -> stringResource(R.string.provider_context_window_hint)
                maxOutputText.isBlank() && initialModel.maxOutputTokens != null ->
                    stringResource(
                        R.string.provider_i18n_max_output_tokens_fallback,
                        formatCompactTokenCount(initialModel.maxOutputTokens),
                    )
                contextValue != null && contextValue !in contextWindowPresets ->
                    stringResource(R.string.provider_context_window_value, formatCompactTokenCount(contextValue))
                else -> stringResource(R.string.provider_context_window_usage)
            }
            SectionFootnote(
                text = basicFootnoteText,
                color = if (basicFootnoteError != null) {
                    StatusError
                } else {
                    EtaTheme.colors.onSurfaceVariantSummary
                },
            )
        }

        item(key = "thinking") {
            EtaSettingsGroup(title = stringResource(R.string.provider_i18n_model_section_thinking)) {
                EtaSwitchItem(
                    title = thinkingTitle,
                    summary = thinkingSummary,
                    checked = reasoningEnabled,
                    enabled = !isSaving,
                    onCheckedChange = { enabled ->
                        reasoningOverrideActive = true
                        reasoningEnabled = enabled
                    },
                )
                if (reasoningEnabled) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 14.dp),
                    ) {
                        availableEfforts.forEach { effort ->
                            val checked = effort in selectedReasoningEfforts
                            ChoiceChip(
                                text = effort.displayName,
                                selected = checked,
                                onClick = {
                                    reasoningOverrideActive = true
                                    val next = if (checked) {
                                        selectedReasoningEfforts - effort
                                    } else {
                                        selectedReasoningEfforts + effort
                                    }
                                    selectedEffortWires = next.map { it.wireValue }
                                },
                                enabled = !isSaving,
                            )
                        }
                    }
                }
                if (reasoningOverrideActive) {
                    EtaNavItem(
                        title = stringResource(R.string.ui_restore_automatic_8d4e1e),
                        highlighted = true,
                        enabled = !isSaving,
                        onClick = ::resetAutomaticReasoning,
                    )
                }
            }
            SectionFootnote(text = effortHelp)
        }

        if (allowProtocolOverride) {
            item(key = "protocol") {
                EtaSettingsGroup(title = stringResource(R.string.provider_i18n_model_protocol_title)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoiceChip(
                                text = stringResource(R.string.provider_i18n_model_protocol_inherit),
                                selected = protocolOverride == null,
                                onClick = {
                                    protocolOverrideWire = null
                                    baseUrlOverrideState.setTextAndPlaceCursorAtEnd("")
                                },
                                enabled = !isSaving,
                            )
                            ApiProtocol.MODEL_OVERRIDABLE.forEach { protocol ->
                                ChoiceChip(
                                    text = protocol.shortLabel,
                                    selected = protocolOverride == protocol,
                                    onClick = { protocolOverrideWire = protocol.wireId },
                                    enabled = !isSaving,
                                )
                            }
                        }
                        if (showBaseUrlOverride) {
                            TextField(
                                state = baseUrlOverrideState,
                                enabled = !isSaving,
                                title = stringResource(R.string.provider_i18n_model_base_url_override_label),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 1,
                                maxLines = 1,
                            )
                            if (baseUrlOverrideError != null) {
                                EtaText(
                                    text = baseUrlOverrideError,
                                    style = EtaTheme.textStyles.footnote2,
                                    color = StatusError,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            } else {
                                overrideEndpointPreview?.let { preview ->
                                    EtaText(
                                        text = "POST $preview",
                                        style = EtaTheme.textStyles.footnote2.copy(fontFamily = FontFamily.Monospace),
                                        color = EtaTheme.colors.onSurfaceVariantSummary,
                                        softWrap = true,
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (!showBaseUrlOverride) {
                    SectionFootnote(
                        text = stringResource(
                            R.string.provider_i18n_model_protocol_inherit_hint,
                            providerProtocol.displayName,
                        ),
                    )
                }
            }
        }

        providerCustomBodyEditor(
            customBodyJson = customBodyJson,
            onCustomBodyJsonChange = { customBodyJson = it },
            expanded = customBodyExpanded,
            onExpandedChange = { customBodyExpanded = it },
            summaryRes = R.string.provider_i18n_custom_body_model_summary,
            thinkingEnabled = reasoningEnabled,
            enabled = !isSaving,
        )

        if (!isNew) {
            item(key = "delete") {
                EtaSettingsGroup(modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                    Item(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isSaving,
                        title = {
                            EtaItemTitle(
                                text = stringResource(R.string.ui_delete_model_cf24da),
                                enabled = !isSaving,
                                color = EtaTheme.colors.error,
                            )
                        },
                        onClick = { showDeleteDialog = true },
                        dark = CouiTheme.isDark,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionFootnote(
    text: String,
    color: Color = Color.Unspecified,
) {
    val resolvedColor = if (color == Color.Unspecified) EtaTheme.colors.onSurfaceVariantSummary else color
    EtaText(
        text = text,
        style = EtaTheme.textStyles.footnote1,
        color = resolvedColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, bottom = 14.dp),
    )
}
