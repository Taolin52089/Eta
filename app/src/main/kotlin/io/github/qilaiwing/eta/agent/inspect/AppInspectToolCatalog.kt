/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/agent/inspect/AppInspectToolCatalog.kt
 * Modified for Eta: package renamed; full standard + advanced schema restored;
 * descriptions state the mandatory password redaction and FLAG_SECURE privacy boundary.
 */
package io.github.qilaiwing.eta.agent.inspect

import io.github.qilaiwing.eta.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

internal object AppInspectToolCatalog {
    const val TOOL_NAME = "app_inspect"

    fun appendTo(tools: JSONArray, advanced: Boolean = false) {
        val actions = if (advanced) {
            listOf("view_tree", "extract_list", "inspect_object", "find_instances")
        } else {
            listOf("view_tree", "extract_list")
        }
        val actionDescription = if (advanced) {
            "应用透视动作：view_tree 读取目标应用当前显示的页面内容与列表；" +
                "extract_list 一次提取当前列表中已加载的条目和图片/链接地址；" +
                "inspect_object 按 target_ref 查看应用内部对象字段或集合；" +
                "find_instances 按类名片段搜索应用内存中的对象。"
        } else {
            "应用透视动作：view_tree 读取目标应用当前显示的页面内容与列表（无障碍读不到页面时可用）；" +
                "extract_list 一次提取当前列表中已加载的条目和图片/链接地址。"
        }
        val description = if (advanced) {
            "应用透视（需 Root）：直接读取放行名单内其他应用当前显示的页面内容和应用内部数据，适合无障碍读不到页面或需要一次提取列表时使用。" +
                "默认禁止所有应用，仅放行名单中的应用可被透视；目标应用不在放行名单时不要反复调用，请提示用户到设置页的放行名单中添加。" +
                "高级模式还支持查看运行时对象和搜索内存实例；密码框始终隐藏，安全窗口和敏感字段过滤按设置页中的隐私选项生效。"
        } else {
            "应用透视（需 Root）：直接读取放行名单内其他应用当前显示的页面内容和已加载列表，适合无障碍读不到页面或需要一次提取列表时使用。" +
                "默认禁止所有应用，仅放行名单中的应用可被透视；目标应用不在放行名单时不要反复调用，请提示用户到设置页的放行名单中添加。" +
                "密码框和敏感字段强制隐藏，安全窗口（FLAG_SECURE）始终拦截。标准模式仅支持 view_tree / extract_list。"
        }

        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(actions))
                    .put("description", actionDescription),
            )
            .put(
                "package_name",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", 255)
                    .put("description", "可选，目标应用精确包名；省略时自动检测当前活跃显示屏的前台应用（目标应用也必须在放行名单中）"),
            )
            .put(
                "display_id",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 0)
                    .put("maximum", Int.MAX_VALUE)
                    .put("description", "可选，Android 显示屏 ID；省略时自动跟随当前活跃画布（主屏或后台虚拟屏）"),
            )
            .put(
                "target_ref",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", 32)
                    .put(
                        "description",
                        if (advanced) {
                            "可选，十六进制对象引用（如 0x12c04800），用于 extract_list 指定列表/Adapter 或 inspect_object 指定对象"
                        } else {
                            "可选，十六进制对象引用（如 0x12c04800），用于 extract_list 指定列表/Adapter"
                        },
                    ),
            )
            .put(
                "query",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", 128)
                    .put("description", "action=view_tree 时的可选文本/类名过滤词"),
            )
            .put(
                "include_gone",
                JSONObject()
                    .put("type", "boolean")
                    .put("default", false)
                    .put("description", "action=view_tree 时是否包含 GONE 不可见节点，默认 false"),
            )
            .put(
                "offset",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 0)
                    .put("maximum", 10_000)
                    .put("default", 0)
                    .put(
                        "description",
                        if (advanced) {
                            "extract_list / inspect_object 集合分页起始索引，默认 0"
                        } else {
                            "action=extract_list 集合分页起始索引，默认 0"
                        },
                    ),
            )
            .put(
                "limit",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("maximum", 50)
                    .put("default", 20)
                    .put(
                        "description",
                        if (advanced) {
                            "extract_list / inspect_object / find_instances 最多返回条数，默认 20，上限 50"
                        } else {
                            "action=extract_list 最多返回条数，默认 20，上限 50"
                        },
                    ),
            )
            .put(
                "max_depth",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("maximum", 4)
                    .put("default", 2)
                    .put(
                        "description",
                        if (advanced) {
                            "extract_list / inspect_object 嵌套对象展开深度，默认 2，上限 4"
                        } else {
                            "action=extract_list 嵌套对象展开深度，默认 2，上限 4"
                        },
                    ),
            )
            .put(
                "max_nodes",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("maximum", 300)
                    .put("default", 120)
                    .put("description", "action=view_tree 时最多返回节点数，默认 120，上限 300"),
            )

        if (advanced) {
            properties.put(
                "class_query",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", 192)
                    .put("description", "action=find_instances 时必填，要检索的类名片段（不区分大小写）"),
            )
        }

        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = description,
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", JSONArray().put("action"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
