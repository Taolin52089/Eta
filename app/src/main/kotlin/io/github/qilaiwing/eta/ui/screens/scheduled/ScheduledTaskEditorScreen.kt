package io.github.qilaiwing.eta.ui.screens.scheduled

import io.github.qilaiwing.eta.ui.coui.EtaIcons

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.picker.WheelPicker
import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.scheduler.ScheduledTaskScheduleCalculator
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.model.ScheduledTask
import io.github.qilaiwing.eta.data.model.ScheduledTaskCapabilities
import io.github.qilaiwing.eta.data.model.ScheduledTaskDeliveryMode
import io.github.qilaiwing.eta.data.model.ScheduledTaskMisfirePolicy
import io.github.qilaiwing.eta.data.model.ScheduledTaskPresets
import io.github.qilaiwing.eta.data.model.ScheduledTaskQuietHours
import io.github.qilaiwing.eta.data.model.ScheduledTaskSchedule
import io.github.qilaiwing.eta.data.model.ScheduledTaskSessionMode
import io.github.qilaiwing.eta.data.model.ScheduledTaskTriggerKind
import io.github.qilaiwing.eta.data.model.enabledModel
import io.github.qilaiwing.eta.data.repository.ProviderRepository
import io.github.qilaiwing.eta.data.repository.RuntimeConfigRepository
import io.github.qilaiwing.eta.data.repository.ScheduledTaskRepository
import io.github.qilaiwing.eta.ui.components.OptionalModelPickerContent
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.TopBarActionButton
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.AgentModelPickerProjector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
internal fun ScheduledTaskEditorScreen(
    taskId: String? = null,
    presetId: String? = null,
    onSaved: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val isEditing = !taskId.isNullOrBlank()
    val preset = remember(presetId) { ScheduledTaskPresets.find(presetId) }

    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val primaryProviderId by RuntimeConfigRepository.selectedProviderIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val primaryModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)

    var loadedExisting by remember(taskId) { mutableStateOf<ScheduledTask?>(null) }
    var initialized by remember(taskId, presetId) { mutableStateOf(false) }

    val presetDefaultName = preset?.let { stringResource(it.defaultNameRes) }.orEmpty()
    val presetPrompt = preset?.let { stringResource(it.promptRes) }.orEmpty()
    val nameState = remember(taskId, presetId) { TextFieldState(presetDefaultName) }
    val promptState = remember(taskId, presetId) { TextFieldState(presetPrompt) }
    var triggerKind by remember { mutableStateOf(preset?.schedule?.kind ?: ScheduledTaskTriggerKind.DAILY) }
    var hour by remember { mutableIntStateOf(preset?.schedule?.hour ?: 9) }
    var minute by remember { mutableIntStateOf(preset?.schedule?.minute ?: 0) }
    var daysOfWeek by remember { mutableStateOf(preset?.schedule?.daysOfWeek ?: setOf(1, 2, 3, 4, 5)) }
    var intervalMinutes by remember { mutableIntStateOf(preset?.schedule?.intervalMinutes ?: 120) }
    var onceDelayMinutes by remember { mutableIntStateOf(60) }
    var onceTriggerAtMs by remember { mutableLongStateOf(System.currentTimeMillis() + 60 * 60_000L) }
    val cronExpressionState = remember { TextFieldState("0 9 * * 1-5") }
    var deliveryMode by remember { mutableStateOf(preset?.deliveryMode ?: ScheduledTaskDeliveryMode.ALWAYS) }
    var showRunningNotification by remember { mutableStateOf(false) }
    var sessionMode by remember { mutableStateOf(preset?.sessionMode ?: ScheduledTaskSessionMode.ISOLATED) }
    var misfirePolicy by remember { mutableStateOf(ScheduledTaskMisfirePolicy.RUN_ONCE_WITHIN_WINDOW) }
    var quietHoursEnabled by remember { mutableStateOf(false) }
    var selectedModelId by remember { mutableStateOf<String?>(null) }
    var selectedReasoningEffort by remember { mutableStateOf<String?>(null) }
    var capabilities by remember { mutableStateOf(preset?.capabilities ?: ScheduledTaskCapabilities()) }
    var timeoutSeconds by remember { mutableIntStateOf(ScheduledTask.DEFAULT_TIMEOUT_SECONDS) }

    var showAdvanced by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    LaunchedEffect(taskId) {
        if (!taskId.isNullOrBlank()) {
            val existing = withContext(Dispatchers.IO) {
                ScheduledTaskRepository.getTask(taskId, context)
            }
            if (existing != null) {
                loadedExisting = existing
                nameState.setTextAndPlaceCursorAtEnd(existing.name)
                promptState.setTextAndPlaceCursorAtEnd(existing.prompt)
                triggerKind = existing.schedule.kind
                hour = existing.schedule.hour
                minute = existing.schedule.minute
                daysOfWeek = existing.schedule.daysOfWeek
                intervalMinutes = existing.schedule.intervalMinutes
                existing.schedule.triggerAtEpochMs?.let { onceTriggerAtMs = it }
                cronExpressionState.setTextAndPlaceCursorAtEnd(existing.schedule.cronExpression.ifBlank { "0 9 * * 1-5" })
                deliveryMode = existing.deliveryMode
                showRunningNotification = existing.showRunningNotification
                sessionMode = existing.sessionMode
                misfirePolicy = existing.misfirePolicy
                quietHoursEnabled = existing.quietHours.enabled
                selectedModelId = existing.modelId
                selectedReasoningEffort = existing.reasoningEffort
                capabilities = existing.capabilities
                timeoutSeconds = existing.timeoutSeconds
            }
        }
        initialized = true
    }

    val currentSchedule = remember(
        triggerKind, hour, minute, daysOfWeek, intervalMinutes, onceTriggerAtMs, cronExpressionState.text
    ) {
        ScheduledTaskSchedule(
            kind = triggerKind,
            triggerAtEpochMs = if (triggerKind == ScheduledTaskTriggerKind.ONCE) onceTriggerAtMs else null,
            hour = hour,
            minute = minute,
            daysOfWeek = daysOfWeek,
            intervalMinutes = intervalMinutes,
            cronExpression = cronExpressionState.text.toString().trim(),
        )
    }

    val previewNowMs = remember(currentSchedule, quietHoursEnabled) { System.currentTimeMillis() }
    val previewQuietHours = remember(quietHoursEnabled) { ScheduledTaskQuietHours(enabled = quietHoursEnabled) }
    val scheduleError = ScheduledTaskScheduleCalculator.validateSchedule(currentSchedule, previewNowMs)
    val nextRunTimestamp = remember(currentSchedule, previewNowMs, previewQuietHours, scheduleError) {
        if (scheduleError != null) {
            null
        } else {
            ScheduledTaskScheduleCalculator.computeNextRunAt(
                schedule = currentSchedule,
                afterMs = previewNowMs,
                quietHours = previewQuietHours,
            )
        }
    }
    val nextRunPreview = scheduleError
        ?: stringResource(
            R.string.scheduled_next_run_prefix,
            ScheduledTaskScheduleCalculator.formatNextRunLabel(nextRunTimestamp, previewNowMs),
        )

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val resolvedCustom = remember(providers, selectedModelId) {
        selectedModelId?.takeIf { it.isNotBlank() }?.let { providers.enabledModel(it) }
    }
    val primaryModelName = pickerState.selectedModel?.displayName
    val followTitle = stringResource(R.string.scheduled_model_follow_default)
    val followSubtitle = if (primaryModelName != null) {
        stringResource(R.string.scheduled_model_current_default, primaryModelName)
    } else {
        stringResource(R.string.scheduled_model_use_global_default)
    }
    val modelSummary = when {
        resolvedCustom != null -> "${resolvedCustom.provider.name} / ${resolvedCustom.model.displayName}"
        !primaryModelName.isNullOrBlank() ->
            stringResource(R.string.scheduled_model_follow_default_named, primaryModelName)
        else -> followTitle
    }
    val effectiveCapabilities = remember(providers, resolvedCustom, primaryModelId) {
        val target = resolvedCustom ?: providers.enabledModel(primaryModelId)
        target?.let { (provider, model) -> RuntimeConfigRepository.reasoningCapabilities(provider, model) }
    }
    val effortOptions = remember(effectiveCapabilities) {
        listOf<ReasoningEffort?>(null) + effectiveCapabilities?.selectableEfforts.orEmpty()
    }
    val effortLabels = effortOptions.map { effort ->
        when (effort) {
            null -> stringResource(R.string.scheduled_effort_follow_default)
            ReasoningEffort.DEFAULT -> stringResource(R.string.scheduled_effort_model_default)
            else -> effort.displayName
        }
    }
    val selectedEffortIndex = remember(effortOptions, selectedReasoningEffort) {
        val current = selectedReasoningEffort?.let(ReasoningEffort::fromWireValue)
        effortOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    }

    val canSave = initialized && !saving && nameState.text.isNotBlank() && promptState.text.isNotBlank() && scheduleError == null
    val onSaveClick: () -> Unit = {
        if (canSave) {
            saving = true
            scope.launch {
                val nowMs = System.currentTimeMillis()
                val existing = loadedExisting
                val finalSchedule = if (triggerKind == ScheduledTaskTriggerKind.ONCE && onceTriggerAtMs <= nowMs) {
                    currentSchedule.copy(triggerAtEpochMs = nowMs + onceDelayMinutes.coerceAtLeast(1) * 60_000L)
                } else {
                    currentSchedule
                }
                val taskToSave = (existing ?: ScheduledTask(
                    id = UUID.randomUUID().toString(),
                    name = nameState.text.toString().trim(),
                    prompt = promptState.text.toString().trim(),
                )).copy(
                    name = nameState.text.toString().trim(),
                    prompt = promptState.text.toString().trim(),
                    enabled = existing?.enabled ?: true,
                    schedule = finalSchedule,
                    misfirePolicy = misfirePolicy,
                    quietHours = ScheduledTaskQuietHours(enabled = quietHoursEnabled),
                    deliveryMode = deliveryMode,
                    showRunningNotification = showRunningNotification,
                    sessionMode = sessionMode,
                    modelId = selectedModelId,
                    reasoningEffort = selectedReasoningEffort,
                    capabilities = capabilities,
                    timeoutSeconds = timeoutSeconds,
                )
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        ScheduledTaskRepository.saveTask(
                            task = taskToSave,
                            nowMs = nowMs,
                            rescheduleAlarm = true,
                            context = context,
                        )
                    }
                }
                saving = false
                result.fold(
                    onSuccess = { saved -> onSaved(saved.id) },
                    onFailure = { failure ->
                        Toast.makeText(
                            context,
                            failure.message ?: resources.getString(R.string.scheduled_toast_save_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }

    val pageTitle = stringResource(
        if (isEditing) R.string.route_scheduled_task_edit else R.string.route_scheduled_task_new,
    )

    val triggerTabs = listOf(
        ScheduledTaskTriggerKind.DAILY to stringResource(R.string.scheduled_trigger_daily),
        ScheduledTaskTriggerKind.WEEKDAYS to stringResource(R.string.scheduled_trigger_weekdays),
        ScheduledTaskTriggerKind.WEEKLY to stringResource(R.string.scheduled_trigger_weekly),
        ScheduledTaskTriggerKind.INTERVAL to stringResource(R.string.scheduled_trigger_interval),
        ScheduledTaskTriggerKind.ONCE to stringResource(R.string.scheduled_trigger_once),
        ScheduledTaskTriggerKind.CRON to stringResource(R.string.scheduled_trigger_cron),
    )
    val deliveryOptions = listOf(
        ScheduledTaskDeliveryMode.ALWAYS to stringResource(R.string.scheduled_delivery_option_always),
        ScheduledTaskDeliveryMode.ON_CHANGE to stringResource(R.string.scheduled_delivery_option_on_change),
        ScheduledTaskDeliveryMode.SILENT to stringResource(R.string.scheduled_delivery_option_silent),
    )
    val sessionOptions = listOf(
        ScheduledTaskSessionMode.ISOLATED to stringResource(R.string.scheduled_session_option_isolated),
        ScheduledTaskSessionMode.DEDICATED to stringResource(R.string.scheduled_session_option_dedicated),
    )
    val misfireOptions = listOf(
        ScheduledTaskMisfirePolicy.RUN_ONCE_WITHIN_WINDOW to stringResource(R.string.scheduled_misfire_option_catchup),
        ScheduledTaskMisfirePolicy.SKIP to stringResource(R.string.scheduled_misfire_option_skip),
    )
    val timeoutChoices = remember { listOf(120, 300, 600, 900) }
    val timeoutLabels = listOf(
        stringResource(R.string.scheduled_timeout_2m),
        stringResource(R.string.scheduled_timeout_5m_recommended),
        stringResource(R.string.scheduled_timeout_10m),
        stringResource(R.string.scheduled_timeout_15m),
    )
    val intervalChoices = remember { listOf(15, 30, 60, 120, 240, 360, 720) }
    val onceDelayChoices = remember { listOf(15, 30, 60, 120, 360, 1440) }
    val onceDelayOptions = onceDelayChoices.map { mins ->
        mins to when {
            mins >= 1440 -> pluralStringResource(R.plurals.scheduled_delay_days, mins / 1440, mins / 1440)
            mins >= 60 -> pluralStringResource(R.plurals.scheduled_delay_hours, mins / 60, mins / 60)
            else -> pluralStringResource(R.plurals.scheduled_delay_minutes, mins, mins)
        }
    }

    var showTimePicker by remember { mutableStateOf(false) }
    var pickerDaysOfWeek by remember { mutableStateOf(daysOfWeek) }
    var pickerHour by remember { mutableIntStateOf(hour) }
    var pickerMinute by remember { mutableIntStateOf(minute) }
    ScaffoldPage(
        title = pageTitle,
        onBack = onBack,
        modifier = Modifier.imePadding(),
        actions = {
            TopBarActionButton(
                icon = EtaIcons.Ok,
                contentDescription = stringResource(R.string.action_save),
                enabled = canSave,
                onClick = onSaveClick,
            )
        },
        overlay = {
            EtaBottomSheet(
                visible = showModelSheet,
                title = stringResource(R.string.scheduled_field_model),
                onDismissRequest = { showModelSheet = false },
                scrollableContent = false,
            ) {
                OptionalModelPickerContent(
                    pickerState = pickerState,
                    selectedSecondaryModelId = resolvedCustom?.model?.id,
                    followTitle = followTitle,
                    followSubtitle = followSubtitle,
                    onSelectModel = { id ->
                        showModelSheet = false
                        selectedModelId = id
                    },
                )
            }
            EtaDialog(
                visible = showTimePicker,
                onDismissRequest = { showTimePicker = false },
                title = stringResource(R.string.scheduled_editor_trigger_time),
                confirmAction = CouiDialogAction(
                    text = stringResource(R.string.action_confirm),
                    onClick = {
                        hour = pickerHour
                        minute = pickerMinute
                        if (triggerKind == ScheduledTaskTriggerKind.WEEKLY) {
                            daysOfWeek = pickerDaysOfWeek
                        }
                        showTimePicker = false
                    },
                ),
                dismissAction = CouiDialogAction(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showTimePicker = false },
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WheelPicker(
                        value = pickerHour,
                        onValueChange = { pickerHour = it },
                        valueRange = 0..23,
                        label = "",
                        modifier = Modifier.weight(1f),
                    )
                    EtaText(
                        text = ":",
                        style = EtaTheme.textStyles.title1,
                        color = EtaTheme.colors.onSurface,
                    )
                    WheelPicker(
                        value = pickerMinute,
                        onValueChange = { pickerMinute = it },
                        valueRange = 0..59,
                        label = "",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (triggerKind == ScheduledTaskTriggerKind.WEEKLY) {
                    WeekdaySelectorRow(
                        selectedDays = pickerDaysOfWeek,
                        onToggleDay = { day ->
                            pickerDaysOfWeek = if (day in pickerDaysOfWeek && pickerDaysOfWeek.size > 1) {
                                pickerDaysOfWeek - day
                            } else {
                                pickerDaysOfWeek + day
                            }
                        },
                        horizontalPadding = 0.dp,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        },
    ) {
        item(key = "basic_content") {
            EtaSettingsGroup(title = stringResource(R.string.scheduled_editor_section_content)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextField(
                        state = nameState,
                        title = stringResource(R.string.scheduled_editor_name_label_with_example),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 1,
                        inputTransformation = InputTransformation.maxLengthTrim(80),
                    )
                    TextField(
                        state = promptState,
                        title = stringResource(R.string.scheduled_editor_prompt_label),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        maxLines = 10,
                        inputTransformation = InputTransformation.maxLengthTrim(8000),
                    )
                }
            }
        }

        item(key = "schedule_section") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EtaText(
                    text = stringResource(R.string.scheduled_editor_section_schedule),
                    style = EtaTheme.textStyles.subtitle,
                    color = EtaTheme.colors.onSurface,
                )
                EtaText(
                    text = nextRunPreview,
                    style = EtaTheme.textStyles.footnote1,
                    color = if (scheduleError != null) {
                        EtaTheme.colors.error
                    } else {
                        EtaTheme.colors.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                )
            }
            QuickOptionPillsRow(
                title = "",
                options = triggerTabs,
                selected = triggerKind,
                onSelect = { next ->
                    triggerKind = next
                    if (next == ScheduledTaskTriggerKind.ONCE && onceTriggerAtMs <= System.currentTimeMillis()) {
                        onceTriggerAtMs = System.currentTimeMillis() + onceDelayMinutes * 60_000L
                    }
                },
                onCardSurface = false,
            )
            EtaSettingsGroup {
                when (triggerKind) {
                    ScheduledTaskTriggerKind.DAILY,
                    ScheduledTaskTriggerKind.WEEKDAYS -> {
                        EtaNavItem(
                            title = stringResource(R.string.scheduled_editor_trigger_time),
                            summary = ScheduledTaskScheduleCalculator.formatHourMinute(hour, minute),
                            onClick = {
                                pickerHour = hour
                                pickerMinute = minute
                                showTimePicker = true
                            },
                        )
                    }
                    ScheduledTaskTriggerKind.WEEKLY -> {
                        val weekdaySummary = ScheduledTaskScheduleCalculator.describeSchedule(currentSchedule)
                        EtaNavItem(
                            title = stringResource(R.string.scheduled_editor_trigger_time),
                            summary = weekdaySummary,
                            onClick = {
                                pickerHour = hour
                                pickerMinute = minute
                                pickerDaysOfWeek = daysOfWeek
                                showTimePicker = true
                            },
                        )
                    }
                    ScheduledTaskTriggerKind.INTERVAL -> {
                        QuickOptionPillsRow(
                            title = stringResource(R.string.scheduled_editor_interval_label),
                            options = intervalChoices.map { it to ScheduledTaskScheduleCalculator.formatInterval(it) },
                            selected = intervalMinutes,
                            onSelect = { intervalMinutes = it },
                        )
                    }
                    ScheduledTaskTriggerKind.ONCE -> {
                        QuickOptionPillsRow(
                            title = stringResource(R.string.scheduled_editor_once_delay_label),
                            options = onceDelayOptions,
                            selected = onceDelayMinutes,
                            onSelect = { mins ->
                                onceDelayMinutes = mins
                                onceTriggerAtMs = System.currentTimeMillis() + mins * 60_000L
                            },
                        )
                    }
                    ScheduledTaskTriggerKind.CRON -> {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            TextField(
                                state = cronExpressionState,
                                title = stringResource(R.string.scheduled_editor_cron_label),
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 1,
                                maxLines = 1,
                                inputTransformation = InputTransformation.maxLengthTrim(80),
                            )
                        }
                    }
                }
            }
        }

        item(key = "delivery_section") {
            EtaSettingsGroup(title = stringResource(R.string.scheduled_editor_section_delivery)) {
                EtaDropdownPreference(
                    title = stringResource(R.string.scheduled_editor_result_notification),
                    items = deliveryOptions.map { EtaDropdownItem(text = it.second) },
                    selectedIndex = deliveryOptions.indexOfFirst { it.first == deliveryMode }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx -> deliveryMode = deliveryOptions[idx].first },
                )
                EtaSwitchItem(
                    title = stringResource(R.string.scheduled_editor_show_progress_title),
                    summary = stringResource(R.string.scheduled_editor_show_progress_summary),
                    checked = showRunningNotification,
                    onCheckedChange = { showRunningNotification = it },
                )
            }
        }

        item(key = "advanced_toggle") {
            EtaSettingsGroup {
                EtaNavItem(
                    title = stringResource(
                        if (showAdvanced) {
                            R.string.scheduled_editor_advanced_collapse
                        } else {
                            R.string.scheduled_editor_advanced_expand
                        },
                    ),
                    summary = if (showAdvanced) null else stringResource(R.string.scheduled_editor_advanced_summary),
                    onClick = { showAdvanced = !showAdvanced },
                )
            }
        }

        if (showAdvanced) {
            item(key = "advanced_model") {
                EtaSettingsGroup(title = stringResource(R.string.scheduled_editor_section_model)) {
                    EtaNavItem(
                        title = stringResource(R.string.scheduled_field_model),
                        summary = modelSummary,
                        onClick = { showModelSheet = true },
                    )
                    if (effortOptions.size > 1) {
                        EtaDropdownPreference(
                            title = stringResource(R.string.scheduled_editor_reasoning_effort),
                            items = effortLabels.map { EtaDropdownItem(text = it) },
                            selectedIndex = selectedEffortIndex,
                            onSelectedIndexChange = { idx ->
                                selectedReasoningEffort = effortOptions[idx]?.wireValue
                            },
                        )
                    }
                }
            }

            item(key = "advanced_caps") {
                EtaSettingsGroup(title = stringResource(R.string.scheduled_editor_section_capabilities)) {
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_cap_browser_title),
                        summary = stringResource(R.string.scheduled_cap_browser_summary),
                        checked = capabilities.browserTools,
                        onCheckedChange = { capabilities = capabilities.copy(browserTools = it) },
                    )
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_cap_device_read_title),
                        summary = stringResource(R.string.scheduled_cap_device_read_summary),
                        checked = capabilities.deviceReadTools,
                        onCheckedChange = { capabilities = capabilities.copy(deviceReadTools = it) },
                    )
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_cap_device_action_title),
                        summary = stringResource(R.string.scheduled_cap_device_action_summary),
                        checked = capabilities.deviceActionTools,
                        onCheckedChange = { capabilities = capabilities.copy(deviceActionTools = it) },
                    )
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_cap_terminal_title),
                        summary = stringResource(R.string.scheduled_cap_terminal_summary),
                        checked = capabilities.terminalTools,
                        onCheckedChange = { capabilities = capabilities.copy(terminalTools = it) },
                    )
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_cap_mcp_title),
                        summary = stringResource(R.string.scheduled_cap_mcp_summary),
                        checked = capabilities.mcpTools,
                        onCheckedChange = { capabilities = capabilities.copy(mcpTools = it) },
                    )
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_cap_gui_title),
                        summary = stringResource(R.string.scheduled_cap_gui_summary),
                        checked = capabilities.guiTools,
                        onCheckedChange = { capabilities = capabilities.copy(guiTools = it) },
                    )
                }
            }

            item(key = "advanced_session") {
                EtaSettingsGroup(title = stringResource(R.string.scheduled_editor_section_session_policy)) {
                    EtaDropdownPreference(
                        title = stringResource(R.string.scheduled_editor_session_mode),
                        items = sessionOptions.map { EtaDropdownItem(text = it.second) },
                        selectedIndex = sessionOptions.indexOfFirst { it.first == sessionMode }.coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> sessionMode = sessionOptions[idx].first },
                    )
                    EtaDropdownPreference(
                        title = stringResource(R.string.scheduled_editor_misfire_policy),
                        items = misfireOptions.map { EtaDropdownItem(text = it.second) },
                        selectedIndex = misfireOptions.indexOfFirst { it.first == misfirePolicy }.coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> misfirePolicy = misfireOptions[idx].first },
                    )
                    EtaSwitchItem(
                        title = stringResource(R.string.scheduled_editor_quiet_hours_title),
                        summary = stringResource(R.string.scheduled_editor_quiet_hours_summary),
                        checked = quietHoursEnabled,
                        onCheckedChange = { quietHoursEnabled = it },
                    )
                    EtaDropdownPreference(
                        title = stringResource(R.string.scheduled_editor_timeout),
                        items = timeoutLabels.map { EtaDropdownItem(text = it) },
                        selectedIndex = timeoutChoices.indexOf(timeoutSeconds).coerceAtLeast(1),
                        onSelectedIndexChange = { idx -> timeoutSeconds = timeoutChoices[idx] },
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekdaySelectorRow(
    selectedDays: Set<Int>,
    onToggleDay: (Int) -> Unit,
    horizontalPadding: Dp = 16.dp,
) {
    val labels = listOf(
        1 to stringResource(R.string.scheduled_weekday_narrow_mon),
        2 to stringResource(R.string.scheduled_weekday_narrow_tue),
        3 to stringResource(R.string.scheduled_weekday_narrow_wed),
        4 to stringResource(R.string.scheduled_weekday_narrow_thu),
        5 to stringResource(R.string.scheduled_weekday_narrow_fri),
        6 to stringResource(R.string.scheduled_weekday_narrow_sat),
        7 to stringResource(R.string.scheduled_weekday_narrow_sun),
    )
    val colors = EtaTheme.colors
    val isDark = EtaTheme.isDark
    val activeBg = colors.primary
    val activeFg = colors.onPrimary
    val inactiveBg = colors.onSurface.copy(alpha = if (isDark) 0.09f else 0.06f)
    val inactiveFg = colors.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        labels.forEach { (day, label) ->
            val selected = day in selectedDays
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (selected) activeBg else inactiveBg)
                    .clickable(role = Role.Checkbox) { onToggleDay(day) },
                contentAlignment = Alignment.Center,
            ) {
                EtaText(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) activeFg else inactiveFg,
                )
            }
        }
    }
}

