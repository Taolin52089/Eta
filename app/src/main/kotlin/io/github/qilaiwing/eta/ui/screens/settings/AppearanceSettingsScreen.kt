package io.github.qilaiwing.eta.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearancePaletteStyle
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.data.model.MAX_APPEARANCE_DENSITY_SCALE
import io.github.qilaiwing.eta.data.model.MIN_APPEARANCE_DENSITY_SCALE
import io.github.qilaiwing.eta.data.model.normalizeAppearanceDensityScale
import io.github.qilaiwing.eta.data.repository.AppearanceSettingsRepository
import io.github.qilaiwing.eta.ui.app.LocalAppearanceSettings
import io.github.qilaiwing.eta.ui.app.LocalResolvedDarkMode
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.coui.EtaColors
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaDropdownItem
import io.github.qilaiwing.eta.ui.coui.EtaDropdownPreference
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaPaletteEngine
import io.github.qilaiwing.eta.ui.coui.EtaRadioButtonVisual
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaTextFieldSurface
import io.github.qilaiwing.eta.ui.coui.EtaSlider
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val MIN_DENSITY_PERCENT = (MIN_APPEARANCE_DENSITY_SCALE * 100f)
private const val MAX_DENSITY_PERCENT = (MAX_APPEARANCE_DENSITY_SCALE * 100f)
private val DEFAULT_ILLUSTRATION_GRADIENT = listOf(Color(0xFF406EFF), Color(0xFF55B9FA))
private val PREVIEW_WIDE_MIN_WIDTH = 560.dp

