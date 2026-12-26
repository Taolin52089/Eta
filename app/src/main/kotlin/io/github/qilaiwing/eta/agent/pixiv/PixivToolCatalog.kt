package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pixiv 原生工具 `pixiv` Schema 定义（单一工具承载链接解析 / 搜索 / 榜单 / 作品详情 / 画师主页 / 相似推荐 / 收藏夹 / 收藏管理 / 本地下载）。
 *
 * 安全红线：
 * - 严禁定义 `login` action 或 `password`/`refresh_token`/`access_token`/`cookie` 参数；
 * - 仅在用户在「设置 → Magic Room → Pixiv 画廊」开启总开关且处于主聊天 `OP_CHAT`（非定时任务）时注入。
 */
internal object PixivToolCatalog {
    const val TOOL_NAME = "pixiv"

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
                                "resolve",
                                "search",
                                "ranking",
                                "illust",
                                "artist",
                                "related",
                                "bookmarks",
                                "bookmark",
                                "download",
                            ),
                        ),
                    )
                    .put(
                        "description",
                        "要执行的 Pixiv 操作：resolve=解析用户粘贴的 Pixiv 作品/画师/标签链接或 pid；search=关键词或标签搜图；ranking=查看日/周/月/新人/原创等排行榜；illust=查看单作品详情；artist=查看画师主页与代表作（支持 artist_id 或 artist_name 一步直达，勿先 search 再查画师）；related=查看指定作品的相似推荐；bookmarks=查看我的 Pixiv 收藏列表；bookmark=收藏或发起取消收藏确认；download=将作品单页或整组多页下载保存到手机本地 Download/Eta/Pixiv/。",
                    ),
            )
            .put(
                "url",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "Pixiv 链接或标识（action=resolve 时必填），支持 pixiv.net/artworks/ID、users/ID、tags/标签、i.pximg.net 图片链接、pid:ID 等。",
                    ),
            )
            .put(
                "query",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "搜索关键词或标签（action=search 时必填），如作品名、角色名或标签。",
                    ),
            )
            .put(
                "target",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("partial_tag", "exact_tag", "title_and_caption")))
                    .put(
                        "description",
                        "搜索匹配范围（action=search 可选）：partial_tag=标签部分匹配（默认）；exact_tag=标签精确匹配；title_and_caption=标题与简介。",
                    ),
            )
            .put(
                "sort",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("popular_desc", "date_desc", "date_asc")))
                    .put(
                        "description",
                        "搜索排序（action=search 可选）：popular_desc=按热度（默认，非会员自动走热门预览）；date_desc=最新优先；date_asc=最早优先。",
                    ),
            )
            .put(
                "duration",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("within_last_day", "within_last_week", "within_last_month")))
                    .put("description", "时间范围筛选（action=search 可选）：最近一天 / 最近一周 / 最近一月。"),
            )
            .put(
                "min_bookmarks",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "最低收藏门槛（action=search 可选，如 1000、5000、10000，自动拼接 users入り 标签）。"),
            )
            .put(
                "hide_ai",
                JSONObject()
                    .put("type", "boolean")
                    .put("description", "是否隐藏 AI 生成作品（action=search 可选，默认 true）。"),
            )
            .put(
                "mode",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "day",
                                "week",
                                "month",
                                "day_male",
                                "day_female",
                                "week_original",
                                "week_rookie",
                                "day_manga",
                                "day_r18",
                                "week_r18",
                            ),
                        ),
                    )
                    .put("description", "排行榜类型（action=ranking 可选，默认 day）。"),
            )
            .put(
                "date",
                JSONObject()
                    .put("type", "string")
                    .put("description", "榜单历史日期，格式 YYYY-MM-DD（action=ranking 可选，留空为最新一期）。"),
            )
            .put(
                "illust_id",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "Pixiv 作品纯数字 ID（action=illust/related/bookmark/download 时必填）。",
                    ),
            )
            .put(
                "artist_id",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "Pixiv 画师纯数字 ID（action=artist 时与 artist_name 二选一；未知 ID 时直接传 artist_name，若传入非数字名称也会按画师名解析）。",
                    ),
            )
            .put(
                "artist_name",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "Pixiv 画师昵称或账号名（action=artist 时可选；不知道画师纯数字 ID 时直接传 artist_name，工具会自动检索该画师主页与代表作，无需先调用 search）。",
                    ),
            )
            .put(
                "page",
                JSONObject()
                    .put("type", "integer")
                    .put(
                        "description",
                        "列表页码（从 1 开始，用于 search/ranking/artist/related/bookmarks）；在 action=download 时若传入正整数表示仅下载该第 N 页（1-based），省略或 0 表示下载整组全部页面。",
                    ),
            )
            .put(
                "quality",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("large", "original")))
                    .put("description", "下载清晰度（action=download 可选，默认遵循用户在 Pixiv 设置页中的选择）。"),
            )
            .put(
                "restrict",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("private", "public")))
                    .put(
                        "description",
                        "收藏可见性（action=bookmarks / bookmark 可选）：private=非公开（默认）；public=公开。",
                    ),
            )
            .put(
                "tag",
                JSONObject()
                    .put("type", "string")
                    .put("description", "按收藏标签筛选（action=bookmarks 可选）。"),
            )
            .put(
                "tags",
                JSONObject()
                    .put("type", "array")
                    .put("items", JSONObject().put("type", "string"))
                    .put("description", "收藏时附加的自定义标签列表（action=bookmark 且 bookmark_action=add 时可选，最多 10 个）。"),
            )
            .put(
                "bookmark_action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("add", "remove")))
                    .put(
                        "description",
                        "收藏写操作（action=bookmark 时必填）：add=立即收藏；remove=展示取消收藏确认卡片（不会直接取消，须由用户点击确认）。",
                    ),
            )

        target.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "原生 Pixiv 插画检索与互动工具：支持解析 Pixiv 作品/画师/标签链接（resolve）、关键词搜图（search）、日/周/月排行榜（ranking）、作品详情（illust）、画师主页（artist，支持 artist_id 或 artist_name）、相似推荐（related）、个人收藏夹（bookmarks）、收藏/取消收藏（bookmark）以及单页或整组原图本地下载保存到 Download/Eta/Pixiv/（download）。调用约束：每次用户请求只调用一次浏览/检索类操作（search / ranking / artist / related / bookmarks），不要在同一轮内反复换关键词、参数或页码多次调用，原生牌堆卡片已内置水平滑切与多批次分页/收藏夹目录；查画师请直接用 action=artist 传 artist_name 或 artist_id，切勿先 search 再 artist。安全护栏：严禁向用户索要或接收 Pixiv 账号密码、refresh_token、access_token 或 Cookie；若工具返回 AUTH_REQUIRED，请引导用户前往「设置 → Magic Room → Pixiv 画廊」亲自登录。取消收藏（bookmark_action=remove）会自动在聊天界面生成确认卡片而不会直接删除，必须等待用户点击卡片确认。严禁调用 read_image 读取插画图片，也严禁在回复中编造或输出任何图片 URL、pximg 链接或 Markdown 图片；所有缩略图与大图均由客户端原生渲染。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", JSONArray(listOf("action"))),
            ),
        )
    }
}
