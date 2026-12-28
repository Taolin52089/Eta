package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Scaffold
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarScrollBehavior
import com.itos.coui.layout.rememberCouiImeInsets
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.layout.WidePageContent
import io.github.qilaiwing.eta.ui.layout.horizontalCutoutPadding
import io.github.qilaiwing.eta.ui.layout.rememberIsWideScreen

/**
 * 二级列表页的统一 COUI 页面骨架：手机折叠大标题、宽屏固定小标题、COUI 顶栏渐进模糊、
 * 横屏安全区、宽屏内容居中、COUI 边界回弹与 IME 避让（rememberCouiImeInsets）均由此处统一提供，
 * 调用方不要再叠加 imePadding。
 */
@Composable
fun ScaffoldPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottomContent: (@Composable () -> Unit)? = null,
    overlay: @Composable () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    compactTitle: Boolean = false,
    fitTitle: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val surfaceColor = EtaTheme.colors.surface
    val density = LocalDensity.current
    val expandable = !compactTitle && !rememberIsWideScreen()
    val scrollBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scrollState = listState)
    val overscrollEffect = rememberCouiOverscrollEffect()

    val imeInsets = rememberCouiImeInsets()
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
            .windowInsetsPadding(imeInsets),
        containerColor = surfaceColor,
        windowInsets = couiHorizontalScaffoldInsets(),
        topBar = {
            AdaptiveTopAppBar(
                title = title,
                expandable = expandable,
                scrollBehavior = if (expandable) scrollBehavior else null,
                navigationIcon = { TopBarBackButton(onClick = onBack) },
                actions = actions,
                bottomContent = topBarBottomContent,
                fitTitle = fitTitle,
            )
        },
    ) { innerPadding ->
        val contentPadding = remember(scrollBehavior, innerPadding, density, expandable) {
            if (expandable) scrollBehavior.state.contentPadding(innerPadding, density) else innerPadding
        }
        WidePageContent { sidePadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalCutoutPadding()
                    .consumeWindowInsets(innerPadding)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = sidePadding,
                    top = contentPadding.calculateTopPadding(),
                    end = sidePadding,
                ),
                overscrollEffect = overscrollEffect,
            ) {
                content()
                item(key = "bottom_spacer") {
                    PageBottomSpacer()
                }
            }
        }
        overlay()
    }
}

/**
 * 自定义内容二级页的低层 COUI 页面骨架。调用方负责把顶部 padding、横向安全区与 nested scroll
 * 接入自己的内容；[sidePadding] 用于在宽屏限制实际内容宽度，滚动容器本身仍应保持全宽。
 */
@Composable
fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottomContent: (@Composable () -> Unit)? = null,
    overlay: @Composable () -> Unit = {},
    scrollBehavior: CouiTopAppBarScrollBehavior? = null,
    content: @Composable (
        paddingValues: PaddingValues,
        scrollBehavior: CouiTopAppBarScrollBehavior,
        sidePadding: Dp,
    ) -> Unit,
) {
    val surfaceColor = EtaTheme.colors.surface
    val density = LocalDensity.current
    val expandable = !rememberIsWideScreen()
    val fallbackBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { true })
    val activeBehavior = scrollBehavior ?: fallbackBehavior

    val imeInsets = rememberCouiImeInsets()
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
            .windowInsetsPadding(imeInsets),
        containerColor = surfaceColor,
        windowInsets = couiHorizontalScaffoldInsets(),
        topBar = {
            AdaptiveTopAppBar(
                title = title,
                expandable = expandable,
                scrollBehavior = if (expandable) activeBehavior else null,
                navigationIcon = { TopBarBackButton(onClick = onBack) },
                actions = actions,
                bottomContent = topBarBottomContent,
            )
        },
    ) { paddingValues ->
        val effectivePadding = remember(activeBehavior, paddingValues, density, expandable) {
            if (expandable) activeBehavior.state.contentPadding(paddingValues, density) else paddingValues
        }
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            WidePageContent { sidePadding ->
                content(effectivePadding, activeBehavior, sidePadding)
            }
            overlay()
        }
    }
}

@Composable
fun PageBottomSpacer(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .height(24.dp)
            .navigationBarsPadding(),
    )
}
