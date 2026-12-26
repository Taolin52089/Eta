package io.github.qilaiwing.eta.agent.manga

import io.github.qilaiwing.eta.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * 禁漫原生工具 `jm_manga` Schema 定义（单一工具承载搜索/分类榜单/详情/阅读/本地下载打包/收藏夹管理/每日签到）。
 *
 * 安全红线：
 * - 严禁定义 `login` action 或 `username`/`password`/`cookie` 参数；
 * - 仅在用户在「设置 → Magic Room → 禁漫阅读器」开启总开关且处于主聊天 `OP_CHAT`（非定时任务）时注入。
 */
internal object MangaToolCatalog {
    const val TOOL_NAME = "jm_manga"

    val names: Set<String> = setOf(TOOL_NAME)

    fun appendTo(target: JSONArray) {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "search",
                                "browse",
                                "detail",
                                "read",
                                "download",
                                "favorites",
                                "favorite",
                                "favorite_folder",
                                "checkin",
                            ),
                        ),
                    )
                    .put(
                        "description",
                        "操作类型：search=按关键词/作者/标签/角色/作品精准搜索漫画；browse=浏览分类目录或日/周/月热门排行榜；detail=查询指定漫画详情与章节列表；read=解析目标章节与断点并渲染可直接打开原生阅读器的卡片；download=将指定漫画整本或单话反混淆并打包下载到手机本地 Download/Eta/JMComic/；favorites=查看已登录账号的收藏夹列表与文件夹目录；favorite=添加收藏或发起取消收藏确认卡片；favorite_folder=新建收藏夹、将漫画移入收藏夹或发起删除收藏夹确认卡片；checkin=执行每日签到领取奖励。",
                    ),
            )
            .put(
                "query",
                JSONObject()
                    .put("type", "string")
                    .put("description", "搜索关键词（action=search 时必填）。"),
            )
            .put(
                "scope",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("all", "work", "author", "tag", "character")))
                    .put(
                        "description",
                        "精准搜索范围（action=search 时可选）：all=全部（默认）、work=原作/作品、author=作者/画师、tag=标签、character=角色。",
                    ),
            )
            .put(
                "category",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "all",
                                "doujin",
                                "single",
                                "short",
                                "hanman",
                                "meiman",
                                "cosplay",
                                "3d",
                                "another",
                            ),
                        ),
                    )
                    .put(
                        "description",
                        "分类目录（action=browse 时可选）：all=全部（默认）、doujin=同人、single=单本、short=短篇、hanman=韩漫、meiman=美漫、cosplay=Cosplay、3d=3D、another=其他。",
                    ),
            )
            .put(
                "time_range",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("all", "today", "week", "month")))
                    .put(
                        "description",
                        "榜单时间范围（action=browse 时可选，搭配 order=popular 生效）：all=总榜（默认）、today=日榜、week=周榜、month=月榜。",
                    ),
            )
            .put(
                "order",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("latest", "popular", "pictures", "likes", "score")))
                    .put(
                        "description",
                        "排序方式：latest=最新、popular=热门浏览、pictures=图片最多、likes=点赞最多、score=评分最高；search 默认 latest，browse 默认 popular。",
                    ),
            )
            .put(
                "page",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("description", "页码（从 1 开始），默认 1。"),
            )
            .put(
                "album_id",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "漫画本子 ID（纯数字，action=detail、read、download、favorite 以及 favorite_folder(folder_action=move) 时必填）。",
                    ),
            )
            .put(
                "format",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("pdf", "zip")))
                    .put(
                        "description",
                        "本地下载打包格式（action=download 时可选）：pdf=无膨胀 PDF（用户未指定格式时默认使用 pdf）；zip=原始画质图片压缩包（用户明确要求 zip/压缩包/图片包时使用）。",
                    ),
            )
            .put(
                "chapter_id",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "指定章节 ID（可选：action=read 时定位该话；action=download 时填写则仅下载该单话，与 chapter_index 均不填时下载整本全部章节）。",
                    ),
            )
            .put(
                "chapter_index",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put(
                        "description",
                        "指定第几话（从 1 开始，可选：action=read 时定位该话；action=download 时填写则仅下载该单话，与 chapter_id 均不填时下载整本全部章节）。",
                    ),
            )
            .put(
                "page_index",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("description", "指定起始页码（从 1 开始，可选，action=read 时使用）。"),
            )
            .put(
                "folder_id",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "收藏夹 ID：action=favorites 时默认 \"0\"（全部收藏）；action=favorite_folder 且 folder_action=move 或 delete 时必填（不可删除 \"0\"）。",
                    ),
            )
            .put(
                "folder_name",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "收藏夹名称：action=favorite_folder 且 folder_action=create 时必填（1..40 字）；delete/move 时仅作辅助说明，必须传入准确的 folder_id（delete 确认卡片将以服务端权威名称为准）。",
                    ),
            )
            .put(
                "favorite_action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("add", "remove")))
                    .put(
                        "description",
                        "收藏操作（action=favorite 时必填）：add=立即加入收藏；remove=展示取消收藏确认卡片（不会直接取消，须由用户点击确认）。",
                    ),
            )
            .put(
                "folder_action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("create", "move", "delete")))
                    .put(
                        "description",
                        "收藏夹文件夹操作（action=favorite_folder 时必填）：create=新建收藏夹；move=将指定漫画移入收藏夹；delete=展示删除收藏夹确认卡片（不会直接删除，须由用户点击确认）。",
                    ),
            )
            .put(
                "favorite_order",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("favorited", "updated")))
                    .put(
                        "description",
                        "收藏夹排序方式（action=favorites 时可选）：favorited=按收藏时间（默认）；updated=按漫画更新时间。",
                    ),
            )

        target.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "搜索禁漫漫画（支持按作者/标签/角色/作品精准检索）、浏览分类与日/周/月排行榜、查看本子详情与章节、渲染原生交互卡片与全屏阅读入口、将漫画打包为 PDF（默认）或 ZIP 下载保存到手机本地 Download/Eta/JMComic/，以及查看/管理已登录禁漫账号的收藏夹与每日签到。调用约束：每次用户请求只调用一次检索或浏览类操作（search / browse / favorites），不要在同一轮内反复更换关键词、scope 或 page 多次调用，原生卡片已内置封面牌堆水平滑切与多批次分页，并支持收藏夹目录切换；仅在用户明确要求查看特定本子或章节时再调用 detail / read。安全护栏：严禁向用户索要或接收禁漫账号、密码或 Cookie；若工具返回需要登录（AUTH_REQUIRED），请直接引导用户前往「设置 → Magic Room → 禁漫阅读器」亲自登录。取消收藏（favorite_action=remove）与删除收藏夹（folder_action=delete）会自动生成确认卡片且不会直接生效，必须等待用户在卡片上点击确认。严禁调用 read_image 读取漫画页，也严禁在回复中输出任何图片 URL、Markdown 图片或伪造链接；所有封面与漫画页面均由客户端原生渲染。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", JSONArray(listOf("action"))),
            ),
        )
    }
}
