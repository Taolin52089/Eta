package io.github.qilaiwing.eta.ui.screens.imagegen.comfy

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiWorkflow
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiWorkflowInspection
import io.github.qilaiwing.eta.data.model.ComfyUiFieldBinding
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiPlaceholderRole
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import io.github.qilaiwing.eta.ui.components.DialogActions
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ComfyUiWorkflowDialog(
    show: Boolean,
    isImg2Img: Boolean,
    initialTemplate: ComfyUiWorkflowTemplate,
    onDismiss: () -> Unit,
    onConfirm: (ComfyUiWorkflowTemplate) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceName by remember { mutableStateOf("") }
    var inspection by remember { mutableStateOf<ComfyUiWorkflowInspection?>(null) }
    var parseError by remember { mutableStateOf<String?>(null) }
    var loadingFile by remember { mutableStateOf(false) }
    var editingExistingTemplate by remember { mutableStateOf(false) }
    val selectedRoles = remember { mutableStateMapOf<Pair<String, String>, ComfyUiPlaceholderRole?>() }

    val availableRoles = remember(isImg2Img) {
        if (isImg2Img) {
            listOf<ComfyUiPlaceholderRole?>(null) + ComfyUiPlaceholderRole.entries
        } else {
            listOf<ComfyUiPlaceholderRole?>(null) + ComfyUiPlaceholderRole.entries.filterNot { it.isImageRole }
        }
    }
    val roleLabels = availableRoles.map { role -> roleDisplayLabel(role) }

    fun applyInspectionResult(
        result: ComfyUiWorkflowInspection,
        nextSourceName: String,
        existingBindings: List<ComfyUiFieldBinding>?,
    ) {
        sourceName = nextSourceName
        parseError = null
        inspection = result
        selectedRoles.clear()
        val existingByKey = existingBindings?.associate { (it.nodeId to it.inputKey) to it.role }
        result.candidates.forEach { candidate ->
            val key = candidate.nodeId to candidate.inputKey
            val resolvedRole = if (existingByKey != null) {
                existingByKey[key]
            } else {
                candidate.suggestedRole
            }
            val allowed = resolvedRole != null && resolvedRole in availableRoles
            selectedRoles[key] = if (allowed) resolvedRole else null
        }
    }

    LaunchedEffect(show, initialTemplate) {
        if (show) {
            parseError = null
            sourceName = initialTemplate.sourceName
            if (initialTemplate.isConfigured) {
                editingExistingTemplate = true
                loadingFile = true
                try {
                    val result = withContext(Dispatchers.IO) {
                        ComfyUiWorkflow.inspectWorkflow(initialTemplate.taggedWorkflowJson)
                    }
                    applyInspectionResult(
                        result = result,
                        nextSourceName = initialTemplate.sourceName,
                        existingBindings = initialTemplate.bindings.takeIf { it.isNotEmpty() },
                    )
                } catch (e: ImageGenException) {
                    inspection = null
                    selectedRoles.clear()
                    parseError = e.message
                } catch (t: Throwable) {
                    inspection = null
                    selectedRoles.clear()
                    parseError = t.message ?: context.getString(R.string.comfyui_error_workflow_invalid_json)
                } finally {
                    loadingFile = false
                }
            } else {
                editingExistingTemplate = false
                loadingFile = false
                inspection = null
                selectedRoles.clear()
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null || loadingFile) return@rememberLauncherForActivityResult
        loadingFile = true
        parseError = null
        scope.launch {
            try {
                val (pickedName, result) = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val maxRead = ComfyUiImageConfig.MAX_WORKFLOW_BYTES + 1
                        val chunk = ByteArray(8 * 1024)
                        val out = java.io.ByteArrayOutputStream()
                        while (true) {
                            val read = input.read(chunk)
                            if (read <= 0) break
                            if (out.size() + read > maxRead) {
                                throw ImageGenException(
                                    "COMFYUI_WORKFLOW_TOO_LARGE",
                                    context.getString(R.string.comfyui_error_workflow_too_large),
                                )
                            }
                            out.write(chunk, 0, read)
                        }
                        out.toByteArray()
                    } ?: throw ImageGenException(
                        "COMFYUI_READ_FAILED",
                        context.getString(R.string.comfyui_error_read_file_failed),
                    )
                    val decoded = bytes.toString(Charsets.UTF_8)
                    val displayName = resolveDisplayName(context, uri)
                    displayName to ComfyUiWorkflow.inspectWorkflow(decoded)
                }
                editingExistingTemplate = false
                applyInspectionResult(
                    result = result,
                    nextSourceName = pickedName,
                    existingBindings = null,
                )
            } catch (e: ImageGenException) {
                parseError = e.message
                inspection = null
                selectedRoles.clear()
            } catch (_: Throwable) {
                parseError = context.getString(R.string.comfyui_error_read_file_failed)
                inspection = null
                selectedRoles.clear()
            } finally {
                loadingFile = false
            }
        }
    }

    val missingTxt2ImgPrompt = !isImg2Img && inspection != null &&
        selectedRoles.values.none { it == ComfyUiPlaceholderRole.PROMPT }

    GlassDialog(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(
            if (isImg2Img) R.string.comfyui_dialog_import_img2img_title else R.string.comfyui_dialog_import_txt2img_title,
        ),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ComfySingleLineButton(
                text = stringResource(
                    if (loadingFile) R.string.comfyui_action_reading_file else R.string.comfyui_action_pick_json_file,
                ),
                onClick = {
                    if (!loadingFile) {
                        filePicker.launch(arrayOf("application/json", "text/*", "*/*"))
                    }
                },
                enabled = !loadingFile,
                modifier = Modifier.fillMaxWidth(),
            )

            parseError?.let { err ->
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

            inspection?.let { result ->
                Text(
                    text = stringResource(
                        R.string.comfyui_dialog_detected_summary,
                        result.nodeCount,
                        result.candidates.size,
                    ),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )

                if (result.candidates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.comfyui_dialog_no_candidates),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        result.candidates.forEach { candidate ->
                            val key = candidate.nodeId to candidate.inputKey
                            val currentRole = selectedRoles[key]
                            val selectedIdx = availableRoles.indexOf(currentRole).coerceAtLeast(0)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "#${candidate.nodeId} · ${candidate.nodeTitle}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                GlassDropdownPreference(
                                    title = candidate.inputKey,
                                    items = roleLabels,
                                    selectedIndex = selectedIdx,
                                    onSelectedIndexChange = { idx ->
                                        val picked = availableRoles.getOrNull(idx)
                                        // 非文本角色保持唯一性，切换时自动清除旧项
                                        if (picked != null && !picked.isTextRole) {
                                            selectedRoles.entries
                                                .filter { it.key != key && it.value == picked }
                                                .forEach { selectedRoles[it.key] = null }
                                        }
                                        selectedRoles[key] = picked
                                    },
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)),
                                    backdrop = currentGlassOverlayBackdrop(),
                                    insideMargin = PaddingValues(horizontal = 0.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (missingTxt2ImgPrompt) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StatusWarning.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.comfyui_dialog_txt2img_requires_prompt),
                        fontSize = 12.sp,
                        color = StatusWarning,
                    )
                }
            }

            DialogActions(
                confirmText = stringResource(R.string.comfyui_dialog_confirm_apply),
                onCancel = onDismiss,
                confirmEnabled = inspection != null && !loadingFile && !missingTxt2ImgPrompt,
                onConfirm = {
                    val result = inspection ?: return@DialogActions
                    val chosenBindings = result.candidates.mapNotNull { candidate ->
                        val role = selectedRoles[candidate.nodeId to candidate.inputKey] ?: return@mapNotNull null
                        ComfyUiFieldBinding(
                            nodeId = candidate.nodeId,
                            inputKey = candidate.inputKey,
                            role = role,
                            classType = candidate.classType,
                            nodeTitle = candidate.nodeTitle,
                            originalValue = candidate.originalValue,
                            originalValueType = candidate.originalValueType,
                        )
                    }
                    try {
                        val template = ComfyUiWorkflow.applyBindings(
                            rawWorkflowJson = result.normalizedPromptJson,
                            bindings = chosenBindings,
                            sourceName = sourceName,
                            previousBindings = if (editingExistingTemplate) initialTemplate.bindings else emptyList(),
                        )
                        onConfirm(template)
                    } catch (e: ImageGenException) {
                        parseError = e.message
                    }
                },
            )
        }
    }
}

@Composable
private fun roleDisplayLabel(role: ComfyUiPlaceholderRole?): String = stringResource(
    when (role) {
        null -> R.string.comfyui_role_none
        ComfyUiPlaceholderRole.PROMPT -> R.string.comfyui_role_prompt
        ComfyUiPlaceholderRole.NEGATIVE -> R.string.comfyui_role_negative
        ComfyUiPlaceholderRole.SEED -> R.string.comfyui_role_seed
        ComfyUiPlaceholderRole.WIDTH -> R.string.comfyui_role_width
        ComfyUiPlaceholderRole.HEIGHT -> R.string.comfyui_role_height
        ComfyUiPlaceholderRole.BATCH -> R.string.comfyui_role_batch
        ComfyUiPlaceholderRole.IMAGE_1 -> R.string.comfyui_role_image_1
        ComfyUiPlaceholderRole.IMAGE_2 -> R.string.comfyui_role_image_2
        ComfyUiPlaceholderRole.IMAGE_3 -> R.string.comfyui_role_image_3
        ComfyUiPlaceholderRole.IMAGE_4 -> R.string.comfyui_role_image_4
    },
)

private fun resolveDisplayName(context: android.content.Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()?.trim().orEmpty()
