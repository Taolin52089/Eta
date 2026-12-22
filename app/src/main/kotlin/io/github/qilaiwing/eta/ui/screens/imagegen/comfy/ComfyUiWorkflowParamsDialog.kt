package io.github.qilaiwing.eta.ui.screens.imagegen.comfy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiEditableField
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiEditableFieldType
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiEditableNode
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiFieldValueEdit
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiNodeEditor
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiPlaceholderRole
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import io.github.qilaiwing.eta.ui.components.DialogActions
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.currentGlassOverlayBackdrop
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class ActiveComboPicker(
    val nodeId: String,
    val nodeTitle: String,
    val inputKey: String,
    val originalDisplayValue: String,
    val currentValue: String,
    val valueMissingOnServer: Boolean,
    val options: List<String>,
)

@Composable
internal fun ComfyUiWorkflowParamsDialog(
    show: Boolean,
    isImg2Img: Boolean,
    comfy: ComfyUiImageConfig,
    secret: String,
    initialTemplate: ComfyUiWorkflowTemplate,
    onDismiss: () -> Unit,
    onConfirm: (ComfyUiWorkflowTemplate) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(context.applicationContext, scope) {
        ComfyUiParamsController(context.applicationContext, scope)
    }

    var commonOnly by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var saveError by remember { mutableStateOf<String?>(null) }
    var activeComboPicker by remember { mutableStateOf<ActiveComboPicker?>(null) }

    // 外层草稿表：视图切换与 LazyColumn 滚动回收时完整保留用户编辑值与报错状态
    val draftEdits = remember { mutableStateMapOf<Pair<String, String>, ComfyUiFieldValueEdit>() }
    val draftTexts = remember { mutableStateMapOf<Pair<String, String>, String>() }
    val draftErrors = remember { mutableStateMapOf<Pair<String, String>, String>() }

    val distinctClassTypes = remember(initialTemplate.taggedWorkflowJson) {
        ComfyUiNodeEditor.extractDistinctClassTypes(initialTemplate)
    }

    LaunchedEffect(show, initialTemplate.taggedWorkflowJson, comfy.baseUrl, comfy.authMode, comfy.basicUsername, secret) {
        if (show) {
            draftEdits.clear()
            draftTexts.clear()
            draftErrors.clear()
            saveError = null
            searchQuery = ""
            commonOnly = true
            activeComboPicker = null
            controller.load(
                comfy = comfy,
                secret = secret,
                classTypes = distinctClassTypes,
                forceRefresh = false,
            )
        } else {
            activeComboPicker = null
            controller.cancel()
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.cancel() }
    }

    val scanResult = remember(
        initialTemplate.taggedWorkflowJson,
        initialTemplate.bindings,
        controller.specs,
        controller.unknownClassTypes,
    ) {
        if (initialTemplate.isConfigured) {
            runCatching {
                ComfyUiNodeEditor.scan(
                    template = initialTemplate,
                    specs = controller.specs,
                    unknownClassTypes = controller.unknownClassTypes,
                )
            }.getOrNull()
        } else {
            null
        }
    }

    val allNodes = scanResult?.nodes.orEmpty()
    val hasCommonNodes = remember(allNodes) { allNodes.any { it.isCommon } }
    val effectiveCommonOnly = commonOnly && hasCommonNodes

    val filteredNodes = remember(allNodes, effectiveCommonOnly, searchQuery) {
        filterNodesForDisplay(
            nodes = allNodes,
            commonOnly = effectiveCommonOnly,
            query = searchQuery,
        )
    }

    val visibleFieldKeys = remember(filteredNodes) {
        buildSet {
            filteredNodes.forEach { node ->
                node.fields.forEach { field ->
                    add(field.nodeId to field.inputKey)
                }
            }
        }
    }
    val hasValidationError = draftErrors.isNotEmpty()
    val hiddenErrorCount = draftErrors.keys.count { it !in visibleFieldKeys }

    val picker = activeComboPicker
    val dialogTitle = if (picker != null) {
        "#${picker.nodeId} · ${picker.nodeTitle} · ${picker.inputKey}"
    } else {
        stringResource(
            if (isImg2Img) R.string.comfyui_params_img2img_title else R.string.comfyui_params_txt2img_title,
        )
    }

    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val statusBarDp = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val navBarDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    // 随 IME 弹出动态收缩弹窗内容最大高度，确保底部操作栏始终停留在可视区域内
    val imeSafeMaxHeight = (screenHeightDp - imeBottomDp - statusBarDp - navBarDp - 140.dp)
        .coerceIn(220.dp, 540.dp)

    GlassDialog(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        title = dialogTitle,
        onDismissRequest = {
            if (activeComboPicker != null) {
                activeComboPicker = null
            } else {
                onDismiss()
            }
        },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val effectiveMaxHeight = if (maxHeight != Dp.Infinity) {
                minOf(maxHeight, imeSafeMaxHeight)
            } else {
                imeSafeMaxHeight
            }

            if (picker != null) {
                ComfyUiComboPickerContent(
                    picker = picker,
                    maxContentHeight = effectiveMaxHeight,
                    onBack = { activeComboPicker = null },
                    onSelect = { selectedValue ->
                        val fieldKey = picker.nodeId to picker.inputKey
                        when {
                            selectedValue == picker.currentValue -> {
                                // 点选当前值时不写入草稿，避免原 JSON 数字标量被无故转为字符串
                            }
                            selectedValue == picker.originalDisplayValue -> {
                                draftEdits.remove(fieldKey)
                                draftTexts.remove(fieldKey)
                                draftErrors.remove(fieldKey)
                                saveError = null
                            }
                            else -> {
                                draftEdits[fieldKey] = ComfyUiFieldValueEdit.StringValue(selectedValue)
                                draftTexts.remove(fieldKey)
                                draftErrors.remove(fieldKey)
                                saveError = null
                            }
                        }
                        activeComboPicker = null
                    },
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = effectiveMaxHeight),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ParamsStatusBanner(
                        controller = controller,
                        onRefresh = {
                            controller.load(
                                comfy = comfy,
                                secret = secret,
                                classTypes = distinctClassTypes,
                                forceRefresh = true,
                            )
                        },
                    )

                    if (hasCommonNodes) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterSegmentChip(
                                label = stringResource(R.string.comfyui_params_filter_common),
                                selected = effectiveCommonOnly,
                                onClick = { commonOnly = true },
                                modifier = Modifier.weight(1f),
                            )
                            FilterSegmentChip(
                                label = stringResource(R.string.comfyui_params_filter_all),
                                selected = !effectiveCommonOnly,
                                onClick = { commonOnly = false },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    TextField(
                        state = rememberDraftTextFieldState(searchQuery) { value -> searchQuery = value },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = stringResource(R.string.comfyui_params_search_placeholder),
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                        contentDescription = stringResource(R.string.comfyui_params_clear_search),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )

                    saveError?.let { err ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(StatusError.copy(alpha = 0.12f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(text = err, fontSize = 12.sp, color = StatusError)
                        }
                    }

                    if (hiddenErrorCount > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(StatusError.copy(alpha = 0.12f))
                                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.comfyui_params_hidden_errors, hiddenErrorCount),
                                fontSize = 12.sp,
                                color = StatusError,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StatusError.copy(alpha = 0.16f))
                                    .clickable {
                                        commonOnly = false
                                        searchQuery = ""
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.comfyui_params_clear_filters),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = StatusError,
                                )
                            }
                        }
                    }

                    when {
                        allNodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.comfyui_params_empty_nodes),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        filteredNodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.comfyui_params_empty_search),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(
                                    items = filteredNodes,
                                    key = { it.nodeId },
                                ) { node ->
                                    EditableNodeCard(
                                        node = node,
                                        draftEdits = draftEdits,
                                        draftTexts = draftTexts,
                                        draftErrors = draftErrors,
                                        onOpenComboPicker = { field, currentValue, missingOnServer ->
                                            activeComboPicker = ActiveComboPicker(
                                                nodeId = field.nodeId,
                                                nodeTitle = node.nodeTitle,
                                                inputKey = field.inputKey,
                                                originalDisplayValue = field.displayValue,
                                                currentValue = currentValue,
                                                valueMissingOnServer = missingOnServer,
                                                options = field.options,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    DialogActions(
                        confirmText = stringResource(R.string.comfyui_dialog_confirm_apply),
                        onCancel = onDismiss,
                        onConfirm = {
                            saveError = null
                            try {
                                val updated = ComfyUiNodeEditor.applyStaticEdits(
                                    template = initialTemplate,
                                    edits = draftEdits.toMap(),
                                )
                                onConfirm(updated)
                            } catch (e: ImageGenException) {
                                saveError = e.message
                            }
                        },
                        confirmEnabled = !hasValidationError && allNodes.isNotEmpty(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ComfyUiComboPickerContent(
    picker: ActiveComboPicker,
    maxContentHeight: Dp,
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var filterText by remember(picker.nodeId, picker.inputKey) { mutableStateOf("") }
    val options = picker.options
    val currentValue = picker.currentValue

    val filteredOptions = remember(options, filterText) {
        filterComboOptions(options, filterText)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxContentHeight),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.comfyui_params_combo_picker_title, picker.inputKey, options.size),
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (picker.valueMissingOnServer) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StatusWarning.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.comfyui_params_combo_missing),
                    fontSize = 12.sp,
                    color = StatusWarning,
                )
            }
        }

        TextField(
            state = rememberDraftTextFieldState(filterText) { value -> filterText = value },
            lineLimits = TextFieldLineLimits.SingleLine,
            label = stringResource(R.string.comfyui_params_combo_search_placeholder),
            trailingIcon = if (filterText.isNotEmpty()) {
                {
                    IconButton(onClick = { filterText = "" }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = stringResource(R.string.comfyui_params_clear_search),
                        )
                    }
                }
            } else {
                null
            },
        )

        if (filteredOptions.isEmpty()) {
            Text(
                text = stringResource(R.string.comfyui_params_combo_empty),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = filteredOptions,
                    key = { index, option -> "$index:$option" },
                ) { _, option ->
                    val isSelected = option == currentValue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) {
                                    MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MiuixTheme.colorScheme.surfaceContainerHigh
                                },
                            )
                            .clickable { onSelect(option) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = option,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                            color = if (isSelected) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        TextButton(
            text = stringResource(R.string.comfyui_params_back),
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ParamsStatusBanner(
    controller: ComfyUiParamsController,
    onRefresh: () -> Unit,
) {
    val (bgColor, textColor, message) = when (controller.loadState) {
        ComfyUiParamsLoadState.LOADING, ComfyUiParamsLoadState.IDLE -> Triple(
            MiuixTheme.colorScheme.surfaceContainerHigh,
            MiuixTheme.colorScheme.onSurfaceVariantSummary,
            stringResource(R.string.comfyui_params_status_loading),
        )
        ComfyUiParamsLoadState.ONLINE -> Triple(
            StatusSuccess.copy(alpha = 0.12f),
            StatusSuccess,
            stringResource(R.string.comfyui_params_status_online, controller.specs.size),
        )
        ComfyUiParamsLoadState.PARTIAL_UNKNOWN -> Triple(
            StatusWarning.copy(alpha = 0.12f),
            StatusWarning,
            stringResource(R.string.comfyui_params_status_partial, controller.unknownClassTypes.size),
        )
        ComfyUiParamsLoadState.OFFLINE -> Triple(
            StatusWarning.copy(alpha = 0.12f),
            StatusWarning,
            controller.errorMessage?.takeIf { it.isNotBlank() }?.let { reason ->
                stringResource(R.string.comfyui_params_status_offline_reason, reason)
            } ?: stringResource(R.string.comfyui_params_status_offline),
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = textColor,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onRefresh,
            enabled = !controller.loading,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                contentDescription = stringResource(R.string.comfyui_params_refresh),
                tint = textColor,
            )
        }
    }
}

@Composable
private fun FilterSegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (selected) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EditableNodeCard(
    node: ComfyUiEditableNode,
    draftEdits: MutableMap<Pair<String, String>, ComfyUiFieldValueEdit>,
    draftTexts: MutableMap<Pair<String, String>, String>,
    draftErrors: MutableMap<Pair<String, String>, String>,
    onOpenComboPicker: (ComfyUiEditableField, String, Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "#${node.nodeId} · ${node.nodeTitle}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (node.nodeTitle != node.classType) {
                    Text(
                        text = node.classType,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (node.specUnknown) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(StatusWarning.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.comfyui_params_node_unknown_badge),
                        fontSize = 10.sp,
                        color = StatusWarning,
                    )
                }
            }
        }

        node.fields.forEach { field ->
            val fieldKey = field.nodeId to field.inputKey
            key(fieldKey) {
                EditableFieldRow(
                    field = field,
                    draftEdit = draftEdits[fieldKey],
                    draftText = draftTexts[fieldKey],
                    draftError = draftErrors[fieldKey],
                    onBooleanChange = { checked ->
                        if (field.rawValue is Boolean && field.rawValue == checked) {
                            draftEdits.remove(fieldKey)
                        } else {
                            draftEdits[fieldKey] = ComfyUiFieldValueEdit.BoolValue(checked)
                        }
                        draftErrors.remove(fieldKey)
                    },
                    onTextChange = { text ->
                        draftTexts[fieldKey] = text
                        if (field.type == ComfyUiEditableFieldType.STRING) {
                            if (text == field.displayValue) {
                                draftEdits.remove(fieldKey)
                            } else {
                                draftEdits[fieldKey] = ComfyUiFieldValueEdit.StringValue(text)
                            }
                            draftErrors.remove(fieldKey)
                        } else {
                            val (parsed, err) = ComfyUiNodeEditor.parseAndValidateNumericInput(field, text)
                            if (err != null || parsed == null) {
                                draftErrors[fieldKey] = err.orEmpty()
                            } else {
                                draftErrors.remove(fieldKey)
                                draftEdits[fieldKey] = parsed
                            }
                        }
                    },
                    onOpenCombo = { currentVal, missingOnServer ->
                        onOpenComboPicker(field, currentVal, missingOnServer)
                    },
                )
            }
        }
    }
}

