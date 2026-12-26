package io.github.qilaiwing.eta.ui.screens.imagegen.comfy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.device.LocalNetworkPermission
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiHttp
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiWorkflow
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiSeedMode
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowProfile
import io.github.qilaiwing.eta.data.model.ImageGenAspectRatio
import io.github.qilaiwing.eta.data.model.ImageGenResolution
import io.github.qilaiwing.eta.ui.app.rememberLocalNetworkPermissionRequest
import io.github.qilaiwing.eta.ui.components.DecimalDigits
import io.github.qilaiwing.eta.ui.components.SecureTextField
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.screens.imagegen.ImageGenSettingsStore
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField

@Composable
internal fun ComfyUiConnectionCard(
    store: ImageGenSettingsStore,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settings = store.settings
    val comfy = remember(settings.comfyUi) { settings.comfyUi.normalizedStructureOnly() }
    val profiles = comfy.profiles
    val activeProfile = comfy.activeProfile()
    val activeProfileIndex = profiles.indexOfFirst { it.id == activeProfile.id }.coerceAtLeast(0)

    var secretVisible by remember { mutableStateOf(false) }
    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    var editingImg2Img by remember { mutableStateOf<Boolean?>(null) }
    var editingParamsImg2Img by remember { mutableStateOf<Boolean?>(null) }
    var saveEpoch by remember { mutableIntStateOf(0) }
    var wasSaving by remember { mutableStateOf(false) }

    // 保存成功后刷新数值型草稿输入框，防止用户清空或输入越界值后直接保存导致显示与落盘生效值不一致
    LaunchedEffect(store.saving) {
        if (wasSaving && !store.saving && store.errorMessage == null) {
            saveEpoch++
        }
        wasSaving = store.saving
    }

    fun editComfy(transform: (ComfyUiImageConfig) -> ComfyUiImageConfig) {
        val latest = store.settings
        store.edit(latest.copy(comfyUi = transform(latest.comfyUi.normalizedStructureOnly())))
    }

    val requestLocalNetworkPermission = rememberLocalNetworkPermissionRequest {
        permissionRefreshTick++
    }
    val localNetworkAccess = remember(permissionRefreshTick) {
        LocalNetworkPermission.accessState(context)
    }
    val needsLocalNetworkPermission =
        localNetworkAccess == LocalNetworkPermission.AccessState.DENIED &&
            ComfyUiHttp.isPrivateNetworkUrl(comfy.baseUrl)

    val authModes = listOf(ComfyUiAuthMode.NONE, ComfyUiAuthMode.BEARER, ComfyUiAuthMode.BASIC)
    val authLabels = listOf(
        stringResource(R.string.comfyui_auth_none),
        stringResource(R.string.comfyui_auth_bearer),
        stringResource(R.string.comfyui_auth_basic),
    )
    val seedModes = listOf(ComfyUiSeedMode.RANDOM, ComfyUiSeedMode.FIXED)
    val seedLabels = listOf(
        stringResource(R.string.comfyui_seed_mode_random),
        stringResource(R.string.comfyui_seed_mode_fixed),
    )
    val ratioList = ImageGenAspectRatio.entries
    val ratioLabels = ratioList.map { stringResource(it.displayLabelRes) }
    val resolutionList = ImageGenResolution.entries
    val resolutionLabels = listOf(stringResource(R.string.comfyui_resolution_follow_workflow)) +
        resolutionList.map { stringResource(it.displayLabelRes) } +
        stringResource(R.string.comfyui_resolution_custom)
    val customResolutionIndex = 1 + resolutionList.size
    val selectedResolutionIndex = when {
        activeProfile.hasCustomResolution -> customResolutionIndex
        activeProfile.followWorkflowSize -> 0
        else -> 1 + resolutionList.indexOf(activeProfile.defaultResolution).coerceAtLeast(0)
    }
    val profileLabels = profiles.mapIndexed { idx, profile ->
        profile.name.trim().ifEmpty {
            stringResource(R.string.comfyui_default_profile_name_numbered, idx + 1)
        }
    }

    val img2imgSlots = remember(activeProfile.img2img.taggedWorkflowJson) {
        if (activeProfile.img2img.isConfigured) {
            ComfyUiWorkflow.countImagePlaceholders(activeProfile.img2img.taggedWorkflowJson)
        } else {
            0
        }
    }

    EtaSettingsGroup(title = stringResource(R.string.comfyui_section_connection)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                state = rememberDraftTextFieldState(comfy.baseUrl) { value ->
                    editComfy { it.copy(baseUrl = value) }
                },
                title = stringResource(R.string.comfyui_field_base_url),
                modifier = Modifier.fillMaxWidth(),
                minLines = 1,
                maxLines = 1,
            )

            if (needsLocalNetworkPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StatusWarning.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EtaText(
                        text = stringResource(R.string.comfyui_local_network_title),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = StatusWarning,
                    )
                    EtaText(
                        text = stringResource(R.string.comfyui_local_network_summary),
                        fontSize = 12.sp,
                        color = EtaTheme.colors.onSurfaceVariantSummary,
                    )
                    EtaButton(
                        onClick = requestLocalNetworkPermission,
                        style = CouiButtonStyle.Secondary,
                    ) {
                        Text(text = stringResource(R.string.comfyui_local_network_grant), kind = CouiTextKind.Button)
                    }
                }
            }

            EtaDropdownPreference(
                title = stringResource(R.string.comfyui_auth_mode),
                items = authLabels.map { EtaDropdownItem(text = it) },
                selectedIndex = authModes.indexOf(comfy.authMode).coerceAtLeast(0),
                onSelectedIndexChange = { idx ->
                    editComfy { it.copy(authMode = authModes[idx]) }
                },
            )

            if (comfy.authMode == ComfyUiAuthMode.BASIC) {
                TextField(
                    state = rememberDraftTextFieldState(comfy.basicUsername) { value ->
                        editComfy { it.copy(basicUsername = value) }
                    },
                    title = stringResource(R.string.comfyui_field_basic_username),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 1,
                )
            }

            if (comfy.authMode != ComfyUiAuthMode.NONE) {
                SecureTextField(
                    state = rememberDraftTextFieldState(store.credentials.comfyApiKey) { value ->
                        store.editCredentials(store.credentials.copy(comfyApiKey = value))
                    },
                    label = stringResource(
                        if (comfy.authMode == ComfyUiAuthMode.BEARER) {
                            R.string.comfyui_field_bearer_token
                        } else {
                            R.string.comfyui_field_basic_password
                        },
                    ),
                    visible = secretVisible,
                    trailingIcon = {
                        EtaIconButton(onClick = { secretVisible = !secretVisible }) {
                            EtaIcon(
                                modifier = Modifier.size(EtaIconSizes.Standard),
                                imageVector = if (secretVisible) EtaIcons.Hide else EtaIcons.Show,
                                contentDescription = stringResource(R.string.comfyui_toggle_secret_visibility),
                            )
                        }
                    },
                )
            }

            EtaButton(
                onClick = {
                    store.comfyProbe.probe(
                        comfy = comfy,
                        secret = store.credentials.comfyApiKey,
                        onClearFeedback = { store.reportFeedback() },
                        onError = { err -> store.reportFeedback(error = err) },
                    )
                },
                enabled = !store.comfyProbe.probing && !store.testing && !store.saving,
                modifier = Modifier.fillMaxWidth(),
                style = CouiButtonStyle.Secondary,
            ) {
                Text(
                    text = stringResource(
                        if (store.comfyProbe.probing) R.string.comfyui_action_probing else R.string.comfyui_action_probe,
                    ),
                    kind = CouiTextKind.Button,
                )
            }

            store.comfyProbe.summary?.let { summary ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StatusSuccess.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    EtaText(
                        text = stringResource(R.string.comfyui_status_probe_success, summary),
                        fontSize = 12.sp,
                        color = StatusSuccess,
                    )
                }
            }
        }
    }

    EtaSettingsGroup(title = stringResource(R.string.comfyui_section_workflow)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EtaDropdownPreference(
                title = stringResource(R.string.comfyui_profile_selector),
                items = profileLabels.map { EtaDropdownItem(text = it) },
                selectedIndex = activeProfileIndex,
                onSelectedIndexChange = { idx ->
                    val target = profiles.getOrNull(idx) ?: return@EtaDropdownPreference
                    editComfy { it.selectProfile(target.id) }
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ComfySingleLineButton(
                    text = stringResource(R.string.comfyui_action_new_profile),
                    onClick = {
                        editComfy { current ->
                            val nextName = current.nextDefaultProfileName { num ->
                                resources.getString(R.string.comfyui_default_profile_name_numbered, num)
                            }
                            current.createProfile(name = nextName)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                ComfySingleLineButton(
                    text = stringResource(R.string.comfyui_action_delete_profile),
                    onClick = {
                        editComfy { it.deleteProfile(activeProfile.id) }
                    },
                    enabled = profiles.size > 1,
                    destructive = true,
                    modifier = Modifier.weight(1f),
                )
            }

            key(activeProfile.id) {
                TextField(
                    state = rememberDraftTextFieldState(activeProfile.name) { value ->
                        editComfy { it.updateActiveProfile { profile -> profile.copy(name = value) } }
                    },
                    title = stringResource(R.string.comfyui_field_profile_name),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 1,
                )
            }

            WorkflowSlotBlock(
                title = stringResource(R.string.comfyui_workflow_txt2img_title),
                summary = if (activeProfile.txt2img.isConfigured) {
                    stringResource(R.string.comfyui_workflow_status_txt2img_ready, activeProfile.txt2img.bindings.size)
                } else {
                    stringResource(R.string.comfyui_workflow_status_not_configured)
                },
                configured = activeProfile.txt2img.isConfigured,
                onConfigure = { editingImg2Img = false },
                onEditParams = { editingParamsImg2Img = false },
                onClear = { editComfy { it.clearActiveTxt2Img() } },
            )

            WorkflowSlotBlock(
                title = stringResource(R.string.comfyui_workflow_img2img_title),
                summary = when {
                    !activeProfile.img2img.isConfigured ->
                        stringResource(R.string.comfyui_workflow_status_not_configured)
                    img2imgSlots > 0 ->
                        stringResource(
                            R.string.comfyui_workflow_status_img2img_ready,
                            activeProfile.img2img.bindings.size,
                            img2imgSlots,
                        )
                    else ->
                        stringResource(R.string.comfyui_workflow_status_img2img_no_image_slot)
                },
                configured = activeProfile.img2img.isConfigured,
                onConfigure = { editingImg2Img = true },
                onEditParams = { editingParamsImg2Img = true },
                onClear = { editComfy { it.clearActiveImg2Img() } },
            )

            EtaDropdownPreference(
                title = stringResource(R.string.imagegen_default_aspect_ratio),
                summary = when {
                    activeProfile.hasCustomResolution -> stringResource(
                        R.string.comfyui_aspect_ratio_overridden_note,
                        activeProfile.customWidth,
                        activeProfile.customHeight,
                    )
                    activeProfile.followWorkflowSize -> stringResource(
                        R.string.comfyui_aspect_ratio_following_workflow_note,
                    )
                    else -> null
                },
                items = ratioLabels.map { EtaDropdownItem(text = it) },
                selectedIndex = ratioList.indexOf(activeProfile.defaultAspectRatio).coerceAtLeast(0),
                onSelectedIndexChange = { idx ->
                    val picked = ratioList.getOrNull(idx) ?: return@EtaDropdownPreference
                    editComfy { it.updateActiveProfile { profile -> profile.copy(defaultAspectRatio = picked) } }
                },
            )

            EtaDropdownPreference(
                title = stringResource(R.string.imagegen_default_resolution),
                items = resolutionLabels.map { EtaDropdownItem(text = it) },
                selectedIndex = selectedResolutionIndex,
                onSelectedIndexChange = { idx ->
                    when (idx) {
                        0 -> {
                            editComfy {
                                it.updateActiveProfile { profile ->
                                    profile.copy(
                                        followWorkflowSize = true,
                                        customWidth = 0,
                                        customHeight = 0,
                                    )
                                }
                            }
                        }
                        customResolutionIndex -> {
                            editComfy {
                                it.updateActiveProfile { profile ->
                                    val nextW = if (profile.customWidth > 0) {
                                        profile.customWidth
                                    } else {
                                        ComfyUiWorkflowProfile.DEFAULT_CUSTOM_DIMENSION
                                    }
                                    val nextH = if (profile.customHeight > 0) {
                                        profile.customHeight
                                    } else {
                                        ComfyUiWorkflowProfile.DEFAULT_CUSTOM_DIMENSION
                                    }
                                    profile.copy(
                                        followWorkflowSize = false,
                                        customWidth = nextW,
                                        customHeight = nextH,
                                    )
                                }
                            }
                        }
                        else -> {
                            val picked = resolutionList.getOrNull(idx - 1) ?: return@EtaDropdownPreference
                            editComfy {
                                it.updateActiveProfile { profile ->
                                    profile.copy(
                                        followWorkflowSize = false,
                                        defaultResolution = picked,
                                        customWidth = 0,
                                        customHeight = 0,
                                    )
                                }
                            }
                        }
                    }
                },
            )

            if (activeProfile.hasCustomResolution) {
                key(activeProfile.id, saveEpoch) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextField(
                                state = rememberDraftTextFieldState(activeProfile.customWidth.toString()) { raw ->
                                    val parsed = raw.trim().toIntOrNull()?.takeIf { it > 0 }
                                    if (parsed != null) {
                                        editComfy {
                                            it.updateActiveProfile { profile ->
                                                profile.copy(customWidth = parsed)
                                            }
                                        }
                                    }
                                },
                                inputTransformation = DecimalDigits,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                title = stringResource(R.string.comfyui_field_custom_width),
                                modifier = Modifier.weight(1f),
                                minLines = 1,
                                maxLines = 1,
                            )
                            TextField(
                                state = rememberDraftTextFieldState(activeProfile.customHeight.toString()) { raw ->
                                    val parsed = raw.trim().toIntOrNull()?.takeIf { it > 0 }
                                    if (parsed != null) {
                                        editComfy {
                                            it.updateActiveProfile { profile ->
                                                profile.copy(customHeight = parsed)
                                            }
                                        }
                                    }
                                },
                                inputTransformation = DecimalDigits,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                title = stringResource(R.string.comfyui_field_custom_height),
                                modifier = Modifier.weight(1f),
                                minLines = 1,
                                maxLines = 1,
                            )
                        }
                        EtaText(
                            text = stringResource(R.string.comfyui_custom_resolution_hint),
                            fontSize = 12.sp,
                            color = EtaTheme.colors.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            EtaDropdownPreference(
                title = stringResource(R.string.comfyui_seed_mode),
                items = seedLabels.map { EtaDropdownItem(text = it) },
                selectedIndex = seedModes.indexOf(activeProfile.seedMode).coerceAtLeast(0),
                onSelectedIndexChange = { idx ->
                    editComfy { it.updateActiveProfile { profile -> profile.copy(seedMode = seedModes[idx]) } }
                },
            )

            if (activeProfile.seedMode == ComfyUiSeedMode.FIXED) {
                key(activeProfile.id, saveEpoch) {
                    TextField(
                        state = rememberDraftTextFieldState(activeProfile.fixedSeed.toString()) { raw ->
                            val parsed = raw.trim().toLongOrNull()?.coerceIn(0L, ComfyUiWorkflow.MAX_SAFE_SEED)
                            if (parsed != null) {
                                editComfy { it.updateActiveProfile { profile -> profile.copy(fixedSeed = parsed) } }
                            }
                        },
                        inputTransformation = DecimalDigits,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        title = stringResource(R.string.comfyui_field_fixed_seed),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 1,
                    )
                }
            }

            key(activeProfile.id) {
                TextField(
                    state = rememberDraftTextFieldState(activeProfile.defaultNegativePrompt) { value ->
                        editComfy { it.updateActiveProfile { profile -> profile.copy(defaultNegativePrompt = value) } }
                    },
                    title = stringResource(R.string.comfyui_field_default_negative),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 3,
                )
            }

            key(saveEpoch) {
                TextField(
                    state = rememberDraftTextFieldState(comfy.timeoutSeconds.toString()) { raw ->
                        val parsed = raw.trim().toIntOrNull()
                        if (parsed != null &&
                            parsed in ComfyUiImageConfig.MIN_TIMEOUT_SECONDS..ComfyUiImageConfig.MAX_TIMEOUT_SECONDS
                        ) {
                            editComfy { it.copy(timeoutSeconds = parsed) }
                        }
                    },
                    inputTransformation = DecimalDigits,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    title = stringResource(R.string.comfyui_field_timeout_seconds),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 1,
                )
            }

            EtaText(
                text = stringResource(R.string.comfyui_privacy_note),
                fontSize = 12.sp,
                color = EtaTheme.colors.onSurfaceVariantSummary,
            )
        }
    }

    val dialogIsImg2Img = editingImg2Img
    ComfyUiWorkflowDialog(
        show = dialogIsImg2Img != null,
        isImg2Img = dialogIsImg2Img == true,
        initialTemplate = if (dialogIsImg2Img == true) activeProfile.img2img else activeProfile.txt2img,
        onDismiss = { editingImg2Img = null },
        onConfirm = { updatedTemplate ->
            val targetIsImg2Img = dialogIsImg2Img == true
            editComfy { current ->
                current.updateActiveProfile { profile ->
                    if (targetIsImg2Img) {
                        profile.copy(img2img = updatedTemplate)
                    } else {
                        profile.copy(txt2img = updatedTemplate)
                    }
                }
            }
            editingImg2Img = null
        },
    )

    val paramsIsImg2Img = editingParamsImg2Img
    ComfyUiWorkflowParamsDialog(
        show = paramsIsImg2Img != null,
        isImg2Img = paramsIsImg2Img == true,
        comfy = comfy,
        secret = store.credentials.comfyApiKey,
        initialTemplate = if (paramsIsImg2Img == true) activeProfile.img2img else activeProfile.txt2img,
        onDismiss = { editingParamsImg2Img = null },
        onConfirm = { updatedTemplate ->
            val targetIsImg2Img = paramsIsImg2Img == true
            editComfy { current ->
                current.updateActiveProfile { profile ->
                    if (targetIsImg2Img) {
                        profile.copy(img2img = updatedTemplate)
                    } else {
                        profile.copy(txt2img = updatedTemplate)
                    }
                }
            }
            editingParamsImg2Img = null
        },
    )
}

@Composable
private fun WorkflowSlotBlock(
    title: String,
    summary: String,
    configured: Boolean,
    onConfigure: () -> Unit,
    onEditParams: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(EtaTheme.colors.surfaceContainerHigh)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                EtaText(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = EtaTheme.colors.onSurface,
                )
                EtaText(
                    text = summary,
                    fontSize = 12.sp,
                    color = if (configured) StatusSuccess else EtaTheme.colors.onSurfaceVariantSummary,
                )
            }
            if (configured) {
                val clearColors = CouiButtonDefaults.primaryColors(StatusError)
                EtaButton(
                    onClick = onClear,
                    style = CouiButtonStyle.Primary,
                    colors = clearColors,
                ) {
                    Text(
                        text = stringResource(R.string.comfyui_action_clear_workflow),
                        kind = CouiTextKind.Button,
                        color = clearColors.content,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComfySingleLineButton(
                text = stringResource(R.string.comfyui_action_import_configure),
                onClick = onConfigure,
                modifier = Modifier.weight(1f),
            )
            ComfySingleLineButton(
                text = stringResource(R.string.comfyui_action_node_params),
                onClick = onEditParams,
                enabled = configured,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ComfySingleLineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val style = if (destructive) CouiButtonStyle.Primary else CouiButtonStyle.Secondary
    val colors = if (destructive) {
        CouiButtonDefaults.primaryColors(StatusError)
    } else {
        CouiButtonDefaults.secondaryColors()
    }
    val contentColor = when {
        !enabled -> colors.disabledContent
        destructive -> StatusError
        else -> colors.content
    }
    EtaButton(
        onClick = onClick,
        enabled = enabled,
        style = style,
        colors = colors,
        modifier = modifier,
    ) {
        Text(
            text = text,
            kind = CouiTextKind.Button,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
