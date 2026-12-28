package io.github.qilaiwing.eta.ui.screens.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.browser.BrowserSessionSnapshot
import io.github.qilaiwing.eta.agent.browser.BrowserViewportMode
import io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun BrowserAddressBar(
    snapshot: BrowserSessionSnapshot,
    address: TextFieldState,
    focused: Boolean,
    onFocusChange: (Boolean) -> Unit,
    actionPending: Boolean,
    authMode: Boolean = false,
    onExit: () -> Unit,
    onGo: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onRefreshOrStop: () -> Unit,
    onToggleViewportMode: () -> Unit,
    onOpenExternal: () -> Unit,
    onClosePage: () -> Unit,
    onClearData: () -> Unit,
) {
    val colors = EtaTheme.colors
    val addressLabel = stringResource(R.string.browser_search_or_address)
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = !focused,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            Row {
                BrowserControlButton(
                    icon = EtaIcons.Back,
                    description = stringResource(if (snapshot.canGoBack) R.string.browser_back else R.string.action_back),
                    enabled = !snapshot.canGoBack || !actionPending,
                    onClick = if (snapshot.canGoBack) onBack else onExit,
                )
                BrowserControlButton(
                    icon = EtaIcons.NextForward,
                    description = stringResource(R.string.browser_forward),
                    enabled = snapshot.canGoForward && !actionPending,
                    onClick = onForward,
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .height(40.dp)
                .clip(CouiCapsuleShape)
                .background(CouiTheme.colorScheme.container)
                .padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaIcon(
                imageVector = if (snapshot.url.startsWith("https://")) EtaIcons.Lock else EtaIcons.GlobalVpn,
                contentDescription = null,
                modifier = Modifier.size(EtaIconSizes.Meta),
                tint = colors.onSurfaceVariantSummary,
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (address.text.isEmpty()) {
                    EtaText(
                        text = addressLabel,
                        style = EtaTheme.textStyles.body2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    state = address,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = EtaTheme.textStyles.body2.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                    onKeyboardAction = { onGo() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = addressLabel }
                        .onFocusChanged { onFocusChange(it.isFocused) },
                )
            }
            BrowserSubmitAction(
                focused = focused,
                canSubmit = address.text.isNotBlank() && !actionPending,
                onGo = onGo,
            )
        }
        AnimatedVisibility(
            visible = !focused,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            BrowserRefreshButton(
                loading = snapshot.isLoading,
                enabled = !focused && snapshot.available && (snapshot.isLoading || !actionPending),
                onClick = onRefreshOrStop,
            )
        }
        BrowserOverflowMenu(
            items = listOf(
                EtaMenuItem(
                    value = 0,
                    text = stringResource(
                        if (snapshot.viewportMode == BrowserViewportMode.DESKTOP) {
                            R.string.browser_stage_mobile_mode
                        } else {
                            R.string.browser_stage_desktop_mode
                        },
                    ),
                    enabled = !actionPending,
                ),
                EtaMenuItem(
                    value = 1,
                    text = stringResource(R.string.browser_open_external),
                    enabled = !authMode &&
                        (snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://")),
                ),
                EtaMenuItem(
                    value = 2,
                    text = stringResource(R.string.browser_close_page),
                    enabled = !authMode && snapshot.available && !actionPending,
                ),
                EtaMenuItem(
                    value = 3,
                    text = stringResource(R.string.browser_clear_shared_data),
                    enabled = !authMode && !actionPending,
                ),
            ),
            onSelect = { index ->
                when (index) {
                    0 -> onToggleViewportMode()
                    1 -> onOpenExternal()
                    2 -> onClosePage()
                    3 -> onClearData()
                }
            },
        )
    }
}

@Composable
private fun BrowserRefreshButton(
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(if (loading) R.string.browser_stop_loading else R.string.browser_refresh)
    val tint by animateColorAsState(
        targetValue = if (enabled) EtaTheme.colors.onSurface else EtaTheme.colors.disabledOnSecondaryVariant,
        animationSpec = tween(180),
        label = "browser_refresh_tint",
    )
    EtaIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        // 只交叉淡化图标，点击区域和地址框宽度不参与加载状态切换。
        Crossfade(
            targetState = loading,
            animationSpec = tween(180),
            modifier = Modifier.size(20.dp),
            label = "browser_refresh_icon",
        ) { isLoading ->
            EtaIcon(
                imageVector = if (isLoading) EtaIcons.Close1 else EtaIcons.Refresh,
                contentDescription = null,
                modifier = Modifier.size(EtaIconSizes.ListAction),
                tint = tint,
            )
        }
    }
}

@Composable
private fun BrowserSubmitAction(
    focused: Boolean,
    canSubmit: Boolean,
    onGo: () -> Unit,
) {
    // 操作槽保持固定宽度，输入动画只作用于图标，不改变网页的布局尺寸。
    Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = focused,
            enter = fadeIn() + slideInHorizontally { it / 2 },
            exit = fadeOut() + slideOutHorizontally { it / 2 },
        ) {
            BrowserControlButton(
                icon = EtaIcons.NextForward,
                description = stringResource(R.string.browser_search_or_address),
                enabled = focused && canSubmit,
                onClick = onGo,
                size = 36.dp,
            )
        }
    }
}

@Composable
private fun BrowserOverflowMenu(
    items: List<EtaMenuItem<Int>>,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    EtaAnchoredMenu(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        items = items,
        onItemClick = { item ->
            expanded = false
            if (item.enabled) onSelect(item.value)
        },
    ) { open ->
        BrowserControlButton(
            icon = EtaIcons.More,
            description = stringResource(R.string.action_more),
            onClick = open,
        )
    }
}

@Composable
private fun BrowserControlButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
) {
    EtaIconButton(onClick = onClick, enabled = enabled, minWidth = size, minHeight = size, modifier = modifier) {
        EtaIcon(
            imageVector = icon,
            contentDescription = description,
            modifier = iconModifier.size(EtaIconSizes.ListAction),
            tint = if (enabled) EtaTheme.colors.onSurface else EtaTheme.colors.disabledOnSecondaryVariant,
        )
    }
}
