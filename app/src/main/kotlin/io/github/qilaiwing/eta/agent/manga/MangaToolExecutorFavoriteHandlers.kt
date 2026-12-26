package io.github.qilaiwing.eta.agent.manga

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import org.json.JSONObject
internal fun MangaToolExecutor.handleFavorites(args: JSONObject): AgentModelClient.ToolResult {
    val page = args.optInt("page", 1).coerceAtLeast(1)
    val rawFolderId = args.optString("folder_id").trim()
    val folderId = if (rawFolderId.isEmpty()) {
        "0"
    } else {
        val clean = sanitizeFolderId(rawFolderId)
        if (clean.isEmpty()) {
            return failure(
                action = MangaActivityPayload.ACTION_FAVORITES,
                code = MangaErrorCode.INVALID_ARGUMENT,
                message = "无效的 folder_id：请传 \"0\"（全部收藏）或纯数字收藏夹 ID。",
            )
        }
        clean
    }
    val order = MangaFavoriteOrder.fromWireValue(
        args.optString("favorite_order").ifBlank { args.optString("order") },
    )

    return runSafely(MangaActivityPayload.ACTION_FAVORITES) {
        val dataSource = dataSourceProvider()
        val favPage = dataSource.fetchFavorites(
            page = page,
            folderId = folderId,
            order = order,
        )
        runController.throwIfCancelled()

        val safePage = favPage.page.coerceAtLeast(1)
        val hasNextApiPage = MangaBatchPager.computeHasNextApiPage(
            apiPage = safePage,
            pageItemCount = favPage.items.size,
            total = favPage.total,
            batchSize = MangaToolExecutor.MAX_CARD_SEARCH_ITEMS,
            pageSizeHint = favPage.items.size,
        )
        val effectiveTotal = if (favPage.total > 0) {
            favPage.total
        } else if (!hasNextApiPage) {
            favPage.items.size
        } else {
            0
        }
        val pagingMeta = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_FAVORITES,
            order = favPage.order,
            folderId = favPage.folderId,
            baseApiPage = safePage,
            apiPage = safePage,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = MangaToolExecutor.MAX_CARD_SEARCH_ITEMS,
            hasMore = favPage.items.size > MangaToolExecutor.MAX_CARD_SEARCH_ITEMS || hasNextApiPage,
            total = effectiveTotal,
        ).normalized()
        dataSource.batchPager?.seedPage(
            meta = pagingMeta,
            apiPage = safePage,
            items = favPage.items,
            total = favPage.total,
        )

        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_FAVORITES,
            order = favPage.order,
            page = safePage,
            total = effectiveTotal,
            items = favPage.items.take(MangaToolExecutor.MAX_CARD_SEARCH_ITEMS),
            folders = favPage.folders.take(MangaToolExecutor.MAX_CARD_FOLDERS),
            selectedFolderId = favPage.folderId,
            selectedFolderName = favPage.folderName,
            paging = pagingMeta,
        ).enforceBudget()

        val llmJson = buildFavoritesLlmJson(favPage)
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}

