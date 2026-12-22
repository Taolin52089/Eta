package io.github.qilaiwing.eta.ui.components.chat

import androidx.collection.LruCache
import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaToolCatalog
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.agent.pixiv.PixivToolCatalog
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi

private val PIXIV_COLLAPSIBLE_BROWSE_ACTIONS = setOf(
    PixivActivityPayload.ACTION_SEARCH,
    PixivActivityPayload.ACTION_RANKING,
    PixivActivityPayload.ACTION_ARTIST,
    PixivActivityPayload.ACTION_RELATED,
    PixivActivityPayload.ACTION_BOOKMARKS,
)

private val MANGA_COLLAPSIBLE_BROWSE_ACTIONS = setOf(
    MangaActivityPayload.ACTION_SEARCH,
    MangaActivityPayload.ACTION_BROWSE,
    MangaActivityPayload.ACTION_FAVORITES,
)

private const val COLLAPSIBLE_CACHE_MAX_ENTRIES = 256
private val collapsibleBrowseCache = LruCache<String, Boolean>(COLLAPSIBLE_CACHE_MAX_ENTRIES)

/**
 * 判断一条工具活动消息是否属于“可按用户轮次折叠的纯浏览/检索类原生牌堆卡片”。
 * Running、认证提示、确认交互、错误卡，以及详情/阅读/下载/收藏写操作/签到卡绝不折叠。
 *
 * 使用轻量 LRU 缓存避免流式输出逐字重组时反复反序列化 12KB payload JSON。
 */
internal fun isCollapsibleBrowseToolMessage(message: AgentChatMessageUi): Boolean {
    if (message !is ToolActivityMessageUi) return false
    if (message.status != ToolActivityStatusUi.Success) return false
    val command = message.command
    if (command.isNullOrBlank()) return false
    val cacheKey = "${message.id}|${message.toolName}|${message.status.name}|${command.length}|${command.hashCode()}"
    collapsibleBrowseCache.get(cacheKey)?.let { return it }

    val result = when (message.toolName) {
        PixivToolCatalog.TOOL_NAME -> {
            val payload = PixivActivityPayload.decodeOrNull(command)
            if (payload == null ||
                payload.authRequired ||
                payload.confirmRequired ||
                payload.bookmark != null ||
                !payload.errorCode.isNullOrBlank() ||
                !payload.errorMessage.isNullOrBlank()
            ) {
                false
            } else {
                payload.action in PIXIV_COLLAPSIBLE_BROWSE_ACTIONS
            }
        }

        MangaToolCatalog.TOOL_NAME -> {
            val payload = MangaActivityPayload.decode(command)
            if (payload == null ||
                payload.loginRequired ||
                payload.confirmRequired ||
                payload.favoriteAction != null ||
                payload.checkin != null ||
                payload.download != null ||
                payload.album != null ||
                !payload.errorCode.isNullOrBlank() ||
                !payload.errorMessage.isNullOrBlank()
            ) {
                false
            } else {
                payload.action in MANGA_COLLAPSIBLE_BROWSE_ACTIONS
            }
        }

        else -> false
    }
    collapsibleBrowseCache.put(cacheKey, result)
    return result
}

/**
 * 在每个用户轮次（严格以 [UserMessageUi] 分隔，不在中间的 `AgentMessageUi` 处断开）内，
 * 按 `toolName` 独立分组折叠纯浏览/检索类原生卡片：
 * - 同工具在同一用户轮次内的连续探路/重搜（即使中间夹带了“我已找到画师 UID，正在拉取主页”等 `AgentMessageUi`），
 *   仅保留该工具在该轮次的最后一张卡片独立展示，较早的卡片收进工作过程分组；
 * - 不同工具（如同一轮先搜 JM 再搜 Pixiv）各自独立保留最后一张，绝不跨工具互相吞卡。
 */
internal fun resolveCollapsedBrowseMessageIds(
    messages: List<AgentChatMessageUi>,
): Set<String> {
    if (messages.size < 2) return emptySet()
    val collapsedIds = HashSet<String>()
    val turnBrowseIdsByTool = LinkedHashMap<String, MutableList<String>>(4)

    fun flushTurn() {
        for (toolIds in turnBrowseIdsByTool.values) {
            if (toolIds.size > 1) {
                for (i in 0 until toolIds.lastIndex) {
                    collapsedIds.add(toolIds[i])
                }
            }
        }
        turnBrowseIdsByTool.clear()
    }

    for (message in messages) {
        if (message is UserMessageUi) {
            flushTurn()
        } else if (message is ToolActivityMessageUi && isCollapsibleBrowseToolMessage(message)) {
            turnBrowseIdsByTool.getOrPut(message.toolName) { ArrayList(4) }.add(message.id)
        }
    }
    flushTurn()
    return collapsedIds
}
