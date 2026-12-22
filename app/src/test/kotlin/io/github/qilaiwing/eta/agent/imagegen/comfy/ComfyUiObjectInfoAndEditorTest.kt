package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiPlaceholderRole
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowProfile
import io.github.qilaiwing.eta.data.model.ImageGenAspectRatio
import io.github.qilaiwing.eta.data.model.ImageGenBackend
import io.github.qilaiwing.eta.data.model.ImageGenCredentials
import io.github.qilaiwing.eta.data.model.ImageGenResolution
import io.github.qilaiwing.eta.data.model.ImageGenSettings
import io.github.qilaiwing.eta.data.repository.ImageGenSettingsRepository
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ComfyUiObjectInfoAndEditorTest {

    @Before
    fun setUp() {
        ComfyUiObjectInfo.clearCache()
    }

    @After
    fun tearDown() {
        ComfyUiObjectInfo.clearCache()
    }

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    @Test
    fun `parseNodeSpec handles legacy combo, V3 combo, dynamic combo skip, and raw Windows paths`() {
        val rawJson = """
            {
              "UNETLoader": {
                "display_name": "Load Diffusion Model",
                "category": "advanced/loaders",
                "input": {
                  "required": {
                    "unet_name": [
                      [
                        "Moss_image\\moss_image_sft_int8_convrot.safetensors",
                        "flux\\flux1-dev.safetensors",
                        42
                      ],
                      {"tooltip": "Model path"}
                    ],
                    "weight_dtype": [
                      "COMBO",
                      {
                        "options": ["default", "fp8_e4m3fn", "fp8_e5m2"]
                      }
                    ],
                    "dynamic_branch": [
                      "COMFY_DYNAMICCOMBO_V3",
                      {
                        "options": [
                          {"key": "a", "inputs": {"x": ["INT", {"default": 1}]}}
                        ]
                      }
                    ],
                    "structured_combo": [
                      "COMBO",
                      {
                        "options": [
                          {"key": "nested"}
                        ]
                      }
                    ],
                    "steps": ["INT", {"default": 20, "min": 1, "max": 100, "step": 1}],
                    "cfg": ["FLOAT", {"default": 7.5, "min": 0.0, "max": 30.0, "step": 0.5}],
                    "enabled": ["BOOLEAN", {"default": true}],
                    "note": ["STRING", {"multiline": true, "default": ""}],
                    "model_link": ["MODEL"]
                  },
                  "optional": {
                    "extra_tag": ["STRING", {"multiline": false}]
                  },
                  "hidden": {
                    "prompt": "PROMPT"
                  }
                }
              }
            }
        """.trimIndent()

        val spec = ComfyUiObjectInfo.parseNodeSpec("UNETLoader", rawJson)
        assertNotNull(spec)
        spec!!
        assertEquals("Load Diffusion Model", spec.displayName)
        assertEquals("advanced/loaders", spec.category)

        val unetName = spec.inputs["unet_name"]
        assertNotNull(unetName)
        assertEquals(ComfyUiInputKind.COMBO, unetName!!.kind)
        // Windows 反斜杠路径原样保留，绝不归一化；非 String 标量转为 String
        assertEquals(
            listOf(
                "Moss_image\\moss_image_sft_int8_convrot.safetensors",
                "flux\\flux1-dev.safetensors",
                "42",
            ),
            unetName.options,
        )

        val weightDtype = spec.inputs["weight_dtype"]
        assertNotNull(weightDtype)
        assertEquals(ComfyUiInputKind.COMBO, weightDtype!!.kind)
        assertEquals(listOf("default", "fp8_e4m3fn", "fp8_e5m2"), weightDtype.options)

        // COMFY_DYNAMICCOMBO_V3、对象数组选项、连线端口 MODEL、hidden 均安全跳过
        assertNull(spec.inputs["dynamic_branch"])
        assertNull(spec.inputs["structured_combo"])
        assertNull(spec.inputs["model_link"])
        assertNull(spec.inputs["prompt"])

        val steps = spec.inputs["steps"]!!
        assertEquals(ComfyUiInputKind.INT, steps.kind)
        assertEquals(1.0, steps.min)
        assertEquals(100.0, steps.max)
        assertEquals(1.0, steps.step)

        val cfg = spec.inputs["cfg"]!!
        assertEquals(ComfyUiInputKind.FLOAT, cfg.kind)
        assertEquals(0.0, cfg.min)
        assertEquals(30.0, cfg.max)

        assertEquals(ComfyUiInputKind.BOOLEAN, spec.inputs["enabled"]?.kind)
        assertEquals(ComfyUiInputKind.STRING, spec.inputs["note"]?.kind)
        assertTrue(spec.inputs["note"]!!.multiline)
        assertEquals(ComfyUiInputKind.STRING, spec.inputs["extra_tag"]?.kind)
        assertFalse(spec.inputs["extra_tag"]!!.multiline)

        // HTTP 200 {} 返回 null（未知/未安装节点）
        assertNull(ComfyUiObjectInfo.parseNodeSpec("MissingNode", "{}"))
    }

    @Test
    fun `fetchForClassTypes queries deduplicated per-node endpoints with auth, caching, TTL, refresh, and LRU`() {
        val requests = CopyOnWriteArrayList<String>()
        val authHeaders = CopyOnWriteArrayList<String?>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requests += path
                authHeaders += request.getHeader("Authorization")
                return when (path) {
                    "/object_info/KSampler" -> MockResponse().setResponseCode(200).setBody(
                        """{"KSampler":{"display_name":"KSampler","input":{"required":{"steps":["INT",{"min":1,"max":150}],"sampler_name":[["euler","dpmpp_2m"]]}}}}""",
                    )
                    "/object_info/UnknownCustomNode" -> MockResponse().setResponseCode(200).setBody("{}")
                    "/object_info/NotFoundNode" -> MockResponse().setResponseCode(404).setBody("Not Found")
                    else -> {
                        val nodeName = path.removePrefix("/object_info/")
                        MockResponse().setResponseCode(200).setBody(
                            """{"$nodeName":{"display_name":"$nodeName","input":{"required":{"v":["INT",{"min":0,"max":10}]}}}}""",
                        )
                    }
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val authA = ComfyUiAuthConfig(mode = ComfyUiAuthMode.BASIC, username = "alice", secret = "pw-1")
            val t0 = 1_000_000L

            // 1. 去重后只发单节点 GET /object_info/{class_type}，绝不请求裸 /object_info 或 /models
            val first = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authA,
                classTypes = listOf("KSampler", "KSampler", "UnknownCustomNode", "NotFoundNode"),
                client = testClient(),
                nowMs = t0,
            )
            assertTrue(first.online)
            assertEquals(3, first.fetchedCount)
            assertEquals(0, first.fromCacheCount)
            assertTrue(first.specs.containsKey("KSampler"))
            assertEquals(setOf("UnknownCustomNode", "NotFoundNode"), first.unknownClassTypes)
            assertEquals(
                listOf(
                    "/object_info/KSampler",
                    "/object_info/UnknownCustomNode",
                    "/object_info/NotFoundNode",
                ),
                requests.toList(),
            )
            assertTrue(requests.none { it == "/object_info" || it.startsWith("/models") })
            val expectedBasic = Credentials.basic("alice", "pw-1", Charsets.UTF_8)
            assertTrue(authHeaders.all { it == expectedBasic })

            // 2. 10 分钟内复用缓存，不产生额外 HTTP 请求
            requests.clear()
            val cached = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authA,
                classTypes = listOf("KSampler", "UnknownCustomNode"),
                client = testClient(),
                nowMs = t0 + ComfyUiObjectInfo.CACHE_TTL_MS - 1_000L,
            )
            assertTrue(cached.online)
            assertEquals(0, cached.fetchedCount)
            assertEquals(2, cached.fromCacheCount)
            assertTrue(requests.isEmpty())

            // 3. 超过 10 分钟 TTL 自动失效并重新拉取
            val expired = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authA,
                classTypes = listOf("KSampler"),
                client = testClient(),
                nowMs = t0 + ComfyUiObjectInfo.CACHE_TTL_MS + 1L,
            )
            assertEquals(1, expired.fetchedCount)
            assertEquals(0, expired.fromCacheCount)
            assertEquals(listOf("/object_info/KSampler"), requests.toList())

            // 4. forceRefresh 强制绕过缓存
            requests.clear()
            val forced = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authA,
                classTypes = listOf("KSampler"),
                forceRefresh = true,
                client = testClient(),
                nowMs = t0 + ComfyUiObjectInfo.CACHE_TTL_MS + 500L,
            )
            assertEquals(1, forced.fetchedCount)
            assertEquals(0, forced.fromCacheCount)
            assertEquals(listOf("/object_info/KSampler"), requests.toList())

            // 5. 不同用户名缓存分桶隔离
            requests.clear()
            val authB = ComfyUiAuthConfig(mode = ComfyUiAuthMode.BASIC, username = "bob", secret = "pw-2")
            val otherUser = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authB,
                classTypes = listOf("KSampler"),
                client = testClient(),
                nowMs = t0 + ComfyUiObjectInfo.CACHE_TTL_MS + 600L,
            )
            assertEquals(1, otherUser.fetchedCount)
            assertEquals(0, otherUser.fromCacheCount)

            // 6. 单桶超过 64 个 class_type 时触发 LRU 淘汰最早项
            val manyTypes = (1..66).map { "NodeType_$it" }
            ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authB,
                classTypes = manyTypes,
                client = testClient(),
                nowMs = t0 + ComfyUiObjectInfo.CACHE_TTL_MS + 700L,
            )
            requests.clear()
            val evictedCheck = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = authB,
                classTypes = listOf("NodeType_1", "NodeType_66"),
                client = testClient(),
                nowMs = t0 + ComfyUiObjectInfo.CACHE_TTL_MS + 800L,
            )
            assertEquals(1, evictedCheck.fromCacheCount)
            assertEquals(1, evictedCheck.fetchedCount)
            assertEquals(listOf("/object_info/NodeType_1"), requests.toList())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `fetchForClassTypes degrades cleanly on 401 and propagates cancellation`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val res = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = ComfyUiAuthConfig(mode = ComfyUiAuthMode.BEARER, secret = "bad-token"),
                classTypes = listOf("KSampler", "UNETLoader"),
                client = testClient(),
            )
            assertFalse(res.online)
            assertNotNull(res.errorMessage)
            // 收到 401 后立即终止后续无意义请求
            assertEquals(1, server.requestCount)

            val cancelled = AgentRunController()
            cancelled.cancel()
            try {
                ComfyUiObjectInfo.fetchForClassTypes(
                    rawBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(mode = ComfyUiAuthMode.NONE),
                    classTypes = listOf("KSampler"),
                    runController = cancelled,
                    client = testClient(),
                )
                fail("Expected AgentRunCancelledException")
            } catch (_: AgentRunCancelledException) {
                // expected
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `node editor scans subgraph ids, skips links, protects bound and placeholder fields, and survives re-configure`() {
        val rawWorkflow = """
            {
              "4": {
                "class_type": "UNETLoader",
                "inputs": {
                  "unet_name": "Moss_image\\old_model.safetensors",
                  "weight_dtype": "default"
                },
                "_meta": {"title": "Load UNET"}
              },
              "6005:5996": {
                "class_type": "KSampler",
                "inputs": {
                  "model": ["4", 0],
                  "positive": ["6", 0],
                  "negative": ["7", 0],
                  "latent_image": ["5", 0],
                  "seed": 12345,
                  "steps": 20,
                  "cfg": 7.5,
                  "denoise": 1.0,
                  "sampler_name": "euler",
                  "flag": true
                },
                "_meta": {"title": "Subgraph Sampler"}
              },
              "5": {
                "class_type": "EmptyLatentImage",
                "inputs": {
                  "width": 1024,
                  "height": 1024,
                  "batch_size": 1
                }
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "clip": ["4", 1],
                  "text": "masterpiece, best quality"
                }
              },
              "7": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "clip": ["4", 1],
                  "text": "lowres"
                }
              },
              "9": {
                "class_type": "CustomInlineNode",
                "inputs": {
                  "prompt_copy": "prefix __ETA_CUSTOM__ suffix",
                  "note": "hello"
                }
              }
            }
        """.trimIndent()

        val inspected = ComfyUiWorkflow.inspectWorkflow(rawWorkflow)
        val template = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = inspected.normalizedPromptJson,
            bindings = inspected.suggestedBindings,
            sourceName = "moss_workflow.json",
            nowMs = 100L,
        )

        val specs = mapOf(
            "UNETLoader" to ComfyUiNodeSpec(
                classType = "UNETLoader",
                displayName = "Load UNET",
                inputs = mapOf(
                    "unet_name" to ComfyUiInputSpec(
                        name = "unet_name",
                        kind = ComfyUiInputKind.COMBO,
                        options = listOf(
                            "Moss_image\\moss_image_sft_int8_convrot.safetensors",
                            "flux\\dev.safetensors",
                        ),
                    ),
                    "weight_dtype" to ComfyUiInputSpec(
                        name = "weight_dtype",
                        kind = ComfyUiInputKind.COMBO,
                        options = listOf("default", "fp8_e4m3fn"),
                    ),
                ),
            ),
            "KSampler" to ComfyUiNodeSpec(
                classType = "KSampler",
                displayName = "KSampler",
                inputs = mapOf(
                    "steps" to ComfyUiInputSpec("steps", ComfyUiInputKind.INT, min = 1.0, max = 100.0),
                    "cfg" to ComfyUiInputSpec("cfg", ComfyUiInputKind.FLOAT, min = 0.0, max = 20.0),
                    "flag" to ComfyUiInputSpec("flag", ComfyUiInputKind.BOOLEAN),
                ),
            ),
        )

        // 在线扫描
        val onlineScan = ComfyUiNodeEditor.scan(
            template = template,
            specs = specs,
            unknownClassTypes = setOf("CustomInlineNode"),
        )
        val unetNode = onlineScan.nodes.first { it.nodeId == "4" }
        assertTrue(unetNode.isCommon)
        val unetField = unetNode.fields.first { it.inputKey == "unet_name" }
        assertEquals(ComfyUiEditableFieldType.COMBO, unetField.type)
        assertTrue(unetField.valueMissingOnServer)

        val samplerNode = onlineScan.nodes.first { it.nodeId == "6005:5996" }
        // JSONArray 连线被跳过
        assertTrue(samplerNode.fields.none { it.inputKey in setOf("model", "positive", "negative", "latent_image") })
        // 绑定字段 seed 只读
        val seedField = samplerNode.fields.first { it.inputKey == "seed" }
        assertTrue(seedField.isBound)
        assertEquals(ComfyUiPlaceholderRole.SEED, seedField.boundRole)

        // 未绑定但含 __ETA_PROMPT__ 占位符的字段也必须只读
        val customNode = onlineScan.nodes.first { it.nodeId == "9" }
        assertTrue(customNode.specUnknown)
        assertFalse(customNode.isCommon)
        assertTrue(customNode.fields.first { it.inputKey == "prompt_copy" }.isBound)
        assertFalse(customNode.fields.first { it.inputKey == "note" }.isBound)

        // 离线扫描回退至 JSON 原值类型
        val offlineScan = ComfyUiNodeEditor.scan(template = template, specs = emptyMap())
        val offlineSampler = offlineScan.nodes.first { it.nodeId == "6005:5996" }
        assertEquals(ComfyUiEditableFieldType.INT, offlineSampler.fields.first { it.inputKey == "steps" }.type)
        assertEquals(ComfyUiEditableFieldType.FLOAT, offlineSampler.fields.first { it.inputKey == "cfg" }.type)
        assertEquals(ComfyUiEditableFieldType.BOOLEAN, offlineSampler.fields.first { it.inputKey == "flag" }.type)
        assertEquals(ComfyUiEditableFieldType.STRING, offlineSampler.fields.first { it.inputKey == "sampler_name" }.type)

        // 校验数值输入边界
        val stepsField = samplerNode.fields.first { it.inputKey == "steps" }
        assertNull(ComfyUiNodeEditor.parseAndValidateNumericInput(stepsField, "abc").first)
        assertNull(ComfyUiNodeEditor.parseAndValidateNumericInput(stepsField, "200").first)
        assertEquals(
            ComfyUiFieldValueEdit.IntValue(28L),
            ComfyUiNodeEditor.parseAndValidateNumericInput(stepsField, "28").first,
        )

        // 拒绝修改绑定字段
        try {
            ComfyUiNodeEditor.applyStaticEdits(
                template = template,
                edits = mapOf(("6005:5996" to "seed") to ComfyUiFieldValueEdit.IntValue(999L)),
            )
            fail("Expected COMFYUI_FIELD_BOUND_READONLY")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_FIELD_BOUND_READONLY", e.code)
        }

        // 拒绝修改内联 __ETA_* 占位符字段
        try {
            ComfyUiNodeEditor.applyStaticEdits(
                template = template,
                edits = mapOf(("9" to "prompt_copy") to ComfyUiFieldValueEdit.StringValue("hacked")),
            )
            fail("Expected COMFYUI_FIELD_PLACEHOLDER_READONLY")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_FIELD_PLACEHOLDER_READONLY", e.code)
        }

        // 拒绝修改 JSONArray 连线字段
        try {
            ComfyUiNodeEditor.applyStaticEdits(
                template = template,
                edits = mapOf(("6005:5996" to "model") to ComfyUiFieldValueEdit.StringValue("broken")),
            )
            fail("Expected COMFYUI_FIELD_LINK_READONLY")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_FIELD_LINK_READONLY", e.code)
        }

        // 正常回写精确类型 + 原始 Windows 路径 + 保留 bindings 和 sourceName
        val updated = ComfyUiNodeEditor.applyStaticEdits(
            template = template,
            edits = mapOf(
                ("4" to "unet_name") to ComfyUiFieldValueEdit.StringValue(
                    "Moss_image\\moss_image_sft_int8_convrot.safetensors",
                ),
                ("6005:5996" to "steps") to ComfyUiFieldValueEdit.IntValue(28L),
                ("6005:5996" to "cfg") to ComfyUiFieldValueEdit.FloatValue(6.25),
                ("6005:5996" to "flag") to ComfyUiFieldValueEdit.BoolValue(false),
            ),
            nowMs = 200L,
        )
        assertEquals(template.bindings, updated.bindings)
        assertEquals("moss_workflow.json", updated.sourceName)
        assertEquals(200L, updated.updatedAt)

        val graph = JSONObject(updated.taggedWorkflowJson)
        assertEquals(
            "Moss_image\\moss_image_sft_int8_convrot.safetensors",
            graph.getJSONObject("4").getJSONObject("inputs").getString("unet_name"),
        )
        val samplerInputs = graph.getJSONObject("6005:5996").getJSONObject("inputs")
        assertTrue(samplerInputs.get("steps") is Int || samplerInputs.get("steps") is Long)
        assertEquals(28, samplerInputs.getInt("steps"))
        assertEquals(6.25, samplerInputs.getDouble("cfg"), 1e-6)
        assertEquals(false, samplerInputs.getBoolean("flag"))
        assertTrue(samplerInputs.get("model") is JSONArray)

        // 重新走一遍「导入 / 配置」确认流程，不能冲掉刚刚的静态参数修改
        val reInspected = ComfyUiWorkflow.inspectWorkflow(updated.taggedWorkflowJson)
        val reApplied = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = reInspected.normalizedPromptJson,
            bindings = updated.bindings,
            sourceName = updated.sourceName,
            previousBindings = updated.bindings,
            nowMs = 300L,
        )
        val reGraph = JSONObject(reApplied.taggedWorkflowJson)
        assertEquals(
            "Moss_image\\moss_image_sft_int8_convrot.safetensors",
            reGraph.getJSONObject("4").getJSONObject("inputs").getString("unet_name"),
        )
        assertEquals(28, reGraph.getJSONObject("6005:5996").getJSONObject("inputs").getInt("steps"))
        assertEquals(false, reGraph.getJSONObject("6005:5996").getJSONObject("inputs").getBoolean("flag"))

        // 超过 128 KiB 体积上限必须拒绝
        try {
            ComfyUiNodeEditor.applyStaticEdits(
                template = updated,
                edits = mapOf(("9" to "note") to ComfyUiFieldValueEdit.StringValue("a".repeat(130 * 1024))),
            )
            fail("Expected COMFYUI_WORKFLOW_TOO_LARGE")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_WORKFLOW_TOO_LARGE", e.code)
        }
    }

    @Test
    fun `custom resolution normalization, backward-compatible deserialization, and per-profile isolation`() {
        // 单边 <= 0 时双边同时归零
        assertEquals(0 to 0, ComfyUiWorkflowProfile.normalizeCustomDimensions(1024, 0))
        assertEquals(0 to 0, ComfyUiWorkflowProfile.normalizeCustomDimensions(0, 1024))
        assertEquals(0 to 0, ComfyUiWorkflowProfile.normalizeCustomDimensions(-100, 512))

        // 边界 clamp 64..4096 且按 8 的倍数对齐
        assertEquals(64 to 64, ComfyUiWorkflowProfile.normalizeCustomDimensions(10, 63))
        assertEquals(4096 to 4096, ComfyUiWorkflowProfile.normalizeCustomDimensions(5000, 9999))
        assertEquals(832 to 1216, ComfyUiWorkflowProfile.normalizeCustomDimensions(835, 1217))
        assertEquals(840 to 1224, ComfyUiWorkflowProfile.normalizeCustomDimensions(837, 1221))

        // 像素总数超限时按比例缩放到上限内并重对齐为 8 的倍数
        val (scaledW, scaledH) = ComfyUiWorkflowProfile.normalizeCustomDimensions(
            width = 4096,
            height = 4096,
            maxPixels = 2048L * 2048L,
        )
        assertTrue(scaledW % 8 == 0 && scaledH % 8 == 0)
        assertTrue(scaledW.toLong() * scaledH.toLong() <= 2048L * 2048L)
        assertEquals(2048 to 2048, scaledW to scaledH)

        // 旧版 JSON 缺省 4 个新字段时反序列化完全兼容
        val json = Json { ignoreUnknownKeys = true }
        val legacyProfileJson = """{"id":"legacy","name":"Old Flow"}"""
        val decoded = json.decodeFromString(ComfyUiWorkflowProfile.serializer(), legacyProfileJson)
        assertEquals(ImageGenAspectRatio.AUTO, decoded.defaultAspectRatio)
        assertEquals(ImageGenResolution.R_1K, decoded.defaultResolution)
        assertEquals(0, decoded.customWidth)
        assertEquals(0, decoded.customHeight)
        assertFalse(decoded.hasCustomResolution)

        // 多预设各自独立保存默认宽高比、分辨率与自定义宽高，互不污染且不影响云端渠道
        val profileA = ComfyUiWorkflowProfile(
            id = "p_a",
            name = "Flux Portrait",
            defaultAspectRatio = ImageGenAspectRatio.RATIO_9_16,
            defaultResolution = ImageGenResolution.R_2K,
            customWidth = 0,
            customHeight = 0,
        )
        val profileB = ComfyUiWorkflowProfile(
            id = "p_b",
            name = "Moss Custom",
            defaultAspectRatio = ImageGenAspectRatio.RATIO_16_9,
            defaultResolution = ImageGenResolution.R_4K,
            customWidth = 835,
            customHeight = 1217,
        )
        val baseSettings = ImageGenSettings(
            enabled = true,
            backend = ImageGenBackend.COMFYUI,
            defaultAspectRatio = ImageGenAspectRatio.RATIO_1_1,
            defaultResolution = ImageGenResolution.R_4K,
            comfyUi = ComfyUiImageConfig(
                baseUrl = "http://127.0.0.1:8188",
                activeProfileId = "p_a",
                profiles = listOf(profileA, profileB),
            ),
        )

        val resolvedA = ImageGenSettingsRepository.resolveRuntimeConfigPure(
            settings = baseSettings,
            credentials = ImageGenCredentials(),
            allProviders = emptyList(),
        )
        assertEquals(ImageGenAspectRatio.RATIO_9_16, resolvedA.defaultAspectRatio)
        assertEquals(ImageGenResolution.R_2K, resolvedA.defaultResolution)
        val comfyA = resolvedA.comfyUi!!
        assertEquals(0, comfyA.customWidth)
        assertEquals(0, comfyA.customHeight)

        val resolvedB = ImageGenSettingsRepository.resolveRuntimeConfigPure(
            settings = baseSettings.copy(comfyUi = baseSettings.comfyUi.selectProfile("p_b")),
            credentials = ImageGenCredentials(),
            allProviders = emptyList(),
        )
        assertEquals(ImageGenAspectRatio.RATIO_16_9, resolvedB.defaultAspectRatio)
        assertEquals(ImageGenResolution.R_4K, resolvedB.defaultResolution)
        val comfyB = resolvedB.comfyUi!!
        assertEquals(832, comfyB.customWidth)
        assertEquals(1216, comfyB.customHeight)

        // 切回云端渠道 Gemini 时，仍使用全局 defaultAspectRatio / defaultResolution，完全不受 ComfyUI 预设影响
        val resolvedGemini = ImageGenSettingsRepository.resolveRuntimeConfigPure(
            settings = baseSettings.copy(backend = ImageGenBackend.GEMINI),
            credentials = ImageGenCredentials(geminiApiKey = "test-key"),
            allProviders = emptyList(),
        )
        assertEquals(ImageGenAspectRatio.RATIO_1_1, resolvedGemini.defaultAspectRatio)
        assertEquals(ImageGenResolution.R_4K, resolvedGemini.defaultResolution)
    }

    @Test
    fun `fetchForClassTypes properly encodes spaces, plus, slash, and percent in class_type path segment`() {
        val rawPaths = CopyOnWriteArrayList<String>()
        val decodedSegments = CopyOnWriteArrayList<List<String>>()
        val trickyClass = "My Custom+Node/v2 %100"
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                rawPaths += request.path.orEmpty()
                decodedSegments += request.requestUrl?.pathSegments.orEmpty()
                val body = JSONObject().put(
                    trickyClass,
                    JSONObject()
                        .put("display_name", trickyClass)
                        .put(
                            "input",
                            JSONObject().put(
                                "required",
                                JSONObject().put("strength", JSONArray().put("FLOAT")),
                            ),
                        ),
                )
                return MockResponse().setResponseCode(200).setBody(body.toString())
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val res = ComfyUiObjectInfo.fetchForClassTypes(
                rawBaseUrl = baseUrl,
                auth = ComfyUiAuthConfig(mode = ComfyUiAuthMode.NONE),
                classTypes = listOf(trickyClass),
                client = testClient(),
            )
            assertTrue(res.online)
            assertTrue(res.specs.containsKey(trickyClass))
            assertEquals(1, rawPaths.size)
            val encodedPath = rawPaths.first()
            // 路径必须保持为单段 /object_info/{encoded}：空格->%20、/->%2F、%->%25，不可拆出多余斜杠
            assertTrue("Expected encoded space in $encodedPath", encodedPath.contains("%20"))
            assertTrue("Expected encoded slash in $encodedPath", encodedPath.contains("%2F"))
            assertTrue("Expected encoded percent in $encodedPath", encodedPath.contains("%25"))
            assertEquals(2, encodedPath.count { it == '/' })
            assertEquals(listOf("object_info", trickyClass), decodedSegments.first())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `applyBindings clears pre-embedded __ETA_PROMPT__ placeholder when unbound`() {
        val preEmbeddedWorkflow = """
            {
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "text": "__ETA_PROMPT__"
                }
              },
              "7": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "text": "lowres"
                }
              }
            }
        """.trimIndent()

        // 1. 首次绑定预埋了 __ETA_PROMPT__ 的节点
        val inspected = ComfyUiWorkflow.inspectWorkflow(preEmbeddedWorkflow)
        val firstTemplate = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = inspected.normalizedPromptJson,
            bindings = inspected.suggestedBindings,
            sourceName = "pre_embedded.json",
            nowMs = 100L,
        )
        val promptBinding = firstTemplate.bindings.first { it.nodeId == "6" && it.inputKey == "text" }
        // originalValue 不应保存 __ETA_PROMPT__ 自身
        assertFalse(ComfyUiNodeEditor.containsPlaceholderToken(promptBinding.originalValue))
        assertEquals("", promptBinding.originalValue)

        // 2. 解绑所有绑定（含 6.text），确认 JSON 中不再残留任何 __ETA_ 且 6.text 回退为空字符串、7.text 还原为 lowres
        val unboundTemplate = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = firstTemplate.taggedWorkflowJson,
            bindings = emptyList(),
            sourceName = firstTemplate.sourceName,
            previousBindings = firstTemplate.bindings,
            nowMs = 200L,
        )
        assertFalse(
            "Unbound workflow JSON must not retain __ETA_ token: ${unboundTemplate.taggedWorkflowJson}",
            unboundTemplate.taggedWorkflowJson.contains("__ETA_"),
        )
        val unboundGraph = JSONObject(unboundTemplate.taggedWorkflowJson)
        assertEquals("", unboundGraph.getJSONObject("6").getJSONObject("inputs").getString("text"))
        assertEquals("lowres", unboundGraph.getJSONObject("7").getJSONObject("inputs").getString("text"))
    }

    @Test
    fun `applyStaticEdits rejects writing new string value containing __ETA_PROMPT__`() {
        val rawWorkflow = """
            {
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "text": "hello world",
                  "extra_note": "normal"
                }
              }
            }
        """.trimIndent()
        val inspected = ComfyUiWorkflow.inspectWorkflow(rawWorkflow)
        val template = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = inspected.normalizedPromptJson,
            bindings = inspected.suggestedBindings,
            sourceName = "note.json",
            nowMs = 100L,
        )

        try {
            ComfyUiNodeEditor.applyStaticEdits(
                template = template,
                edits = mapOf(
                    ("6" to "extra_note") to ComfyUiFieldValueEdit.StringValue("inject __ETA_PROMPT__ here"),
                ),
            )
            fail("Expected COMFYUI_FIELD_PLACEHOLDER_FORBIDDEN")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_FIELD_PLACEHOLDER_FORBIDDEN", e.code)
        }
    }

    @Test
    fun `ComfyUiImageConfig normalized clamps timeoutSeconds to valid range`() {
        val tooLow = ComfyUiImageConfig(timeoutSeconds = 5).normalized()
        assertEquals(ComfyUiImageConfig.MIN_TIMEOUT_SECONDS, tooLow.timeoutSeconds)

        val tooHigh = ComfyUiImageConfig(timeoutSeconds = 9999).normalized()
        assertEquals(ComfyUiImageConfig.MAX_TIMEOUT_SECONDS, tooHigh.timeoutSeconds)

        val valid = ComfyUiImageConfig(timeoutSeconds = 45).normalized()
        assertEquals(45, valid.timeoutSeconds)
    }
}