@Composable
internal fun AppearanceSettingsScreen(onBack: () -> Unit) {
    val appearance = LocalAppearanceSettings.current
    val isDark = LocalResolvedDarkMode.current
    val isBlurSupported = CouiDialogDefaults.isMaterialSupported()
    val coroutineScope = rememberCoroutineScope()

    var densityScaleDraft by remember {
        mutableFloatStateOf((appearance.densityScale * 100f).roundToInt().toFloat())
    }
    var showDensityScaleDialog by remember { mutableStateOf(false) }
    val densityScaleTextState = rememberTextFieldState()

    LaunchedEffect(appearance.densityScale) {
        densityScaleDraft = (appearance.densityScale * 100f).roundToInt().toFloat()
    }

    fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        coroutineScope.launch {
            AppearanceSettingsRepository.update(transform)
        }
    }

    fun commitDensityScale(percent: Float) {
        val clampedPercent = percent.roundToInt().coerceIn(
            MIN_DENSITY_PERCENT.roundToInt(),
            MAX_DENSITY_PERCENT.roundToInt(),
        )
        val normalizedScale = normalizeAppearanceDensityScale(clampedPercent / 100f)
        densityScaleDraft = (normalizedScale * 100f).roundToInt().toFloat()
        update { current -> current.copy(densityScale = normalizedScale) }
    }

    fun openDensityScaleDialog() {
        densityScaleTextState.setTextAndPlaceCursorAtEnd(densityScaleDraft.roundToInt().toString())
        showDensityScaleDialog = true
    }

    val paletteStyles = AppearancePaletteStyle.entries
    val paletteLabels = listOf(
        stringResource(R.string.appearance_palette_tonal_spot),
        stringResource(R.string.appearance_palette_neutral),
        stringResource(R.string.appearance_palette_vibrant),
        stringResource(R.string.appearance_palette_expressive),
        stringResource(R.string.appearance_palette_rainbow),
        stringResource(R.string.appearance_palette_fruit_salad),
        stringResource(R.string.appearance_palette_monochrome),
        stringResource(R.string.appearance_palette_fidelity),
        stringResource(R.string.appearance_palette_content),
        stringResource(R.string.appearance_palette_cmf),
    )
    val accentColors = AppearanceAccentColor.entries
    val accentLabels = listOf(
        stringResource(R.string.appearance_accent_system),
        stringResource(R.string.appearance_accent_blue),
        stringResource(R.string.appearance_accent_purple),
        stringResource(R.string.appearance_accent_pink),
        stringResource(R.string.appearance_accent_red),
        stringResource(R.string.appearance_accent_orange),
        stringResource(R.string.appearance_accent_yellow),
        stringResource(R.string.appearance_accent_green),
        stringResource(R.string.appearance_accent_teal),
    )

    ScaffoldPage(
        title = stringResource(R.string.appearance_title),
        onBack = onBack,
        // "Appearance & theme" 在 32sp 折叠大标题下会被截断；该页使用固定小标题并按宽度自适应字号，
        // 保证英文在窄屏/密度缩放下也完整可读，同时不改变其他页面的大标题样式。
        compactTitle = true,
        fitTitle = true,
        overlay = {
            DensityScaleDialog(
                show = showDensityScaleDialog,
                textState = densityScaleTextState,
                currentPercent = { densityScaleDraft },
                onDismiss = { showDensityScaleDialog = false },
                onConfirm = { percent ->
                    commitDensityScale(percent)
                    showDensityScaleDialog = false
                },
            )
        },
    ) {
        item(key = "appearance_preview") {
            // 双栏设置右侧详情窗格在中等平板上可能窄于 560.dp，按实际容器宽度决定插画比例而非全局窗口宽度。
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWideContainer = maxWidth >= PREVIEW_WIDE_MIN_WIDTH
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 12.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ThemeModePreview(
                        title = stringResource(R.string.appearance_theme_light),
                        appearance = appearance,
                        dark = false,
                        wide = isWideContainer,
                        isSelected = !isDark,
                        onClick = { update { current -> current.copy(themeMode = AppearanceThemeMode.LIGHT) } },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeModePreview(
                        title = stringResource(R.string.appearance_theme_dark),
                        appearance = appearance,
                        dark = true,
                        wide = isWideContainer,
                        isSelected = isDark,
                        onClick = { update { current -> current.copy(themeMode = AppearanceThemeMode.DARK) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "appearance_color") {
            EtaSettingsGroup {
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_theme_system),
                    checked = appearance.themeMode == AppearanceThemeMode.SYSTEM,
                    onCheckedChange = { followSystem ->
                        val nextMode = when {
                            followSystem -> AppearanceThemeMode.SYSTEM
                            isDark -> AppearanceThemeMode.DARK
                            else -> AppearanceThemeMode.LIGHT
                        }
                        update { current -> current.copy(themeMode = nextMode) }
                    },
                )
                EtaDivider()
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_monet),
                    checked = appearance.monetEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(monetEnabled = enabled) }
                    },
                )
                AnimatedVisibility(
                    visible = appearance.monetEnabled,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    Column {
                        EtaDivider()
                        EtaDropdownPreference(
                            title = stringResource(R.string.appearance_palette_style),
                            items = paletteLabels.map { label -> EtaDropdownItem(text = label) },
                            selectedIndex = appearance.paletteStyle.ordinal,
                            onSelectedIndexChange = { index ->
                                paletteStyles.getOrNull(index)?.let { style ->
                                    update { current -> current.copy(paletteStyle = style) }
                                }
                            },
                        )
                        EtaDivider()
                        EtaDropdownPreference(
                            title = stringResource(R.string.appearance_accent_color),
                            items = accentLabels.map { label -> EtaDropdownItem(text = label) },
                            selectedIndex = appearance.accentColor.ordinal,
                            onSelectedIndexChange = { index ->
                                accentColors.getOrNull(index)?.let { accent ->
                                    update { current -> current.copy(accentColor = accent) }
                                }
                            },
                        )
                        EtaDivider()
                        EtaSwitchItem(
                            title = stringResource(R.string.appearance_pure_black),
                            summary = stringResource(R.string.appearance_pure_black_summary),
                            checked = appearance.pureBlackEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(pureBlackEnabled = enabled) }
                            },
                        )
                    }
                }
            }
        }

        item(key = "appearance_interface") {
            EtaSettingsGroup(title = stringResource(R.string.appearance_group_interface)) {
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_blur),
                    summary = stringResource(R.string.appearance_blur_summary),
                    checked = appearance.progressiveBlurEnabled && isBlurSupported,
                    enabled = isBlurSupported,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(progressiveBlurEnabled = enabled) }
                    },
                )
                EtaDivider()
                EtaNavItem(
                    title = stringResource(R.string.appearance_density_scale),
                    summary = stringResource(R.string.appearance_density_scale_summary),
                    value = formatDensityScalePercent(densityScaleDraft),
                    onClick = ::openDensityScaleDialog,
                )
                // 拖动中只更新页内草稿，松手后再提交持久化，避免滑动期间高频触发全局密度重组。
                EtaSlider(
                    value = densityScaleDraft.coerceIn(MIN_DENSITY_PERCENT, MAX_DENSITY_PERCENT),
                    onValueChange = { value -> densityScaleDraft = value },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    valueRange = MIN_DENSITY_PERCENT..MAX_DENSITY_PERCENT,
                    steps = 2,
                    showTickMarks = true,
                    onValueChangeFinished = { commitDensityScale(densityScaleDraft) },
                )
            }
        }

        item(key = "appearance_navigation") {
            EtaSettingsGroup(title = stringResource(R.string.appearance_group_navigation)) {
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_swipe_dismiss),
                    summary = stringResource(R.string.appearance_swipe_dismiss_summary),
                    checked = appearance.swipeDismissEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(swipeDismissEnabled = enabled) }
                    },
                )
                EtaDivider()
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_predictive_back),
                    summary = stringResource(R.string.appearance_predictive_back_summary),
                    checked = appearance.predictiveBackEnabled,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(predictiveBackEnabled = enabled) }
                    },
                )
            }
        }

        item(key = "appearance_conversation") {
            EtaSettingsGroup(title = stringResource(R.string.appearance_group_conversation)) {
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_assistant_bubble),
                    summary = stringResource(R.string.appearance_assistant_bubble_summary),
                    checked = appearance.showAssistantBubble,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(showAssistantBubble = enabled) }
                    },
                )
                EtaDivider()
                EtaSwitchItem(
                    title = stringResource(R.string.appearance_thinking_process),
                    summary = stringResource(R.string.appearance_thinking_process_summary),
                    checked = appearance.showThinkingProcess,
                    onCheckedChange = { enabled ->
                        update { current -> current.copy(showThinkingProcess = enabled) }
                    },
                )
            }
        }
    }
}

