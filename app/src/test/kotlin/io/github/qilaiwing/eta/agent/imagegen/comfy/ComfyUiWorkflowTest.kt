package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.agent.imagegen.ComfyUiRuntimeProfile
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiFieldBinding
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiPlaceholderRole
import io.github.qilaiwing.eta.data.model.ComfyUiSeedMode
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowProfile
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import io.github.qilaiwing.eta.data.model.ImageGenBackend
import io.github.qilaiwing.eta.data.model.ImageGenCredentials
import io.github.qilaiwing.eta.data.model.ImageGenSettings
import io.github.qilaiwing.eta.data.repository.ImageGenSettingsRepository
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ComfyUiWorkflowTest {

    @Test
    fun `rejects UI workflow json with nodes and links`() {
        val uiJson = """
            {
              "last_node_id": 9,
              "last_link_id": 9,
              "nodes": [{"id": 1, "type": "KSampler"}],
              "links": [[1, 4, 0, 3, 0, "MODEL"]]
            }
        """.trimIndent()
        try {
            ComfyUiWorkflow.parseApiPromptGraph(uiJson)
            fail("Expected UI workflow rejection")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_UI_WORKFLOW_NOT_API", e.code)
        }
    }

    @Test
    fun `rejects workflow exceeding 128 KiB`() {
        val bigText = "a".repeat(ComfyUiImageConfig.MAX_WORKFLOW_BYTES + 64)
        val raw = """{"1":{"class_type":"CLIPTextEncode","inputs":{"text":"$bigText"}}}"""
        try {
            ComfyUiWorkflow.parseApiPromptGraph(raw)
            fail("Expected size limit rejection")
        } catch (e: ImageGenException) {
            assertEquals("COMFYUI_WORKFLOW_TOO_LARGE", e.code)
        }
    }

    @Test
    fun `detects standard KSampler txt2img bindings and preserves original values for export`() {
        val raw = """
            {
              "prompt": {
                "3": {
                  "class_type": "KSampler",
                  "inputs": {
                    "seed": 123456789,
                    "steps": 20,
                    "positive": ["6", 0],
                    "negative": ["7", 0],
                    "latent_image": ["5", 0]
                  }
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
                  "_meta": {"title": "Positive Prompt"},
                  "inputs": {
                    "text": "a cat sitting on a desk",
                    "clip": ["4", 1]
                  }
                },
                "7": {
                  "class_type": "CLIPTextEncode",
                  "_meta": {"title": "Negative Prompt"},
                  "inputs": {
                    "text": "lowres, blurry, watermark",
                    "clip": ["4", 1]
                  }
                }
              }
            }
        """.trimIndent()

        val inspection = ComfyUiWorkflow.inspectWorkflow(raw)
        assertEquals(4, inspection.nodeCount)
        val roleMap = inspection.suggestedBindings.associate { (it.nodeId to it.inputKey) to it.role }
        assertEquals(ComfyUiPlaceholderRole.SEED, roleMap["3" to "seed"])
        assertEquals(ComfyUiPlaceholderRole.PROMPT, roleMap["6" to "text"])
        assertEquals(ComfyUiPlaceholderRole.NEGATIVE, roleMap["7" to "text"])
        assertEquals(ComfyUiPlaceholderRole.WIDTH, roleMap["5" to "width"])
        assertEquals(ComfyUiPlaceholderRole.HEIGHT, roleMap["5" to "height"])
        assertEquals(ComfyUiPlaceholderRole.BATCH, roleMap["5" to "batch_size"])

        val template = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = inspection.normalizedPromptJson,
            bindings = inspection.suggestedBindings,
            sourceName = "sdxl.json",
        )
        assertTrue(template.isConfigured)

        // 验证绑定记录仍保留原始值（用于解绑还原与默认负向词回退）
        val bindingsByRole = template.bindings.associateBy { it.role }
        assertEquals("123456789", bindingsByRole[ComfyUiPlaceholderRole.SEED]?.originalValue)
        assertEquals("1024", bindingsByRole[ComfyUiPlaceholderRole.WIDTH]?.originalValue)
        assertEquals("a cat sitting on a desk", bindingsByRole[ComfyUiPlaceholderRole.PROMPT]?.originalValue)
        assertEquals("lowres, blurry, watermark", bindingsByRole[ComfyUiPlaceholderRole.NEGATIVE]?.originalValue)
    }

    @Test
    fun `detects KSamplerAdvanced noise_seed and SamplerCustomAdvanced upstream RandomNoise with subgraph node ids`() {
        val advancedRaw = """
            {
              "6005:10": {
                "class_type": "KSamplerAdvanced",
                "inputs": {
                  "noise_seed": 77777,
                  "positive": ["6005:11", 0]
                }
              },
              "6005:11": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "hello"}
              }
            }
        """.trimIndent()
        val advInspect = ComfyUiWorkflow.inspectWorkflow(advancedRaw)
        val advRoles = advInspect.suggestedBindings.associate { (it.nodeId to it.inputKey) to it.role }
        assertEquals(ComfyUiPlaceholderRole.SEED, advRoles["6005:10" to "noise_seed"])
        assertEquals(ComfyUiPlaceholderRole.PROMPT, advRoles["6005:11" to "text"])

        val customAdvancedRaw = """
            {
              "6005:5996": {
                "class_type": "SamplerCustomAdvanced",
                "inputs": {
                  "noise": ["6005:5990", 0],
                  "guider": ["6005:5991", 0],
                  "latent_image": ["6005:5995", 0]
                }
              },
              "6005:5990": {
                "class_type": "RandomNoise",
                "inputs": {
                  "noise_seed": 999888777
                }
              },
              "6005:5991": {
                "class_type": "CFGGuider",
                "inputs": {
                  "positive": ["6005:5992", 0],
                  "negative": ["6005:5993", 0]
                }
              },
              "6005:5992": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "masterpiece"}
              },
              "6005:5993": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "bad hands"}
              },
              "6005:5995": {
                "class_type": "EmptySD3LatentImage",
                "inputs": {"width": 1024, "height": 1024, "batch_size": 1}
              }
            }
        """.trimIndent()

        val customInspect = ComfyUiWorkflow.inspectWorkflow(customAdvancedRaw)
        val customRoles = customInspect.suggestedBindings.associate { (it.nodeId to it.inputKey) to it.role }
        assertEquals(ComfyUiPlaceholderRole.SEED, customRoles["6005:5990" to "noise_seed"])
        assertEquals(ComfyUiPlaceholderRole.PROMPT, customRoles["6005:5992" to "text"])
        assertEquals(ComfyUiPlaceholderRole.NEGATIVE, customRoles["6005:5993" to "text"])
        assertEquals(ComfyUiPlaceholderRole.WIDTH, customRoles["6005:5995" to "width"])
        assertEquals(ComfyUiPlaceholderRole.HEIGHT, customRoles["6005:5995" to "height"])
    }

    @Test
    fun `compile is object-safe skips link arrays writes numeric types and avoids rescanning injected prompt`() {
        val taggedWorkflow = """
            {
              "3": {
                "class_type": "KSampler",
                "inputs": {
                  "seed": "__ETA_SEED__",
                  "positive": ["6", 0],
                  "negative": ["7", 0],
                  "latent_image": ["5", 0]
                }
              },
              "5": {
                "class_type": "EmptyLatentImage",
                "inputs": {
                  "width": "__ETA_WIDTH__",
                  "height": "__ETA_HEIGHT__",
                  "batch_size": "__ETA_BATCH__"
                }
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "text": "masterpiece, best quality, __ETA_PROMPT__"
                }
              },
              "7": {
                "class_type": "CLIPTextEncode",
                "inputs": {
                  "text": "__ETA_NEGATIVE__"
                }
              }
            }
        """.trimIndent()

        val inspection = ComfyUiWorkflow.inspectWorkflow(taggedWorkflow)
        val template = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = inspection.normalizedPromptJson,
            bindings = inspection.suggestedBindings.map { b ->
                if (b.role == ComfyUiPlaceholderRole.NEGATIVE) {
                    b.copy(originalValue = "ugly, deformed")
                } else {
                    b
                }
            },
        )

        // 刻意在 prompt 中塞入引号、JSON 语法和占位符 Token，确认不会被二次替换或破坏 JSON 结构
        val adversarialPrompt = """a "cyberpunk" cat with __ETA_NEGATIVE__ and __ETA_SEED__ and \n newline"""
        val compiled = ComfyUiWorkflow.compile(
            template = template,
            params = ComfyUiCompileParams(
                prompt = adversarialPrompt,
                negativePrompt = "", // 留空应回退 originalValue
                seed = 9007199254740990L,
                width = 1344,
                height = 768,
                batchSize = 2,
            ),
        )

        val graph = compiled.promptGraph
        val samplerInputs = graph.getJSONObject("3").getJSONObject("inputs")
        assertEquals(9007199254740990L, samplerInputs.get("seed"))
        assertTrue(samplerInputs.get("positive") is JSONArray)
        assertEquals("6", samplerInputs.getJSONArray("positive").getString(0))

        val latentInputs = graph.getJSONObject("5").getJSONObject("inputs")
        assertEquals(1344, latentInputs.get("width"))
        assertEquals(768, latentInputs.get("height"))
        assertEquals(2, latentInputs.get("batch_size"))

        val posText = graph.getJSONObject("6").getJSONObject("inputs").getString("text")
        assertEquals("masterpiece, best quality, $adversarialPrompt", posText)

        val negText = graph.getJSONObject("7").getJSONObject("inputs").getString("text")
        assertEquals("ugly, deformed", negText)
    }

    @Test
    fun `detects LoadImage nodes and derives dynamic img2img capability`() {
        val img2imgRaw = """
            {
              "10": {
                "class_type": "LoadImage",
                "inputs": {"image": "input1.png"}
              },
              "11": {
                "class_type": "LoadImage",
                "inputs": {"image": "input2.png"}
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "edit style"}
              }
            }
        """.trimIndent()

        val inspection = ComfyUiWorkflow.inspectWorkflow(img2imgRaw)
        val template = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = inspection.normalizedPromptJson,
            bindings = inspection.suggestedBindings,
        )
        assertEquals(2, ComfyUiWorkflow.countImagePlaceholders(template.taggedWorkflowJson))

        val txtOnlyProfile = ComfyUiRuntimeProfile.fromConfig(
            ComfyUiImageConfig(
                authMode = ComfyUiAuthMode.NONE,
                profiles = listOf(ComfyUiWorkflowProfile(txt2img = template)),
            ),
        )
        assertFalse(txtOnlyProfile.resolveCapability().supportsEdit)
        assertEquals(0, txtOnlyProfile.resolveCapability().maxReferenceImages)

        val dualProfile = ComfyUiRuntimeProfile.fromConfig(
            ComfyUiImageConfig(
                authMode = ComfyUiAuthMode.NONE,
                profiles = listOf(ComfyUiWorkflowProfile(txt2img = template, img2img = template)),
            ),
        )
        assertTrue(dualProfile.resolveCapability().supportsEdit)
        assertEquals(2, dualProfile.resolveCapability().maxReferenceImages)

        val compiled = ComfyUiWorkflow.compile(
            template = template,
            params = ComfyUiCompileParams(
                prompt = "watercolor",
                seed = 7L,
                width = 1024,
                height = 1024,
                uploadedImageNames = listOf("sub/server_a.png", "server_b.png"),
            ),
        )
        assertNotNull(compiled.promptGraph)
        assertEquals("sub/server_a.png", compiled.promptGraph.getJSONObject("10").getJSONObject("inputs").getString("image"))
        assertEquals("server_b.png", compiled.promptGraph.getJSONObject("11").getJSONObject("inputs").getString("image"))
    }

    @Test
    fun `unbinding previously bound NEGATIVE and SEED restores original values cleanly`() {
        val raw = """
            {
              "3": {
                "class_type": "KSampler",
                "inputs": {
                  "seed": 424242,
                  "positive": ["6", 0],
                  "negative": ["7", 0]
                }
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "initial positive"}
              },
              "7": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "initial negative"}
              }
            }
        """.trimIndent()

        val initialInspect = ComfyUiWorkflow.inspectWorkflow(raw)
        val firstTemplate = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = initialInspect.normalizedPromptJson,
            bindings = initialInspect.suggestedBindings,
            sourceName = "base.json",
        )
        // 验证首次打标已写入占位符
        val firstGraph = JSONObject(firstTemplate.taggedWorkflowJson)
        assertEquals("__ETA_SEED__", firstGraph.getJSONObject("3").getJSONObject("inputs").getString("seed"))
        assertEquals("__ETA_NEGATIVE__", firstGraph.getJSONObject("7").getJSONObject("inputs").getString("text"))

        // 二次编辑时解绑 NEGATIVE 和 SEED，仅保留 PROMPT
        val promptOnlyBindings = firstTemplate.bindings.filter { it.role == ComfyUiPlaceholderRole.PROMPT }
        val secondTemplate = ComfyUiWorkflow.applyBindings(
            rawWorkflowJson = firstTemplate.taggedWorkflowJson,
            bindings = promptOnlyBindings,
            sourceName = "base.json",
            previousBindings = firstTemplate.bindings,
        )

        val secondGraph = JSONObject(secondTemplate.taggedWorkflowJson)
        assertEquals("__ETA_PROMPT__", secondGraph.getJSONObject("6").getJSONObject("inputs").getString("text"))
        assertEquals(424242L, secondGraph.getJSONObject("3").getJSONObject("inputs").getLong("seed"))
        assertEquals("initial negative", secondGraph.getJSONObject("7").getJSONObject("inputs").getString("text"))
        assertFalse(secondTemplate.taggedWorkflowJson.contains("__ETA_SEED__"))
        assertFalse(secondTemplate.taggedWorkflowJson.contains("__ETA_NEGATIVE__"))
        assertEquals("initial positive", secondTemplate.bindings.single().originalValue)
    }

    @Test
    fun `detects CLIPTextEncodeSDXL text_g automatically and exposes text_l as bindable candidate`() {
        val sdxlRaw = """
            {
              "3": {
                "class_type": "KSampler",
                "inputs": {
                  "seed": 111,
                  "positive": ["6", 0],
                  "negative": ["7", 0]
                }
              },
              "6": {
                "class_type": "CLIPTextEncodeSDXL",
                "inputs": {
                  "text_g": "cinematic landscape",
                  "text_l": "cinematic, detailed",
                  "width": 1024,
                  "height": 1024
                }
              },
              "7": {
                "class_type": "CLIPTextEncodeSDXL",
                "inputs": {
                  "text_g": "blurry, low quality",
                  "text_l": "worst quality"
                }
              }
            }
        """.trimIndent()

        val inspection = ComfyUiWorkflow.inspectWorkflow(sdxlRaw)
        val suggestedRoles = inspection.suggestedBindings.associate { (it.nodeId to it.inputKey) to it.role }
        assertEquals(ComfyUiPlaceholderRole.PROMPT, suggestedRoles["6" to "text_g"])
        assertEquals(ComfyUiPlaceholderRole.NEGATIVE, suggestedRoles["7" to "text_g"])

        val candidateKeys = inspection.candidates.map { it.nodeId to it.inputKey }.toSet()
        assertTrue(("6" to "text_l") in candidateKeys)
        assertTrue(("7" to "text_l") in candidateKeys)
    }

    @Test
    fun `compile returns null resolvedSeed when workflow has no SEED placeholder`() {
        val noSeedWorkflow = """
            {
              "3": {
                "class_type": "KSampler",
                "inputs": {
                  "seed": 987654,
                  "positive": ["6", 0]
                }
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "__ETA_PROMPT__"}
              }
            }
        """.trimIndent()

        val compiled = ComfyUiWorkflow.compile(
            template = io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate(taggedWorkflowJson = noSeedWorkflow),
            params = ComfyUiCompileParams(
                prompt = "starry night",
                seed = 123456L,
                width = 1024,
                height = 1024,
            ),
        )
        assertNull(compiled.resolvedSeed)
        assertEquals(987654L, compiled.promptGraph.getJSONObject("3").getJSONObject("inputs").getLong("seed"))
    }

    @Test
    fun `compile maps discontinuous image roles IMAGE_1 and IMAGE_3 sequentially to uploaded images`() {
        val raw = """
            {
              "10": {
                "class_type": "LoadImage",
                "inputs": {"image": "__ETA_IMAGE__"}
              },
              "12": {
                "class_type": "LoadImage",
                "inputs": {"image": "__ETA_IMAGE_3__"}
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "__ETA_PROMPT__"}
              }
            }
        """.trimIndent()

        val template = io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate(taggedWorkflowJson = raw)
        assertEquals(2, ComfyUiWorkflow.countImagePlaceholders(template.taggedWorkflowJson))

        val compiled = ComfyUiWorkflow.compile(
            template = template,
            params = ComfyUiCompileParams(
                prompt = "blend two images",
                seed = 7L,
                width = 1024,
                height = 1024,
                uploadedImageNames = listOf("first_ref.png", "second_ref.png"),
            ),
        )
        assertEquals("first_ref.png", compiled.promptGraph.getJSONObject("10").getJSONObject("inputs").getString("image"))
        assertEquals("second_ref.png", compiled.promptGraph.getJSONObject("12").getJSONObject("inputs").getString("image"))
    }

    @Test
    fun `multi-profile create switch delete and runtime resolution keep parameters independent`() {
        val txtA = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """{"6":{"class_type":"CLIPTextEncode","inputs":{"text":"__ETA_PROMPT__"}}}""",
            sourceName = "sdxl.json",
        )
        val txtB = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """{"16":{"class_type":"CLIPTextEncode","inputs":{"text":"__ETA_PROMPT__"}}}""",
            sourceName = "flux.json",
        )
        val imgB = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """{"10":{"class_type":"LoadImage","inputs":{"image":"__ETA_IMAGE__"}},"16":{"class_type":"CLIPTextEncode","inputs":{"text":"__ETA_PROMPT__"}}}""",
            sourceName = "flux_edit.json",
        )

        // 1. 初始预设配置参数
        var config = ComfyUiImageConfig(baseUrl = "http://192.168.1.10:8188")
            .updateActiveProfile {
                it.copy(
                    name = "SDXL 写实",
                    txt2img = txtA,
                    defaultNegativePrompt = "lowres, blurry",
                    seedMode = ComfyUiSeedMode.FIXED,
                    fixedSeed = 12345L,
                )
            }
        assertEquals(1, config.effectiveProfiles().size)
        // 仅剩 1 个预设时不允许删除
        assertEquals(config, config.deleteProfile(config.activeProfile().id))

        // 2. 新建第二个预设并自动切换到新预设
        val autoName = config.nextDefaultProfileName { "工作流 $it" }
        assertEquals("工作流 2", autoName)
        config = config.createProfile(name = autoName)
        assertEquals(2, config.effectiveProfiles().size)
        assertEquals("工作流 2", config.activeProfile().name)
        val secondId = config.activeProfileId

        // 在第二个预设中配置独立的工作流和参数
        config = config.updateActiveProfile {
            it.copy(
                name = "Flux 二次元",
                txt2img = txtB,
                img2img = imgB,
                defaultNegativePrompt = "bad anatomy",
                seedMode = ComfyUiSeedMode.RANDOM,
                fixedSeed = 999L,
            )
        }

        // 3. 验证 resolveRuntimeConfigPure 随 activeProfileId 切换读取对应预设的独立参数
        val resolvedSecond = ImageGenSettingsRepository.resolveRuntimeConfigPure(
            settings = ImageGenSettings(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                comfyUi = config,
            ),
            credentials = ImageGenCredentials(),
            allProviders = emptyList(),
        )
        assertEquals("Flux 二次元", resolvedSecond.model)
        assertEquals(secondId, resolvedSecond.comfyUi?.profileId)
        assertEquals("flux.json", resolvedSecond.comfyUi?.txt2img?.sourceName)
        assertEquals("flux_edit.json", resolvedSecond.comfyUi?.img2img?.sourceName)
        assertEquals("bad anatomy", resolvedSecond.comfyUi?.defaultNegativePrompt)
        assertEquals(ComfyUiSeedMode.RANDOM, resolvedSecond.comfyUi?.seedMode)
        assertTrue(resolvedSecond.comfyUi?.resolveCapability()?.supportsEdit == true)

        // 切回第一个预设，确认其配置完好无损且运行时读取第一个预设
        config = config.selectProfile(ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID)
        val resolvedFirst = ImageGenSettingsRepository.resolveRuntimeConfigPure(
            settings = ImageGenSettings(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                comfyUi = config,
            ),
            credentials = ImageGenCredentials(),
            allProviders = emptyList(),
        )
        assertEquals("SDXL 写实", resolvedFirst.model)
        assertEquals(ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID, resolvedFirst.comfyUi?.profileId)
        assertEquals("sdxl.json", resolvedFirst.comfyUi?.txt2img?.sourceName)
        assertFalse(resolvedFirst.comfyUi?.img2img?.isConfigured == true)
        assertEquals("lowres, blurry", resolvedFirst.comfyUi?.defaultNegativePrompt)
        assertEquals(ComfyUiSeedMode.FIXED, resolvedFirst.comfyUi?.seedMode)
        assertEquals(12345L, resolvedFirst.comfyUi?.fixedSeed)
        assertFalse(resolvedFirst.comfyUi?.resolveCapability()?.supportsEdit == true)

        // 4. 删除当前激活的第一个预设，应自动切换到相邻的第二个预设
        config = config.deleteProfile(ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID)
        assertEquals(1, config.effectiveProfiles().size)
        assertEquals(secondId, config.activeProfileId)
        assertEquals("Flux 二次元", config.activeProfile().name)
    }

    @Test
    fun `deserializing legacy top-level ComfyUiImageConfig fields migrates cleanly without clobbering profile fields`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        // 场景 1：旧版序列化 JSON 仅有顶层参数（profiles 为默认值或空）
        val legacyJson = """
            {
              "baseUrl": "http://127.0.0.1:8188",
              "defaultNegativePrompt": "legacy negative",
              "seedMode": "FIXED",
              "fixedSeed": 778899,
              "txt2img": {
                "taggedWorkflowJson": "{\"6\":{\"class_type\":\"CLIPTextEncode\",\"inputs\":{\"text\":\"__ETA_PROMPT__\"}}}",
                "sourceName": "legacy_txt.json"
              }
            }
        """.trimIndent()

        val decodedLegacy = json.decodeFromString<ComfyUiImageConfig>(legacyJson)
        val normalized = decodedLegacy.normalized()
        val migratedProfile = normalized.activeProfile()
        assertEquals("legacy negative", migratedProfile.defaultNegativePrompt)
        assertEquals(ComfyUiSeedMode.FIXED, migratedProfile.seedMode)
        assertEquals(778899L, migratedProfile.fixedSeed)
        assertEquals("legacy_txt.json", migratedProfile.txt2img.sourceName)
        assertTrue(migratedProfile.txt2img.isConfigured)
        // 规范化后顶层旧字段自动清零，避免后续保存残留
        assertNull(normalized.defaultNegativePrompt)
        assertNull(normalized.seedMode)
        assertNull(normalized.fixedSeed)
        assertNull(normalized.txt2img)

        // 直接通过 ComfyUiRuntimeProfile.fromConfig 读取未手动 normalized 的对象也能透明兼容
        val runtimeFromLegacy = ComfyUiRuntimeProfile.fromConfig(decodedLegacy)
        assertEquals("legacy negative", runtimeFromLegacy.defaultNegativePrompt)
        assertEquals(ComfyUiSeedMode.FIXED, runtimeFromLegacy.seedMode)
        assertEquals(778899L, runtimeFromLegacy.fixedSeed)
        assertEquals("legacy_txt.json", runtimeFromLegacy.txt2img.sourceName)

        // 场景 2：预设内已有独立配置时，旧版顶层字段不得覆盖预设配置
        val mixedJson = """
            {
              "baseUrl": "http://127.0.0.1:8188",
              "activeProfileId": "default",
              "profiles": [
                {
                  "id": "default",
                  "name": "新预设",
                  "defaultNegativePrompt": "profile negative",
                  "seedMode": "FIXED",
                  "fixedSeed": 555
                }
              ],
              "defaultNegativePrompt": "old top negative",
              "fixedSeed": 111
            }
        """.trimIndent()
        val decodedMixed = json.decodeFromString<ComfyUiImageConfig>(mixedJson)
        val mixedProfile = decodedMixed.activeProfile()
        assertEquals("profile negative", mixedProfile.defaultNegativePrompt)
        assertEquals(555L, mixedProfile.fixedSeed)
    }

    @Test
    fun `clearing txt2img and img2img acts independently on active profile only`() {
        val txtTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """{"6":{"class_type":"CLIPTextEncode","inputs":{"text":"__ETA_PROMPT__"}}}""",
            sourceName = "txt.json",
        )
        val imgTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """{"10":{"class_type":"LoadImage","inputs":{"image":"__ETA_IMAGE__"}}}""",
            sourceName = "img.json",
        )

        var config = ComfyUiImageConfig()
            .updateActiveProfile { it.copy(name = "预设 A", txt2img = txtTemplate, img2img = imgTemplate) }
            .createProfile(name = "预设 B", id = "profile_b")
            .updateActiveProfile { it.copy(txt2img = txtTemplate, img2img = imgTemplate) }

        // 仅清除当前预设（预设 B）的文生图，不影响其图生图，也不影响预设 A
        config = config.clearActiveTxt2Img()
        assertFalse(config.activeProfile().txt2img.isConfigured)
        assertTrue(config.activeProfile().img2img.isConfigured)
        val profileA = config.effectiveProfiles().first { it.id == ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID }
        assertTrue(profileA.txt2img.isConfigured)
        assertTrue(profileA.img2img.isConfigured)

        // 切回预设 A，仅清除预设 A 的图生图，不影响预设 A 的文生图，也不影响预设 B 的图生图
        config = config.selectProfile(ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID).clearActiveImg2Img()
        assertTrue(config.activeProfile().txt2img.isConfigured)
        assertFalse(config.activeProfile().img2img.isConfigured)
        val profileB = config.effectiveProfiles().first { it.id == "profile_b" }
        assertFalse(profileB.txt2img.isConfigured)
        assertTrue(profileB.img2img.isConfigured)
    }

    @Test
    fun `followWorkflowSize defaults true for new profiles, false for legacy JSON, and stays mutually exclusive with custom size`() {
        val json = Json { ignoreUnknownKeys = true }

        // 1. 旧版 JSON（含 profiles 但缺少 followWorkflowSize 键）反序列化后保持 false，不改变老预设行为
        val legacyProfilesJson = """
            {
              "baseUrl": "http://127.0.0.1:8188",
              "activeProfileId": "p_old",
              "profiles": [
                {
                  "id": "p_old",
                  "name": "老预设",
                  "defaultResolution": "R_2K"
                }
              ]
            }
        """.trimIndent()
        val decodedLegacy = json.decodeFromString<ComfyUiImageConfig>(legacyProfilesJson).normalized()
        assertFalse(decodedLegacy.activeProfile().followWorkflowSize)
        assertFalse(ComfyUiRuntimeProfile.fromConfig(decodedLegacy).followWorkflowSize)

        // 2. 全新 ComfyUiImageConfig()、createProfile() 及空列表损坏恢复默认启用 followWorkflowSize = true
        val fresh = ComfyUiImageConfig()
        assertTrue(fresh.activeProfile().followWorkflowSize)
        assertTrue(ComfyUiRuntimeProfile.fromConfig(fresh).followWorkflowSize)

        val withCreated = fresh.createProfile(name = "工作流 2")
        assertTrue(withCreated.activeProfile().followWorkflowSize)

        val recoveredFromEmpty = ComfyUiImageConfig(profiles = emptyList()).normalized()
        assertEquals(1, recoveredFromEmpty.profiles.size)
        assertTrue(recoveredFromEmpty.activeProfile().followWorkflowSize)

        // 3. normalized() 中自定义分辨率与 followWorkflowSize = true 互斥（含已对齐宽高验证早退条件）
        val alignedBoth = ComfyUiWorkflowProfile(
            customWidth = 1024,
            customHeight = 1024,
            followWorkflowSize = true,
        ).normalized()
        assertEquals(1024, alignedBoth.customWidth)
        assertEquals(1024, alignedBoth.customHeight)
        assertFalse(alignedBoth.followWorkflowSize)

        val unalignedBoth = ComfyUiWorkflowProfile(
            customWidth = 835,
            customHeight = 1217,
            followWorkflowSize = true,
        ).normalized()
        assertEquals(832, unalignedBoth.customWidth)
        assertEquals(1216, unalignedBoth.customHeight)
        assertFalse(unalignedBoth.followWorkflowSize)

        // 单边自定义（无效归零）时保留 followWorkflowSize = true
        val singleSideInvalid = ComfyUiWorkflowProfile(
            customWidth = 1024,
            customHeight = 0,
            followWorkflowSize = true,
        ).normalized()
        assertEquals(0, singleSideInvalid.customWidth)
        assertEquals(0, singleSideInvalid.customHeight)
        assertTrue(singleSideInvalid.followWorkflowSize)
    }

    @Test
    fun `resolveNativeSize covers binding originalValue, static latent, pre-tagged missing, mixed single-side, and invalid values`() {
        // 1. 绑定 originalValue（含整数串与 "832.0" 整数浮点串）
        val boundTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": "__ETA_WIDTH__",
                      "height": "__ETA_HEIGHT__",
                      "batch_size": 1
                    }
                  }
                }
            """.trimIndent(),
            bindings = listOf(
                ComfyUiFieldBinding(
                    nodeId = "5",
                    inputKey = "width",
                    role = ComfyUiPlaceholderRole.WIDTH,
                    originalValue = "832.0",
                    originalValueType = ComfyUiFieldBinding.VALUE_TYPE_DOUBLE,
                ),
                ComfyUiFieldBinding(
                    nodeId = "5",
                    inputKey = "height",
                    role = ComfyUiPlaceholderRole.HEIGHT,
                    originalValue = "1216",
                    originalValueType = ComfyUiFieldBinding.VALUE_TYPE_LONG,
                ),
            ),
        )
        val boundSize = ComfyUiWorkflow.resolveNativeSize(boundTemplate)
        assertEquals(ComfyUiNativeSize(width = 832, height = 1216, widthBound = true, heightBound = true), boundSize)

        // 2. 未绑定静态 EmptyLatentImage，优先于其他含 width/height 的普通节点，且跳过 JSONArray 连线
        val staticTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "1": {
                    "class_type": "CLIPTextEncodeSDXL",
                    "inputs": {
                      "width": 4096,
                      "height": 4096,
                      "text_g": "__ETA_PROMPT__"
                    }
                  },
                  "2": {
                    "class_type": "EmptySD3LatentImage",
                    "inputs": {
                      "width": ["99", 0],
                      "height": "not_a_number"
                    }
                  },
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": 1152,
                      "height": 896.0
                    }
                  }
                }
            """.trimIndent(),
        )
        val staticSize = ComfyUiWorkflow.resolveNativeSize(staticTemplate)
        assertEquals(ComfyUiNativeSize(width = 1152, height = 896, widthBound = false, heightBound = false), staticSize)

        // 3. 预打标缺失原值（含占位符且无 originalValue）返回 null，且标记已绑定
        val preTaggedMissing = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": "__ETA_WIDTH__",
                      "height": "__ETA_HEIGHT__"
                    }
                  }
                }
            """.trimIndent(),
            bindings = listOf(
                ComfyUiFieldBinding(
                    nodeId = "5",
                    inputKey = "width",
                    role = ComfyUiPlaceholderRole.WIDTH,
                    originalValue = "",
                ),
                ComfyUiFieldBinding(
                    nodeId = "5",
                    inputKey = "height",
                    role = ComfyUiPlaceholderRole.HEIGHT,
                    originalValue = "__ETA_HEIGHT__",
                ),
            ),
        )
        val missingSize = ComfyUiWorkflow.resolveNativeSize(preTaggedMissing)
        assertEquals(ComfyUiNativeSize(width = null, height = null, widthBound = true, heightBound = true), missingSize)

        // 4. 混合单边绑定：width 绑定有原值，height 未绑定取静态值；以及 width 绑定无原值，height 静态
        val mixedTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": "__ETA_WIDTH__",
                      "height": 1344
                    }
                  }
                }
            """.trimIndent(),
            bindings = listOf(
                ComfyUiFieldBinding(
                    nodeId = "5",
                    inputKey = "width",
                    role = ComfyUiPlaceholderRole.WIDTH,
                    originalValue = "768",
                ),
            ),
        )
        val mixedSize = ComfyUiWorkflow.resolveNativeSize(mixedTemplate)
        assertEquals(ComfyUiNativeSize(width = 768, height = 1344, widthBound = true, heightBound = false), mixedSize)

        val halfMissingTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": "__ETA_WIDTH__",
                      "height": 1088
                    }
                  }
                }
            """.trimIndent(),
        )
        val halfMissingSize = ComfyUiWorkflow.resolveNativeSize(halfMissingTemplate)
        assertEquals(ComfyUiNativeSize(width = null, height = 1088, widthBound = true, heightBound = false), halfMissingSize)

        // 5. 非法/越界值（0、负数、>16384、非整数浮点、布尔、非数字字符串、连线数组）均被安全跳过
        val invalidTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "1": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": 0,
                      "height": -512
                    }
                  },
                  "2": {
                    "class_type": "EmptySD3LatentImage",
                    "inputs": {
                      "width": 16385,
                      "height": 832.5
                    }
                  },
                  "3": {
                    "class_type": "CustomSizeNode",
                    "inputs": {
                      "width": true,
                      "height": ["1", 0]
                    }
                  },
                  "4": {
                    "class_type": "CustomSizeNode",
                    "inputs": {
                      "width": "1024px",
                      "height": "1024d"
                    }
                  }
                }
            """.trimIndent(),
            bindings = listOf(
                ComfyUiFieldBinding(
                    nodeId = "1",
                    inputKey = "width",
                    role = ComfyUiPlaceholderRole.WIDTH,
                    originalValue = "16385",
                ),
                ComfyUiFieldBinding(
                    nodeId = "1",
                    inputKey = "height",
                    role = ComfyUiPlaceholderRole.HEIGHT,
                    originalValue = "832.5",
                ),
            ),
        )
        val invalidSize = ComfyUiWorkflow.resolveNativeSize(invalidTemplate)
        assertEquals(ComfyUiNativeSize(width = null, height = null, widthBound = true, heightBound = true), invalidSize)

        // 边界值 1 与 16384 合法且可从非 EmptyLatent 节点回退解析
        val boundaryTemplate = ComfyUiWorkflowTemplate(
            taggedWorkflowJson = """
                {
                  "8": {
                    "class_type": "CustomResizeNode",
                    "inputs": {
                      "width": 1,
                      "height": "16384.0"
                    }
                  }
                }
            """.trimIndent(),
        )
        val boundarySize = ComfyUiWorkflow.resolveNativeSize(boundaryTemplate)
        assertEquals(ComfyUiNativeSize(width = 1, height = 16384, widthBound = false, heightBound = false), boundarySize)
    }
}
