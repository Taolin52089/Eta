package io.github.qilaiwing.eta.agent.virtualdisplay

/**
 * 虚拟屏几何轮询的异常隔离逻辑：即使没有 DisplayListener 回调、没有新帧，
 * 或单次 DisplayInfo 查询/刷新抛异常，也保证继续调度下一轮而不是让轮询永久停摆。
 */
internal object VirtualDisplayGeometryPolling {

    /**
     * 执行一轮轮询。
     *
     * @return true 表示会话仍存活且应继续调度下一轮；false 表示会话已失效或屏已不可用并已回收。
     */
    fun runIteration(
        isActive: () -> Boolean,
        isUsable: () -> Boolean,
        onUnusable: () -> Unit,
        refresh: () -> Unit,
        onError: (Throwable) -> Unit = {},
    ): Boolean {
        return try {
            if (!isActive()) return false
            if (!isUsable()) {
                runCatching(onUnusable)
                false
            } else {
                try {
                    refresh()
                } catch (throwable: Throwable) {
                    runCatching { onError(throwable) }
                }
                true
            }
        } catch (throwable: Throwable) {
            // isActive/isUsable 查询自身异常时继续兜底调度，避免轮询线程直接退出。
            runCatching { onError(throwable) }
            true
        }
    }
}