internal fun MangaToolExecutor.handleFavorite(args: JSONObject): AgentModelClient.ToolResult {
    val albumId = sanitizeAlbumId(args.optString("album_id"))
    if (albumId.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_FAVORITE,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=favorite 必须提供纯数字 album_id（漫画本子 ID）。",
        )
    }
    val favAction = args.optString("favorite_action").trim().lowercase()
    if (favAction != "add" && favAction != "remove") {
        return failure(
            action = MangaActivityPayload.ACTION_FAVORITE,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=favorite 必须提供 favorite_action（add 或 remove）。",
        )
    }

    if (favAction == "remove") {
        // 破坏性写入护栏：绝不从 LLM 调用直接向服务端取消收藏，必须先返回确认卡片
        val account = dataSourceProvider().currentAccount()
        if (account == null || account.expired) {
            val msg = if (account != null && account.expired) {
                "禁漫登录状态已过期，请前往「设置 → Magic Room → 禁漫阅读器」重新登录。"
            } else {
                "请先前往「设置 → Magic Room → 禁漫阅读器」登录禁漫账号。"
            }
            return failure(
                action = MangaActivityPayload.ACTION_FAVORITE,
                code = MangaErrorCode.AUTH_REQUIRED,
                message = msg,
            )
        }
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_FAVORITE,
            confirmRequired = true,
            errorCode = MangaErrorCode.CONFIRM_REQUIRED.name,
            favoriteAction = MangaFavoriteActionPayload(
                albumId = albumId,
                action = "remove",
                confirmed = false,
                message = "确认取消收藏 JM$albumId？",
                accountUid = account.uid.trim(),
            ),
        ).enforceBudget()
        val llmJson = JSONObject()
            .put("ok", false)
            .put("code", MangaErrorCode.CONFIRM_REQUIRED.name)
            .put("confirm_required", true)
            .put("executed", false)
            .put("action", MangaActivityPayload.ACTION_FAVORITE)
            .put("favorite_action", "remove")
            .put("album_id", albumId)
            .put("message", "取消收藏属于删除类操作，已在聊天界面生成确认卡片，尚未在服务端执行。请提醒用户点击卡片上的确认按钮以完成取消收藏。")
            .toString()
        return AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }

    return runSafely(MangaActivityPayload.ACTION_FAVORITE) {
        val result = dataSourceProvider().setFavorite(
            albumId = albumId,
            desiredAdded = true,
        )
        runController.throwIfCancelled()

        val cleanMsg = sanitizeNoUrls(result.message.take(400)).take(200)
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_FAVORITE,
            favoriteAction = MangaFavoriteActionPayload(
                albumId = result.albumId,
                action = "add",
                confirmed = true,
                alreadyInState = result.alreadyInTargetState,
                message = cleanMsg,
            ),
        ).enforceBudget()
        val llmJson = JSONObject()
            .put("ok", true)
            .put("action", MangaActivityPayload.ACTION_FAVORITE)
            .put("favorite_action", "add")
            .put("album_id", sanitizeIdForLlm(result.albumId))
            .put("already_in_state", result.alreadyInTargetState)
            .put("message", cleanMsg)
            .put("display_note", MangaToolExecutor.LLM_FAVORITE_NOTE)
            .toString()
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}

