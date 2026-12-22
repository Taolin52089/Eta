package io.github.qilaiwing.eta.ui.screens.pixiv

/** Pixiv 查看器信息抽屉附加数据的加载状态。 */
internal enum class PixivDrawerExtrasLoadState {
    Idle,
    Loading,
    Loaded,
    Failed,
}

/**
 * 是否应启动抽屉附加数据加载：
 * - 抽屉可见且插图已加载；
 * - 仍是当前作品；
 * - 尚未成功加载（Failed/Idle 可重试，Loading 由当前在途任务负责）。
 */
internal fun shouldStartPixivDrawerExtrasLoad(
    drawerVisible: Boolean,
    hasIllust: Boolean,
    currentIllustId: String,
    targetIllustId: String,
    state: PixivDrawerExtrasLoadState,
): Boolean = drawerVisible &&
    hasIllust &&
    targetIllustId.isNotBlank() &&
    targetIllustId == currentIllustId &&
    state != PixivDrawerExtrasLoadState.Loaded &&
    state != PixivDrawerExtrasLoadState.Loading

/** 抽屉关闭或切换作品导致加载被取消时，把 Loading 还原为 Idle 以便下次重新加载。 */
internal fun pixivDrawerExtrasStateAfterCancel(
    state: PixivDrawerExtrasLoadState,
): PixivDrawerExtrasLoadState =
    if (state == PixivDrawerExtrasLoadState.Loading) {
        PixivDrawerExtrasLoadState.Idle
    } else {
        state
    }

/** 异步加载结果回写前校验目标作品仍为当前作品，避免旧请求覆盖新作品状态。 */
internal fun isPixivAsyncResultCurrent(
    expectedIllustId: String,
    currentIllustId: String,
): Boolean = expectedIllustId.isNotBlank() && expectedIllustId == currentIllustId