@Composable
private fun EditableFieldRow(
    field: ComfyUiEditableField,
    draftEdit: ComfyUiFieldValueEdit?,
    draftText: String?,
    draftError: String?,
    onBooleanChange: (Boolean) -> Unit,
    onTextChange: (String) -> Unit,
    onOpenCombo: (String, Boolean) -> Unit,
) {
    if (field.isBound) {
        val roleText = boundRoleLabel(field.boundRole)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.45f))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = field.inputKey,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = if (roleText != null) {
                    stringResource(R.string.comfyui_params_bound_readonly, roleText)
                } else {
                    stringResource(R.string.comfyui_params_bound_readonly_generic)
                },
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f),
            )
        }
        return
    }

    when {
        field.type == ComfyUiEditableFieldType.COMBO && field.options.isNotEmpty() -> {
            val editedVal = (draftEdit as? ComfyUiFieldValueEdit.StringValue)?.value
            val currentVal = editedVal ?: field.displayValue
            val missingOnServer = if (editedVal == null) {
                field.valueMissingOnServer
            } else {
                editedVal !in field.options
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.65f))
                        .clickable { onOpenCombo(currentVal, missingOnServer) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = field.inputKey,
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = currentVal,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (missingOnServer) {
                    Text(
                        text = stringResource(R.string.comfyui_params_combo_missing),
                        fontSize = 11.sp,
                        color = StatusWarning,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }

        field.type == ComfyUiEditableFieldType.BOOLEAN -> {
            val checked = (draftEdit as? ComfyUiFieldValueEdit.BoolValue)?.value
                ?: (field.rawValue as? Boolean)
                ?: field.displayValue.equals("true", ignoreCase = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = field.inputKey,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = checked,
                    onCheckedChange = onBooleanChange,
                )
            }
        }

        else -> {
            val currentText = draftText ?: when (draftEdit) {
                is ComfyUiFieldValueEdit.StringValue -> draftEdit.value
                is ComfyUiFieldValueEdit.IntValue -> draftEdit.value.toString()
                is ComfyUiFieldValueEdit.FloatValue -> ComfyUiNodeEditor.formatCleanDouble(draftEdit.value)
                is ComfyUiFieldValueEdit.BoolValue -> draftEdit.value.toString()
                null -> field.displayValue
            }
            val rangeLabel = formatFieldRangeHint(field)
            val fieldLabel = if (rangeLabel != null) "${field.inputKey} ($rangeLabel)" else field.inputKey
            val keyboardType = when (field.type) {
                ComfyUiEditableFieldType.INT -> KeyboardType.Number
                ComfyUiEditableFieldType.FLOAT -> KeyboardType.Decimal
                else -> KeyboardType.Text
            }
            val lineLimits = if (field.type == ComfyUiEditableFieldType.STRING && field.multiline) {
                TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3)
            } else {
                TextFieldLineLimits.SingleLine
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                TextField(
                    state = rememberDraftTextFieldState(currentText, onTextChange),
                    label = fieldLabel,
                    lineLimits = lineLimits,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                )
                if (!draftError.isNullOrBlank()) {
                    Text(
                        text = draftError,
                        fontSize = 11.sp,
                        color = StatusError,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

private fun filterNodesForDisplay(
    nodes: List<ComfyUiEditableNode>,
    commonOnly: Boolean,
    query: String,
): List<ComfyUiEditableNode> {
    val base = if (commonOnly) nodes.filter { it.isCommon } else nodes
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return base
    return base.mapNotNull { node ->
        val nodeHeaderText = "${node.nodeId} ${node.nodeTitle} ${node.classType}".lowercase()
        if (tokens.all { nodeHeaderText.contains(it) }) {
            node
        } else {
            val matchedFields = node.fields.filter { field ->
                val haystack = "$nodeHeaderText ${field.inputKey} ${field.displayValue}".lowercase()
                tokens.all { haystack.contains(it) }
            }
            if (matchedFields.isNotEmpty()) node.copy(fields = matchedFields) else null
        }
    }
}

private fun filterComboOptions(options: List<String>, query: String): List<String> {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return options
    return options.filter { option ->
        val lower = option.lowercase()
        tokens.all { lower.contains(it) }
    }
}

private fun formatFieldRangeHint(field: ComfyUiEditableField): String? {
    val min = field.min
    val max = field.max
    if (min == null && max == null) return null
    val isInt = field.type == ComfyUiEditableFieldType.INT
    fun fmt(v: Double): String = if (isInt) v.toLong().toString() else ComfyUiNodeEditor.formatCleanDouble(v)
    return when {
        min != null && max != null -> "${fmt(min)}..${fmt(max)}"
        min != null -> "≥ ${fmt(min)}"
        max != null -> "≤ ${fmt(max)}"
        else -> null
    }
}

@Composable
private fun boundRoleLabel(role: ComfyUiPlaceholderRole?): String? = when (role) {
    null -> null
    ComfyUiPlaceholderRole.PROMPT -> stringResource(R.string.comfyui_role_prompt)
    ComfyUiPlaceholderRole.NEGATIVE -> stringResource(R.string.comfyui_role_negative)
    ComfyUiPlaceholderRole.SEED -> stringResource(R.string.comfyui_role_seed)
    ComfyUiPlaceholderRole.WIDTH -> stringResource(R.string.comfyui_role_width)
    ComfyUiPlaceholderRole.HEIGHT -> stringResource(R.string.comfyui_role_height)
    ComfyUiPlaceholderRole.BATCH -> stringResource(R.string.comfyui_role_batch)
    ComfyUiPlaceholderRole.IMAGE_1 -> stringResource(R.string.comfyui_role_image_1)
    ComfyUiPlaceholderRole.IMAGE_2 -> stringResource(R.string.comfyui_role_image_2)
    ComfyUiPlaceholderRole.IMAGE_3 -> stringResource(R.string.comfyui_role_image_3)
    ComfyUiPlaceholderRole.IMAGE_4 -> stringResource(R.string.comfyui_role_image_4)
}
