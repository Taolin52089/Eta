package io.github.qilaiwing.eta.ui.coui

import android.view.Gravity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class EtaOverlayTest {

    @Test
    fun etaDialog_staysResidentTogglesVisibilityDismissesOnBackAndRespectsPlacement() {
        ComposeTestHarness().use { h ->
            var visible by mutableStateOf(false)
            var placement by mutableStateOf(CouiDialogPlacement.Bottom)
            var dismissRequests = 0
            var finishedCount = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        Text(text = "ROOT", kind = CouiTextKind.ItemTitle)
                        EtaDialog(
                            visible = visible,
                            onDismissRequest = {
                                dismissRequests++
                                visible = false
                            },
                            confirmAction = CouiDialogAction("DLG_OK", { visible = false }),
                            title = "DLG_TITLE",
                            message = "DLG_BODY",
                            dismissAction = CouiDialogAction("DLG_CANCEL", { visible = false }),
                            placement = placement,
                            onDismissFinished = { finishedCount++ },
                        )
                    }
                }
            }
            h.pump()
            assertFalse("隐藏时不应渲染弹窗内容", h.allTexts.contains("DLG_TITLE"))

            // 常驻显隐：首次打开
            visible = true
            h.pump()
            assertTrue(h.allTexts.contains("DLG_TITLE"))
            assertTrue(h.allTexts.contains("DLG_BODY"))
            assertTrue(h.allTexts.contains("DLG_OK"))
            assertTrue(h.allTexts.contains("DLG_CANCEL"))
            val bottomDialog = requireNotNull(h.latestDialog()) { "COUI Dialog 应创建 Dialog 窗口" }
            assertEquals(
                Gravity.BOTTOM,
                bottomDialog.window!!.attributes.gravity and Gravity.VERTICAL_GRAVITY_MASK,
            )

            // 点击主操作关闭
            h.clickByText("DLG_OK")
            h.pump()
            h.settle()
            assertFalse(visible)
            assertFalse("退场后窗口内容应释放", h.allTexts.contains("DLG_TITLE"))
            assertTrue("退场完成后应回调 onDismissFinished", finishedCount >= 1)

            // 常驻组合仍在：再次打开，状态可逆
            visible = true
            h.pump()
            assertTrue(h.allTexts.contains("DLG_TITLE"))
            assertTrue(h.allTexts.contains("DLG_BODY"))

            // 返回键触发 onDismissRequest
            h.pressBackInDialog(requireNotNull(h.latestDialog()))
            h.pump()
            h.settle()
            assertEquals(1, dismissRequests)
            assertFalse(visible)
            assertFalse(h.allTexts.contains("DLG_TITLE"))

            // 大屏 / 显式 Center 时居中显示
            assertEquals(CouiDialogPlacement.Bottom, etaDialogPlacementForWidth(390.dp))
            assertEquals(CouiDialogPlacement.Bottom, etaDialogPlacementForWidth(599.dp))
            assertEquals(CouiDialogPlacement.Center, etaDialogPlacementForWidth(600.dp))
            assertEquals(CouiDialogPlacement.Center, etaDialogPlacementForWidth(900.dp))

            placement = CouiDialogPlacement.Center
            visible = true
            h.pump()
            val centerDialog = requireNotNull(h.latestDialog())
            assertEquals(Gravity.CENTER, centerDialog.window!!.attributes.gravity)
            visible = false
            h.pump()
            h.settle()
            assertFalse(h.allTexts.contains("DLG_TITLE"))
        }
    }

    @Test
    fun etaBottomSheet_booleanOverloadStaysResidentShowsTitleAndDismissesByActionAndBack() {
        ComposeTestHarness().use { h ->
            var visible by mutableStateOf(false)
            var cancelClicks = 0
            var dismissRequests = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        Text(text = "ROOT", kind = CouiTextKind.ItemTitle)
                        EtaBottomSheet(
                            visible = visible,
                            onDismissRequest = {
                                dismissRequests++
                                visible = false
                            },
                            title = "SHEET_TITLE",
                            leadingButton = etaSheetButton("SHEET_CANCEL") {
                                cancelClicks++
                                visible = false
                            },
                            trailingButton = etaSheetButton("SHEET_DONE") { visible = false },

                            scrollableContent = false,
                        ) {
                            Text(text = "SHEET_BODY", kind = CouiTextKind.ItemTitle)
                        }
                    }
                }
            }
            h.pump()
            assertFalse(h.allTexts.contains("SHEET_TITLE"))

            visible = true
            h.pump()
            assertTrue(h.allTexts.contains("SHEET_TITLE"))
            assertTrue(h.allTexts.contains("SHEET_BODY"))
            assertTrue(h.allTexts.contains("SHEET_CANCEL"))
            assertTrue(h.allTexts.contains("SHEET_DONE"))
            val dialog = requireNotNull(h.latestDialog()) { "COUI BottomSheet 应创建 Dialog 窗口" }
            assertNotNull(dialog.window)

            // 顶部按钮操作触发回调并退场
            h.clickByText("SHEET_CANCEL")
            h.pump()
            h.settle()
            assertEquals(1, cancelClicks)
            assertFalse(visible)
            assertFalse(h.allTexts.contains("SHEET_TITLE"))

            // 再次打开并由返回键关闭
            visible = true
            h.pump()
            assertTrue(h.allTexts.contains("SHEET_TITLE"))
            h.pressBackInDialog(requireNotNull(h.latestDialog()))
            h.pump()
            h.settle()
            assertEquals(1, dismissRequests)
            assertFalse(visible)
            assertFalse(h.allTexts.contains("SHEET_TITLE"))

            // 仍可再次打开（常驻组合）
            visible = true
            h.pump()
            assertTrue(h.allTexts.contains("SHEET_BODY"))
            visible = false
            h.pump()
            h.settle()
            assertFalse(h.allTexts.contains("SHEET_BODY"))
        }
    }

    @Test
    fun etaBottomSheet_stateOverloadDismissesOnBackAndRespectsPlacement() {
        ComposeTestHarness().use { h ->
            val visible = mutableStateOf(false)
            var placement by mutableStateOf(CouiDialogPlacement.Bottom)
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        Text(text = "ROOT", kind = CouiTextKind.ItemTitle)
                        EtaBottomSheet(
                            visible = visible,
                            onDismissRequest = { visible.value = false },
                            title = "STATE_SHEET_TITLE",
                            placement = placement,
                        ) {
                            Text(text = "STATE_SHEET_BODY", kind = CouiTextKind.ItemTitle)
                        }
                    }
                }
            }
            h.pump()
            assertFalse(h.allTexts.contains("STATE_SHEET_TITLE"))

            visible.value = true
            h.pump()
            assertTrue(h.allTexts.contains("STATE_SHEET_TITLE"))
            assertTrue(h.allTexts.contains("STATE_SHEET_BODY"))
            h.pressBackInDialog(requireNotNull(h.latestDialog()))
            h.pump()
            h.settle()
            assertFalse(visible.value)
            assertFalse(h.allTexts.contains("STATE_SHEET_TITLE"))

            placement = CouiDialogPlacement.Center
            visible.value = true
            h.pump()
            val centerDialog = requireNotNull(h.latestDialog())
            assertEquals(Gravity.CENTER, centerDialog.window!!.attributes.gravity)
            assertTrue(h.allTexts.contains("STATE_SHEET_BODY"))
            visible.value = false
            h.pump()
            h.settle()
            assertFalse(h.allTexts.contains("STATE_SHEET_BODY"))
        }
    }

    @Test
    fun etaDialogMaterial_fallsBackUnderRobolectricWithoutBackdropOrUnsupportedApi() {
        var capturedBackdrop: CouiBackdrop? = null
        ComposeTestHarness().use { h ->
            h.setContent {
                ProvideCouiMenuBackdrop { windowSource ->
                    Box(modifier = Modifier.then(windowSource)) {
                        capturedBackdrop = rememberCouiWindowBackdrop()
                    }
                }
            }
            h.pump()
            val backdrop = requireNotNull(capturedBackdrop) { "ProvideCouiMenuBackdrop 应提供非空窗口源" }
            assertTrue(isRobolectricRuntime())
            // Robolectric 下禁用材质，避免 MeshSpecification 失败
            assertNull(etaDialogMaterialFor(dark = true, backdrop = backdrop, materialSupported = true, robolectric = true))
            // 真机（API 33+ 且有窗口源）启用材质
            assertNotNull(etaDialogMaterialFor(dark = true, backdrop = backdrop, materialSupported = true, robolectric = false))
            assertNotNull(etaDialogMaterialFor(dark = false, backdrop = backdrop, materialSupported = true, robolectric = false))
            // 无窗口源或低版本回退纯色
            assertNull(etaDialogMaterialFor(dark = true, backdrop = null, materialSupported = true, robolectric = false))
            assertNull(etaDialogMaterialFor(dark = true, backdrop = backdrop, materialSupported = false, robolectric = false))
        }
    }

    @Test
    fun etaMenuPosition_prefersBelowFlipsAboveAndAvoidsIme() {
        val anchor = IntRect(left = 40, top = 1600, right = 1000, bottom = 1700)
        val window = IntRect(left = 0, top = 0, right = 1080, bottom = 2400)
        val popup = IntSize(width = 500, height = 400)
        // 下方空间充足：显示在锚点下方并左对齐
        assertEquals(IntOffset(40, 1718), computeEtaMenuPosition(anchor, window, popup, marginPx = 24, gapPx = 18))

        // 模拟 IME 弹出 600px：可见窗口底部 = 1800，下方放不下，翻到锚点上方
        val imeVisibleWindow = IntRect(left = 0, top = 0, right = 1080, bottom = 1800)
        assertEquals(
            IntOffset(40, 1182),
            computeEtaMenuPosition(anchor, imeVisibleWindow, popup, marginPx = 24, gapPx = 18),
        )

        // PopupPositionProvider 同样把 IME 高度从窗口底部扣除
        val ltr = LayoutDirection.Ltr
        assertEquals(
            IntOffset(40, 1718),
            EtaAnchoredPopupPositionProvider(imeBottomPx = 0, marginPx = 24, gapPx = 18)
                .calculatePosition(anchor, IntSize(1080, 2400), ltr, popup),
        )
        assertEquals(
            IntOffset(40, 1182),
            EtaAnchoredPopupPositionProvider(imeBottomPx = 600, marginPx = 24, gapPx = 18)
                .calculatePosition(anchor, IntSize(1080, 2400), ltr, popup),
        )

        // 水平方向夹在窗口安全边距内
        val rightAnchor = IntRect(left = 900, top = 100, right = 1070, bottom = 180)
        assertEquals(IntOffset(1080 - 24 - 500, 198), computeEtaMenuPosition(rightAnchor, window, popup, 24, 18))

        // 上下都放不下时选空间较大的一侧并夹在窗口内
        val tinyWindow = IntRect(left = 0, top = 0, right = 1080, bottom = 500)
        val tallPopup = IntSize(width = 300, height = 480)
        val clamped = computeEtaMenuPosition(IntRect(100, 200, 500, 260), tinyWindow, tallPopup, marginPx = 8, gapPx = 6)
        assertEquals(IntOffset(100, 12), clamped)
    }

    @Test
    fun etaTooltipPosition_centersFlipsAboveAndAvoidsIme() {
        val anchor = IntRect(left = 400, top = 400, right = 500, bottom = 450)
        val window = IntRect(left = 0, top = 0, right = 1000, bottom = 2000)
        val popup = IntSize(width = 200, height = 80)
        assertEquals(IntOffset(350, 458), computeEtaTooltipPosition(anchor, window, popup, 8, 8))
        assertEquals(IntOffset(350, 312), computeEtaTooltipPosition(anchor, window, popup, 8, 8, preferAbove = true))
        val imeWindow = IntRect(left = 0, top = 0, right = 1000, bottom = 520)
        assertEquals(IntOffset(350, 312), computeEtaTooltipPosition(anchor, imeWindow, popup, 8, 8))
        assertEquals(
            IntOffset(350, 312),
            EtaAnchoredPopupPositionProvider(imeBottomPx = 1480, marginPx = 8, gapPx = 8, tooltip = true)
                .calculatePosition(anchor, IntSize(1000, 2000), LayoutDirection.Ltr, popup),
        )
        // 水平方向夹在窗口内
        val edgeAnchor = IntRect(left = 5, top = 100, right = 60, bottom = 150)
        assertEquals(IntOffset(8, 158), computeEtaTooltipPosition(edgeAnchor, window, popup, 8, 8))
    }

    @Test
    fun etaSpinnerPreference_dualLineMenuSelectionDisabledOptionBackKeyAndDisabledRow() {
        ComposeTestHarness().use { h ->
            var selectedIndex by mutableIntStateOf(0)
            var rowEnabled by mutableStateOf(true)
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        Text(text = "ROOT", kind = CouiTextKind.ItemTitle)
                        EtaDropdownPreference(
                            title = "SPIN_TITLE",
                            summary = "SPIN_SUMMARY",
                            items = listOf(
                                EtaDropdownItem(text = "OPT_A", summary = "SUMMARY_A"),
                                EtaDropdownItem(text = "OPT_B", summary = "SUMMARY_B", enabled = false),
                                EtaDropdownItem(text = "OPT_C", summary = "SUMMARY_C"),
                            ),
                            selectedIndex = selectedIndex,
                            enabled = rowEnabled,
                            onSelectedIndexChange = { selectedIndex = it },
                        )
                    }
                }
            }
            h.pump()
            assertTrue(h.allTexts.contains("SPIN_TITLE"))
            assertTrue(h.allTexts.contains("SPIN_SUMMARY"))
            assertFalse("菜单默认收起", h.allTexts.contains("SUMMARY_A"))

            // 点击下拉行打开双行摘要菜单
            h.clickByText("SPIN_TITLE")
            h.pump()
            assertTrue(h.allTexts.contains("SUMMARY_A"))
            assertTrue(h.allTexts.contains("SUMMARY_B"))
            assertTrue(h.allTexts.contains("SUMMARY_C"))

            // 禁用项带 Disabled 语义且不触发选择
            val disabledNode = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "OPT_B" }
            } ?: error("禁用项应仍可被语义树发现，当前文本：${h.allTexts}")
            assertTrue(disabledNode.config.contains(SemanticsProperties.Disabled))
            val disabledInvoked = disabledNode.config[SemanticsActions.OnClick].action?.invoke()
            assertFalse(disabledInvoked == true)
            assertEquals(0, selectedIndex)

            // 选择可用项后关闭菜单并回传索引
            h.clickByText("OPT_C")
            h.pump()
            assertEquals(2, selectedIndex)
            assertFalse(h.allTexts.contains("SUMMARY_A"))

            // 再次打开，返回键关闭
            h.clickByText("SPIN_TITLE")
            h.pump()
            assertTrue(h.allTexts.contains("SUMMARY_A"))
            h.pressBackOnPopup()
            h.pump()
            assertFalse("返回键应关闭菜单", h.allTexts.contains("SUMMARY_A"))

            // 整行禁用时不可打开菜单
            rowEnabled = false
            h.pump()
            val disabledRow = h.clickableNodeWithText("SPIN_TITLE")
            assertTrue(disabledRow == null || disabledRow.config.contains(SemanticsProperties.Disabled))
            assertFalse(h.allTexts.contains("SUMMARY_A"))
        }
    }

    @Test
    fun etaMenu_choosesCouiMenuOnlyForPlainItemsOutsideRobolectric() {
        val plain = listOf(EtaMenuItem(1, "A"), EtaMenuItem(2, "B"))
        val withSummary = listOf(EtaMenuItem(1, "A", summary = "summary"))
        assertFalse(etaMenuNeedsCustomPopup(plain, robolectric = false))
        assertTrue(etaMenuNeedsCustomPopup(withSummary, robolectric = false))
        assertTrue(etaMenuNeedsCustomPopup(plain, robolectric = true))
        assertTrue(isRobolectricRuntime())
    }

    @Test
    fun etaAnchoredMenu_opensByTriggerClosesAndInvokesItem() {
        ComposeTestHarness().use { h ->
            var expanded by mutableStateOf(false)
            var selected by mutableStateOf(-1)
            val items = listOf(
                EtaMenuItem(value = 1, text = "ACT_ONE"),
                EtaMenuItem(value = 2, text = "ACT_TWO", contentColor = androidx.compose.ui.graphics.Color.Red, dividerBefore = true),
            )
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    EtaAnchoredMenu(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        items = items,
                        onItemClick = { item ->
                            expanded = false
                            selected = item.value
                        },
                    ) { open ->
                        Text(
                            text = "TRIGGER",
                            kind = CouiTextKind.ItemTitle,
                            modifier = Modifier.clickable(onClick = open),
                        )
                    }
                }
            }
            h.pump()
            assertFalse(h.allTexts.contains("ACT_ONE"))
            h.clickByText("TRIGGER")
            h.pump()
            assertTrue(expanded)
            assertTrue(h.allTexts.contains("ACT_ONE"))
            assertTrue(h.allTexts.contains("ACT_TWO"))
            h.clickByText("ACT_TWO")
            h.pump()
            assertEquals(2, selected)
            assertFalse(expanded)
            assertFalse(h.allTexts.contains("ACT_TWO"))
        }
    }

    @Test
    fun etaTooltip_showsBubbleDismissesOnBackAndHonorsDisable() {
        ComposeTestHarness().use { h ->
            lateinit var tipState: EtaTooltipState
            var enabled by mutableStateOf(true)
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    val state = rememberEtaTooltipState()
                    tipState = state
                    EtaTooltip(
                        text = "TIP_TEXT",
                        enabled = enabled,
                        state = state,
                    ) {
                        Text(text = "TIP_ANCHOR", kind = CouiTextKind.ItemTitle)
                    }
                }
            }
            h.pump()
            assertFalse(h.allTexts.contains("TIP_TEXT"))
            tipState.show()
            h.pump()
            assertTrue(h.allTexts.contains("TIP_TEXT"))
            h.pressBackOnPopup()
            h.pump()
            assertFalse("返回键应关闭提示", tipState.isVisible)
            assertFalse(h.allTexts.contains("TIP_TEXT"))

            // 提示打开期间被禁用：立即收起并保持关闭
            tipState.show()
            h.pump()
            assertTrue(h.allTexts.contains("TIP_TEXT"))
            enabled = false
            h.pump()
            assertFalse(tipState.isVisible)
            assertFalse(h.allTexts.contains("TIP_TEXT"))
        }
    }

    @Test
    fun etaRichTooltip_showsActionContentAndDismissesOnBack() {
        ComposeTestHarness().use { h ->
            lateinit var tipState: EtaTooltipState
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    val state = rememberEtaTooltipState()
                    tipState = state
                    EtaRichTooltip(
                        state = state,
                        tooltip = {
                            EtaTooltipSurfaceContainer {
                                Text(
                                    text = "RICH_ACTION",
                                    kind = CouiTextKind.ItemTitle,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                        },
                    ) {
                        Text(text = "RICH_ANCHOR", kind = CouiTextKind.ItemTitle)
                    }
                }
            }
            h.pump()
            assertFalse(h.allTexts.contains("RICH_ACTION"))
            tipState.show()
            h.pump()
            assertTrue(h.allTexts.contains("RICH_ACTION"))
            h.pressBackOnPopup()
            h.pump()
            assertFalse("返回键应关闭富提示", tipState.isVisible)
            assertFalse(h.allTexts.contains("RICH_ACTION"))
        }
    }
}