@Composable
private fun DensityScaleDialog(
    show: Boolean,
    textState: TextFieldState,
    currentPercent: () -> Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    EtaDialog(
        visible = show,
        title = stringResource(R.string.appearance_density_scale),
        message = stringResource(R.string.appearance_density_scale_summary),
        onDismissRequest = onDismiss,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            style = CouiButtonStyle.Primary,
            onClick = {
                val percent = textState.text.toString().toIntOrNull()?.toFloat() ?: currentPercent()
                onConfirm(percent)
            },
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
        ),
    ) {
        EtaTextFieldSurface(modifier = Modifier.fillMaxWidth()) {
            TextField(
                modifier = Modifier.fillMaxWidth(),
                state = textState,
                inputTransformation = DigitsOnlyTransformation.maxLengthReject(3),
            )
        }
    }
}

@Composable
private fun ThemeModePreview(
    title: String,
    appearance: AppearanceSettings,
    dark: Boolean,
    wide: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeColors = EtaTheme.colors
    val primaryColor = themeColors.primary
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) primaryColor else primaryColor.copy(alpha = 0f),
        animationSpec = tween(durationMillis = 180),
        label = "themePreviewBorder",
    )
    val labelColor by animateColorAsState(
        targetValue = if (isSelected) primaryColor else themeColors.onSurfaceSecondary,
        animationSpec = tween(durationMillis = 180),
        label = "themePreviewLabel",
    )
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                selected = isSelected
            }
            .border(width = 3.dp, color = borderColor, shape = shape)
            .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)),
        ) {
            val monetColors = if (appearance.monetEnabled) {
                remember(appearance, dark) {
                    EtaPaletteEngine.generate(appearance = appearance, isDark = dark).colors
                }
            } else {
                null
            }
            ThemeModeIllustration(
                dark = dark,
                wide = wide,
                monetColors = monetColors,
            )
            EtaRadioButtonVisual(
                selected = isSelected,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(22.dp),
            )
        }
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            kind = CouiTextKind.ItemValue,
            color = labelColor,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThemeModeIllustration(
    dark: Boolean,
    wide: Boolean,
    monetColors: EtaColors?,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (wide) 2f else 1f),
    ) {
        if (monetColors != null) {
            drawRect(color = monetColors.background)
        } else {
            drawRect(brush = Brush.verticalGradient(DEFAULT_ILLUSTRATION_GRADIENT))
        }
        val illustrationWidth = size.width * if (wide) 0.7f else 1f
        val start = (size.width - illustrationWidth) / 2f
        val unitX = illustrationWidth / 680f
        val unitY = size.height / 680f
        val cornerUnit = minOf(unitX, unitY)
        val defaultPanelColor = if (dark) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f)
        val defaultLineColor = if (dark) Color.White.copy(alpha = 0.35f) else Color(0xFF285ABC).copy(alpha = 0.6f)
        for (index in 0..1) {
            val top = 148f + 208f * index
            val containerColor = when {
                monetColors == null -> defaultPanelColor
                index == 0 -> monetColors.secondaryContainerVariant
                else -> monetColors.surfaceContainer
            }
            val contentColor = when {
                monetColors == null -> defaultLineColor
                index == 0 -> monetColors.onSecondaryContainerVariant
                else -> monetColors.onSurfaceContainer
            }
            drawRoundRect(
                color = containerColor,
                topLeft = Offset(start + 48f * unitX, top * unitY),
                size = Size(584f * unitX, 176f * unitY),
                cornerRadius = CornerRadius(44f * cornerUnit),
            )
            for ((offset, width) in listOf(52f to 460f, 100f to 312f)) {
                drawRoundRect(
                    color = contentColor,
                    topLeft = Offset(start + 112f * unitX, (top + offset) * unitY),
                    size = Size(width * unitX, 24f * unitY),
                    cornerRadius = CornerRadius(12f * cornerUnit),
                )
            }
        }
    }
}

private val DigitsOnlyTransformation = InputTransformation {
    if (!asCharSequence().all { it.isDigit() }) revertAllChanges()
}

private fun formatDensityScalePercent(value: Float): String = "${value.roundToInt()}%"