internal fun MangaToolExecutor.handleFavoriteFolder(args: JSONObject): AgentModelClient.ToolResult {
    val folderAction = args.optString("folder_action").trim().lowercase()
    when (folderAction) {
        "create" -> {
            val folderName = sanitizeNoUrls(args.optString("folder_name")).trim()
            if (folderName.isEmpty() || folderName.length > JmClient.MAX_FOLDER_NAME_LEN) {
                return failure(
                    action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                    code = MangaErrorCode.INVALID_ARGUMENT,
                    message = "folder_action=create 必须提供 1 到 ${JmClient.MAX_FOLDER_NAME_LEN} 字的 folder_name。",
                )
            }
            return runSafely(MangaActivityPayload.ACTION_FAVORITE_FOLDER) {
                val result = dataSourceProvider().createFavoriteFolder(folderName)
                runController.throwIfCancelled()
                val cleanMsg = sanitizeNoUrls(result.message.take(400)).take(200)
                val payload = MangaActivityPayload(
                    action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                    favoriteAction = MangaFavoriteActionPayload(
                        action = "create",
                        confirmed = true,
                        folderName = folderName,
                        message = cleanMsg,
                    ),
                ).enforceBudget()
                val llmJson = JSONObject()
                    .put("ok", true)
                    .put("action", MangaActivityPayload.ACTION_FAVORITE_FOLDER)
                    .put("folder_action", "create")
                    .put("folder_name", folderName)
                    .put("message", cleanMsg)
                    .put("display_note", MangaToolExecutor.LLM_FAVORITE_NOTE)
                    .toString()
                AgentModelClient.ToolResult(
                    content = llmJson,
                    images = emptyList(),
                    command = payload.encode(),
                )
            }
        }
        "move" -> {
            val albumId = sanitizeAlbumId(args.optString("album_id"))
            val folderId = sanitizeFolderId(args.optString("folder_id"))
            val folderNameHint = sanitizeNoUrls(args.optString("folder_name")).take(48)
            if (albumId.isEmpty() || folderId.isEmpty()) {
                return failure(
                    action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                    code = MangaErrorCode.INVALID_ARGUMENT,
                    message = "folder_action=move 必须同时提供纯数字 album_id 和 folder_id。",
                )
            }
            return runSafely(MangaActivityPayload.ACTION_FAVORITE_FOLDER) {
                val result = dataSourceProvider().moveFavoriteToFolder(
                    albumId = albumId,
                    folderId = folderId,
                )
                runController.throwIfCancelled()
                val cleanMsg = sanitizeNoUrls(result.message.take(400)).take(200)
                val payload = MangaActivityPayload(
                    action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                    favoriteAction = MangaFavoriteActionPayload(
                        albumId = albumId,
                        action = "move",
                        confirmed = true,
                        folderId = folderId,
                        folderName = folderNameHint,
                        message = cleanMsg,
                    ),
                ).enforceBudget()
                val llmJson = JSONObject()
                    .put("ok", true)
                    .put("action", MangaActivityPayload.ACTION_FAVORITE_FOLDER)
                    .put("folder_action", "move")
                    .put("album_id", albumId)
                    .put("folder_id", folderId)
                    .put("folder_name", folderNameHint)
                    .put("message", cleanMsg)
                    .put("display_note", MangaToolExecutor.LLM_FAVORITE_NOTE)
                    .toString()
                AgentModelClient.ToolResult(
                    content = llmJson,
                    images = emptyList(),
                    command = payload.encode(),
                )
            }
        }
        "delete" -> {
            val folderId = sanitizeFolderId(args.optString("folder_id"))
            if (folderId.isEmpty() || folderId == "0") {
                return failure(
                    action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                    code = MangaErrorCode.INVALID_ARGUMENT,
                    message = "folder_action=delete 必须提供非默认的纯数字 folder_id（不可删除全部收藏夹 \"0\"）。",
                )
            }
            // 破坏性写入护栏：先经服务端校验权威收藏夹列表，绝不轻信 LLM 传入的 folder_name，且绝不直接删除
            return runSafely(MangaActivityPayload.ACTION_FAVORITE_FOLDER) {
                val dataSource = dataSourceProvider()
                val account = dataSource.currentAccount()
                if (account == null || account.expired) {
                    val msg = if (account != null && account.expired) {
                        "禁漫登录状态已过期，请前往「设置 → Magic Room → 禁漫阅读器」重新登录。"
                    } else {
                        "请先前往「设置 → Magic Room → 禁漫阅读器」登录禁漫账号。"
                    }
                    throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
                }
                val favPage = dataSource.fetchFavorites(page = 1, folderId = "0")
                runController.throwIfCancelled()

                val matchedFolder = favPage.folders.firstOrNull { it.folderId == folderId }
                    ?: return@runSafely failure(
                        action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                        code = MangaErrorCode.NOT_FOUND,
                        message = "收藏夹 #$folderId 不存在，请先查看收藏夹列表核对。",
                    )

                val verifiedFolderName = sanitizeNoUrls(matchedFolder.name.take(120)).take(48)
                val label = if (verifiedFolderName.isNotBlank()) {
                    "「$verifiedFolderName」(#$folderId)"
                } else {
                    "#$folderId"
                }
                val payload = MangaActivityPayload(
                    action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
                    confirmRequired = true,
                    errorCode = MangaErrorCode.CONFIRM_REQUIRED.name,
                    favoriteAction = MangaFavoriteActionPayload(
                        action = "delete",
                        confirmed = false,
                        folderId = folderId,
                        folderName = verifiedFolderName,
                        message = "确认删除收藏夹 $label？",
                        accountUid = account.uid.trim(),
                    ),
                ).enforceBudget()
                val llmJson = JSONObject()
                    .put("ok", false)
                    .put("code", MangaErrorCode.CONFIRM_REQUIRED.name)
                    .put("confirm_required", true)
                    .put("executed", false)
                    .put("action", MangaActivityPayload.ACTION_FAVORITE_FOLDER)
                    .put("folder_action", "delete")
                    .put("folder_id", folderId)
                    .put("folder_name", verifiedFolderName)
                    .put("message", "删除收藏夹属于破坏性操作，已校验收藏夹为 $label 并在聊天界面生成确认卡片，尚未在服务端执行。请提醒用户点击卡片上的确认按钮以完成删除。")
                    .toString()
                AgentModelClient.ToolResult(
                    content = llmJson,
                    images = emptyList(),
                    command = payload.encode(),
                )
            }
        }
        else -> return failure(
            action = MangaActivityPayload.ACTION_FAVORITE_FOLDER,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=favorite_folder 必须提供 folder_action（create、move 或 delete）。",
        )
    }
}

internal fun MangaToolExecutor.handleCheckin(): AgentModelClient.ToolResult {
    return runSafely(MangaActivityPayload.ACTION_CHECKIN) {
        val result = dataSourceProvider().dailyCheckin()
        runController.throwIfCancelled()

        val cleanMsg = sanitizeNoUrls(result.message.take(400)).take(200)
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_CHECKIN,
            checkin = MangaCheckinPayload(
                alreadyCheckedIn = result.alreadyCheckedIn,
                message = cleanMsg,
            ),
        ).enforceBudget()
        val llmJson = JSONObject()
            .put("ok", true)
            .put("action", MangaActivityPayload.ACTION_CHECKIN)
            .put("already_checked_in", result.alreadyCheckedIn)
            .put("message", cleanMsg)
            .put("display_note", MangaToolExecutor.LLM_FAVORITE_NOTE)
            .toString()
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}