@Composable
private fun <T> QuickOptionPillsRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onCardSurface: Boolean = true,
) {
    val colors = EtaTheme.colors
    val isDark = EtaTheme.isDark
    val inactiveBg = if (onCardSurface) {
        colors.onSurface.copy(alpha = if (isDark) 0.09f else 0.06f)
    } else {
        colors.surfaceContainer
    }
    val inactiveFg = if (onCardSurface) colors.onSurface else colors.onSurfaceVariantSummary
    val horizontalPadding = if (onCardSurface) 16.dp else 12.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title.isNotBlank()) {
            EtaText(
                text = title,
                fontSize = 13.sp,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = horizontalPadding),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val interactionSource = remember { MutableInteractionSource() }
                val bg by animateColorAsState(
                    targetValue = if (isSelected) colors.primary else inactiveBg,
                    animationSpec = tween(durationMillis = 160),
                    label = "quick_pill_bg",
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) colors.onPrimary else inactiveFg,
                    animationSpec = tween(durationMillis = 160),
                    label = "quick_pill_fg",
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(bg, RoundedCornerShape(18.dp))
                        .then(
                            if (isSelected || onCardSurface) {
                                Modifier
                            } else {
                                Modifier.border(
                                    width = 0.5.dp,
                                    color = colors.outline.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(18.dp),
                                )
                            },
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.RadioButton,
                        ) { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    EtaText(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        color = fg,
                    )
                }
            }
        }
    }
}
