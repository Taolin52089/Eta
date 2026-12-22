package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.agent.imagegen.ComfyUiRuntimeProfile
import io.github.qilaiwing.eta.agent.imagegen.ImageGenClient
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.ImageGenInputImage
import io.github.qilaiwing.eta.agent.imagegen.ImageGenRequest
import io.github.qilaiwing.eta.agent.imagegen.ImageGenRuntimeConfig
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiSeedMode
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import io.github.qilaiwing.eta.data.model.ImageGenAspectRatio
import io.github.qilaiwing.eta.data.model.ImageGenBackend
import io.github.qilaiwing.eta.data.model.ImageGenResolution
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ComfyUiProtocolMockServerTest {

    private val tinyPngBytes: ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
        0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
        0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
        0x42, 0x60, 0x82.toByte(),
    )

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    private fun sampleTxt2ImgTemplate(): ComfyUiWorkflowTemplate {
        val raw = """
            {
              "3": {
                "class_type": "KSampler",
                "inputs": {
                  "seed": "__ETA_SEED__",
                  "positive": ["6", 0]
                }
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "__ETA_PROMPT__"}
              }
            }
        """.trimIndent()
        return ComfyUiWorkflowTemplate(taggedWorkflowJson = raw)
    }

    private fun sampleImg2ImgTemplate(): ComfyUiWorkflowTemplate {
        val raw = """
            {
              "10": {
                "class_type": "LoadImage",
                "inputs": {"image": "__ETA_IMAGE__"}
              },
              "6": {
                "class_type": "CLIPTextEncode",
                "inputs": {"text": "__ETA_PROMPT__"}
              },
              "3": {
                "class_type": "KSampler",
                "inputs": {"seed": "__ETA_SEED__"}
              }
            }
        """.trimIndent()
        return ComfyUiWorkflowTemplate(taggedWorkflowJson = raw)
    }

    @Test
    fun `base url validation allows LAN HTTP and rejects userinfo query fragment`() {
        val (lanOk, lanErr) = ComfyUiHttp.validateAndNormalizeBaseUrl("http://192.168.1.50:8188/")
        assertNull(lanErr)
        assertEquals("http://192.168.1.50:8188", lanOk)
        assertTrue(ComfyUiHttp.isPrivateNetworkUrl("http://192.168.1.50:8188"))
        assertFalse(ComfyUiHttp.isPrivateNetworkUrl("http://127.0.0.1:8188"))

        assertNotNull(ComfyUiHttp.validateAndNormalizeBaseUrl("http://user:pass@192.168.1.50:8188").second)
        assertNotNull(ComfyUiHttp.validateAndNormalizeBaseUrl("http://192.168.1.50:8188?token=1").second)
        assertNotNull(ComfyUiHttp.validateAndNormalizeBaseUrl("http://192.168.1.50:8188#frag").second)
        assertNotNull(ComfyUiHttp.validateAndNormalizeBaseUrl("http://example.com:8188").second)
        assertNull(ComfyUiHttp.validateAndNormalizeBaseUrl("https://comfy.example.com").second)
    }

    @Test
    fun `system stats probe parses version and gpu without exposing argv and sends bearer auth`() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "system": {
                        "comfyui_version": "0.46.4",
                        "argv": ["--listen", "--secret-flag=TOP_SECRET_VALUE"]
                      },
                      "devices": [
                        {
                          "name": "NVIDIA RTX 4090",
                          "type": "cuda",
                          "vram_total": 25769803776,
                          "vram_free": 21474836480
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val probe = ComfyUiConnectionProbe.probe(
                rawBaseUrl = baseUrl,
                auth = ComfyUiAuthConfig(mode = ComfyUiAuthMode.BEARER, secret = "my-secret-token"),
                client = testClient(),
            )
            val recorded = server.takeRequest()
            assertEquals("/system_stats", recorded.path)
            assertEquals("Bearer my-secret-token", recorded.getHeader("Authorization"))
            assertEquals("0.46.4", probe.comfyVersion)
            assertEquals("NVIDIA RTX 4090", probe.deviceName)
            val summary = probe.formatSummary()
            assertTrue(summary.contains("0.46.4"))
            assertTrue(summary.contains("RTX 4090"))
            assertFalse(summary.contains("TOP_SECRET_VALUE"))
            assertFalse(summary.contains("--listen"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `blocks 3xx redirects without following`() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "https://evil.example.com/steal"),
        )
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            try {
                ComfyUiConnectionProbe.probe(
                    rawBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(mode = ComfyUiAuthMode.BEARER, secret = "tok"),
                    client = testClient(),
                )
                fail("Expected redirect to be blocked")
            } catch (e: ImageGenException) {
                assertEquals("HTTP_302_REDIRECT_BLOCKED", e.code)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `ws txt2img filters other prompt ids and returns actual fixed seed`() {
        val server = MockWebServer()
        val wsServerRef = CopyOnWriteArrayList<WebSocket>()
        val wsOpenedLatch = CountDownLatch(1)
        val promptPostedLatch = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            wsServerRef.add(webSocket)
                            wsOpenedLatch.countDown()
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(1000, null)
                        }
                    })
                    path == "/prompt" -> {
                        promptPostedLatch.countDown()
                        // 收到 /prompt 后经 WS 推送：先发无关 prompt_id 错误，再发本任务执行与完成
                        Thread {
                            wsOpenedLatch.await(2, TimeUnit.SECONDS)
                            val ws = wsServerRef.firstOrNull() ?: return@Thread
                            ws.send("""{"type":"execution_error","data":{"prompt_id":"other-job","exception_message":"should ignore"}}""")
                            ws.send("""{"type":"execution_start","data":{"prompt_id":"job-123"}}""")
                            ws.send("""{"type":"executing","data":{"prompt_id":"job-123","node":"3"}}""")
                            ws.send("""{"type":"executing","data":{"prompt_id":"job-123","node":null}}""")
                        }.start()
                        MockResponse().setResponseCode(200).setBody("""{"prompt_id":"job-123"}""")
                    }
                    path == "/history/job-123" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "job-123": {
                            "status": {"completed": true, "status_str": "success", "messages": []},
                            "outputs": {
                              "6005:5996": {
                                "gifs": [{"filename": "ignore.mp4"}],
                                "images": [
                                  {"filename": "preview.png", "subfolder": "", "type": "temp"},
                                  {"filename": "final.png", "subfolder": "sub", "type": "output", "metadata": {"extra": 1}}
                                ]
                              }
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                    path.startsWith("/view?") -> {
                        assertTrue(path.contains("filename=final.png"))
                        assertTrue(path.contains("subfolder=sub"))
                        assertTrue(path.contains("type=output"))
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .setBody(Buffer().write(tinyPngBytes))
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val config = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "Local Comfy",
                baseUrl = baseUrl,
                apiKey = "",
                comfyUi = ComfyUiRuntimeProfile(
                    authMode = ComfyUiAuthMode.NONE,
                    timeoutSeconds = 30,
                    txt2img = sampleTxt2ImgTemplate(),
                    seedMode = ComfyUiSeedMode.FIXED,
                    fixedSeed = 20260420L,
                ),
            )
            val outputs = ImageGenClient.generate(
                config = config,
                request = ImageGenRequest(
                    prompt = "a blue sky over kibotos",
                    aspectRatio = ImageGenAspectRatio.RATIO_1_1,
                    resolution = ImageGenResolution.R_1K,
                    count = 1,
                ),
                httpClient = testClient(),
            )
            assertEquals(1, outputs.size)
            assertEquals("image/png", outputs[0].mimeType)
            assertEquals(20260420L, outputs[0].seed)
        } finally {
            wsServerRef.forEach { runCatching { it.close(1000, null) } }
            server.shutdown()
        }
    }

    @Test
    fun `falls back to polling when ws fails and supports img2img upload using server filename`() {
        val server = MockWebServer()
        var uploadedRequestBody = ""
        var postedPromptBody = ""
        var historyPolls = 0

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().setResponseCode(404)
                    path == "/upload/image" -> {
                        uploadedRequestBody = request.body.readUtf8()
                        MockResponse().setResponseCode(200).setBody(
                            """{"name":"renamed_001.png","subfolder":"eta_in","type":"input"}""",
                        )
                    }
                    path == "/prompt" -> {
                        postedPromptBody = request.body.readUtf8()
                        MockResponse().setResponseCode(200).setBody("""{"prompt_id":"edit-job-1"}""")
                    }
                    path == "/history/edit-job-1" -> {
                        historyPolls++
                        if (historyPolls == 1) {
                            MockResponse().setResponseCode(200).setBody("{}")
                        } else {
                            // 刻意省略 status 且仅有 temp 图，验证宽松解析与 temp 回退
                            MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "edit-job-1": {
                                    "outputs": {
                                      "9": {
                                        "images": [{"filename": "only_temp.png", "subfolder": "", "type": "temp"}]
                                      }
                                    }
                                  }
                                }
                                """.trimIndent(),
                            )
                        }
                    }
                    path == "/queue" -> MockResponse().setResponseCode(200).setBody(
                        """{"queue_running":[[1,"edit-job-1"]],"queue_pending":[]}""",
                    )
                    path.startsWith("/view?") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(tinyPngBytes))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val config = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "Local Comfy",
                baseUrl = baseUrl,
                apiKey = "pwd123",
                comfyUi = ComfyUiRuntimeProfile(
                    authMode = ComfyUiAuthMode.BASIC,
                    basicUsername = "sensei",
                    timeoutSeconds = 30,
                    txt2img = sampleTxt2ImgTemplate(),
                    img2img = sampleImg2ImgTemplate(),
                    seedMode = ComfyUiSeedMode.RANDOM,
                ),
            )
            val outputs = ComfyUiGenerationPipeline.generate(
                config = config,
                request = ImageGenRequest(
                    prompt = "make it anime",
                    referenceImages = listOf(ImageGenInputImage(tinyPngBytes, "image/png", 1, 1)),
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            assertEquals(1, outputs.size)
            assertNotNull(outputs[0].seed)
            assertTrue(uploadedRequestBody.contains("name=\"type\""))
            assertTrue(uploadedRequestBody.contains("input"))
            assertTrue(uploadedRequestBody.contains("name=\"overwrite\""))
            val promptJson = JSONObject(postedPromptBody).getJSONObject("prompt")
            assertEquals("eta_in/renamed_001.png", promptJson.getJSONObject("10").getJSONObject("inputs").getString("image"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `parses execution_error from status messages sanitizing control chars and truncating`() {
        val longMsg = "CUDA\u0000\u0007\nout of memory " + "x".repeat(300)
        val history = JSONObject(
            """
            {
              "err-job": {
                "status": {
                  "status_str": "error",
                  "completed": false,
                  "messages": [
                    ["execution_start", {"prompt_id": "err-job"}],
                    ["execution_error", {
                      "node_id": "6005:5996",
                      "node_type": "KSampler",
                      "exception_type": "RuntimeError",
                      "exception_message": ${JSONObject.quote(longMsg)}
                    }]
                  ]
                },
                "outputs": {}
              }
            }
            """.trimIndent(),
        )
        val parsed = ComfyUiJobMonitor.parseHistoryResult(history, "err-job")
        assertTrue(parsed is ComfyUiHistoryParseResult.Failed)
        val failed = parsed as ComfyUiHistoryParseResult.Failed
        assertEquals("COMFYUI_EXECUTION_ERROR", failed.code)
        assertTrue(failed.message.contains("KSampler(#6005:5996)"))
        assertTrue(failed.message.contains("RuntimeError"))
        assertFalse(failed.message.contains('\u0000'))
        assertFalse(failed.message.contains('\u0007'))
        assertFalse(failed.message.contains('\n'))
        assertTrue(failed.message.length <= ComfyUiHttp.MAX_ERROR_MESSAGE_CHARS + 32)
    }

    @Test
    fun `atomic cancel uses jobs cancel first and legacy fallback never sends empty interrupt body`() {
        // Case 1: 新版 /api/jobs/{id}/cancel 返回 200，不发 /queue 或 /interrupt
        run {
            val server = MockWebServer()
            val recordedPaths = CopyOnWriteArrayList<String>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    recordedPaths += request.path.orEmpty()
                    return MockResponse().setResponseCode(200).setBody("{}")
                }
            }
            server.start()
            try {
                val baseUrl = server.url("").toString().trimEnd('/')
                ComfyUiHttp.cancelPrompt(
                    normalizedBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(ComfyUiAuthMode.NONE),
                    promptId = "p-modern",
                    observedExecuting = true,
                    client = testClient(),
                )
                assertEquals(listOf("/api/jobs/p-modern/cancel"), recordedPaths)
            } finally {
                server.shutdown()
            }
        }

        // Case 2: 旧版 404 + 未进入 executing => 只删队列，不调 /interrupt
        run {
            val server = MockWebServer()
            val recorded = CopyOnWriteArrayList<Pair<String, String>>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    recorded += path to request.body.readUtf8()
                    return if (path.contains("/api/jobs/")) {
                        MockResponse().setResponseCode(404)
                    } else {
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                }
            }
            server.start()
            try {
                val baseUrl = server.url("").toString().trimEnd('/')
                ComfyUiHttp.cancelPrompt(
                    normalizedBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(ComfyUiAuthMode.NONE),
                    promptId = "p-queued",
                    observedExecuting = false,
                    client = testClient(),
                )
                assertEquals(listOf("/api/jobs/p-queued/cancel", "/queue"), recorded.map { it.first })
                val deleteJson = JSONObject(recorded[1].second)
                assertEquals("p-queued", deleteJson.getJSONArray("delete").getString(0))
            } finally {
                server.shutdown()
            }
        }

        // Case 3: 旧版 404 + 已观测 executing => /queue delete + /interrupt {"prompt_id": ...}
        run {
            val server = MockWebServer()
            val recorded = CopyOnWriteArrayList<Pair<String, String>>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    recorded += path to request.body.readUtf8()
                    return if (path.contains("/api/jobs/")) {
                        MockResponse().setResponseCode(405)
                    } else {
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                }
            }
            server.start()
            try {
                val baseUrl = server.url("").toString().trimEnd('/')
                ComfyUiHttp.cancelPrompt(
                    normalizedBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(ComfyUiAuthMode.NONE),
                    promptId = "p-running",
                    observedExecuting = true,
                    client = testClient(),
                )
                assertEquals(listOf("/api/jobs/p-running/cancel", "/queue", "/interrupt"), recorded.map { it.first })
                val interruptBody = JSONObject(recorded[2].second)
                assertEquals("p-running", interruptBody.getString("prompt_id"))
            } finally {
                server.shutdown()
            }
        }
    }

    @Test
    fun `cancelling runController triggers remote cancel during awaitCompletion`() {
        val server = MockWebServer()
        val cancelCalledLatch = CountDownLatch(1)
        val firstPollLatch = CountDownLatch(1)
        val cancelPaths = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().setResponseCode(404)
                    path == "/prompt" -> MockResponse().setResponseCode(200).setBody("""{"prompt_id":"cancel-me"}""")
                    path == "/history/cancel-me" -> {
                        firstPollLatch.countDown()
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                    path == "/queue" -> MockResponse().setResponseCode(200).setBody(
                        """{"queue_running":[[1,"cancel-me"]],"queue_pending":[]}""",
                    )
                    path == "/api/jobs/cancel-me/cancel" -> {
                        cancelPaths += path
                        cancelCalledLatch.countDown()
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val controller = AgentRunController()
            Thread {
                firstPollLatch.await(2, TimeUnit.SECONDS)
                Thread.sleep(60)
                controller.cancel()
            }.start()

            val baseUrl = server.url("").toString().trimEnd('/')
            val config = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "Local Comfy",
                baseUrl = baseUrl,
                apiKey = "",
                comfyUi = ComfyUiRuntimeProfile(
                    authMode = ComfyUiAuthMode.NONE,
                    timeoutSeconds = 30,
                    txt2img = sampleTxt2ImgTemplate(),
                ),
            )
            try {
                ComfyUiGenerationPipeline.generate(
                    config = config,
                    request = ImageGenRequest(prompt = "long job"),
                    runController = controller,
                    httpClient = testClient(),
                    pollIntervalMs = 50L,
                    wsHandshakeTimeoutMs = 200L,
                )
                fail("Expected AgentRunCancelledException")
            } catch (_: AgentRunCancelledException) {
                // expected
            }
            assertTrue(cancelCalledLatch.await(3, TimeUnit.SECONDS))
            assertEquals(listOf("/api/jobs/cancel-me/cancel"), cancelPaths)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `timeout triggers remote cancel and throws COMFYUI_TIMEOUT`() {
        val server = MockWebServer()
        val cancelCalledLatch = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().setResponseCode(404)
                    path == "/prompt" -> MockResponse().setResponseCode(200).setBody("""{"prompt_id":"slow-job"}""")
                    path == "/history/slow-job" -> MockResponse().setResponseCode(200).setBody("{}")
                    path == "/queue" -> MockResponse().setResponseCode(200).setBody("""{"queue_running":[[1,"slow-job"]],"queue_pending":[]}""")
                    path == "/api/jobs/slow-job/cancel" -> {
                        cancelCalledLatch.countDown()
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            try {
                ComfyUiJobMonitor.awaitCompletion(
                    normalizedBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(ComfyUiAuthMode.NONE),
                    promptId = "slow-job",
                    wsSession = null,
                    timeoutMs = 1_000L,
                    runController = null,
                    httpClient = testClient(),
                    pollIntervalMs = 100L,
                )
                fail("Expected COMFYUI_TIMEOUT")
            } catch (e: ImageGenException) {
                assertEquals("COMFYUI_TIMEOUT", e.code)
            }
            assertTrue(cancelCalledLatch.await(3, TimeUnit.SECONDS))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `concurrent uploadImage requests generate distinct filenames`() {
        val server = MockWebServer()
        val uploadedBodies = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/upload/image") {
                    uploadedBodies += request.body.readUtf8()
                    return MockResponse().setResponseCode(200)
                        .setBody("""{"name":"ok.png","subfolder":"","type":"input"}""")
                }
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val image = ImageGenInputImage(tinyPngBytes, "image/png", 1, 1)
            val startLatch = CountDownLatch(1)
            val doneLatch = CountDownLatch(2)
            val errors = CopyOnWriteArrayList<Throwable>()

            repeat(2) {
                Thread {
                    try {
                        startLatch.await(2, TimeUnit.SECONDS)
                        ComfyUiHttp.uploadImage(
                            normalizedBaseUrl = baseUrl,
                            auth = ComfyUiAuthConfig(ComfyUiAuthMode.NONE),
                            image = image,
                            index = 0,
                            runController = null,
                            client = testClient(),
                        )
                    } catch (t: Throwable) {
                        errors += t
                    } finally {
                        doneLatch.countDown()
                    }
                }.start()
            }
            startLatch.countDown()
            assertTrue(doneLatch.await(5, TimeUnit.SECONDS))
            assertTrue("Unexpected errors: $errors", errors.isEmpty())
            assertEquals(2, uploadedBodies.size)

            val filenameRegex = Regex("""filename="(eta_ref_[0-9a-f]{8}_0\.png)"""")
            val names = uploadedBodies.mapNotNull { filenameRegex.find(it)?.groupValues?.get(1) }
            assertEquals(2, names.size)
            assertFalse("Expected distinct filenames but got $names", names[0] == names[1])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `streaming batch budget aborts with IMAGE_BATCH_TOO_LARGE before downloading oversized second image`() {
        val server = MockWebServer()
        // 第 1 张图 3000 字节，第 2 张图 2000 字节；批量预算 4096 字节，第 2 张图应触发流式 IMAGE_BATCH_TOO_LARGE
        val img1 = tinyPngBytes + ByteArray(3000 - tinyPngBytes.size)
        val img2 = tinyPngBytes + ByteArray(2000 - tinyPngBytes.size)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().setResponseCode(404)
                    path == "/prompt" -> MockResponse().setResponseCode(200).setBody("""{"prompt_id":"batch-job"}""")
                    path == "/history/batch-job" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "batch-job": {
                            "status": {"completed": true, "status_str": "success", "messages": []},
                            "outputs": {
                              "9": {
                                "images": [
                                  {"filename": "img1.png", "subfolder": "", "type": "output"},
                                  {"filename": "img2.png", "subfolder": "", "type": "output"}
                                ]
                              }
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                    path.contains("filename=img1.png") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(img1))
                    path.contains("filename=img2.png") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(img2))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val config = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "Local Comfy",
                baseUrl = baseUrl,
                apiKey = "",
                comfyUi = ComfyUiRuntimeProfile(
                    authMode = ComfyUiAuthMode.NONE,
                    timeoutSeconds = 30,
                    txt2img = sampleTxt2ImgTemplate(),
                ),
            )
            try {
                ComfyUiGenerationPipeline.generate(
                    config = config,
                    request = ImageGenRequest(prompt = "two big images", count = 2),
                    httpClient = testClient(),
                    pollIntervalMs = 50L,
                    wsHandshakeTimeoutMs = 200L,
                    maxBatchBytes = 4096,
                )
                fail("Expected IMAGE_BATCH_TOO_LARGE")
            } catch (e: ImageGenException) {
                assertEquals("IMAGE_BATCH_TOO_LARGE", e.code)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `ws client_id matches prompt body and Bearer or Basic Authorization is sent across ws upload and prompt`() {
        val cases = listOf(
            Triple(ComfyUiAuthMode.BEARER, "", "secret-bearer-token") to "Bearer secret-bearer-token",
            Triple(ComfyUiAuthMode.BASIC, "arona", "secret-basic-pass") to Credentials.basic("arona", "secret-basic-pass"),
        )

        for ((authSpec, expectedAuthHeader) in cases) {
            val (mode, user, secret) = authSpec
            val server = MockWebServer()
            val wsServerRef = CopyOnWriteArrayList<WebSocket>()
            val wsOpenedLatch = CountDownLatch(1)
            val recordedHeaders = CopyOnWriteArrayList<Pair<String, String?>>()
            var wsClientId = ""
            var promptBodyText = ""

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    recordedHeaders += path.substringBefore('?') to request.getHeader("Authorization")
                    return when {
                        path.startsWith("/ws?") -> {
                            wsClientId = path.substringAfter("clientId=").substringBefore('&')
                            MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                                override fun onOpen(webSocket: WebSocket, response: Response) {
                                    wsServerRef.add(webSocket)
                                    wsOpenedLatch.countDown()
                                }

                                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                                    webSocket.close(1000, null)
                                }
                            })
                        }
                        path == "/upload/image" -> MockResponse().setResponseCode(200)
                            .setBody("""{"name":"uploaded_auth.png","subfolder":"","type":"input"}""")
                        path == "/prompt" -> {
                            promptBodyText = request.body.readUtf8()
                            Thread {
                                wsOpenedLatch.await(2, TimeUnit.SECONDS)
                                wsServerRef.firstOrNull()?.send(
                                    """{"type":"execution_success","data":{"prompt_id":"auth-job"}}""",
                                )
                            }.start()
                            MockResponse().setResponseCode(200).setBody("""{"prompt_id":"auth-job"}""")
                        }
                        path == "/history/auth-job" -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "auth-job": {
                                "status": {"completed": true, "status_str": "success", "messages": []},
                                "outputs": {
                                  "9": {
                                    "images": [{"filename": "out.png", "subfolder": "", "type": "output"}]
                                  }
                                }
                              }
                            }
                            """.trimIndent(),
                        )
                        path.startsWith("/view?") -> MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .setBody(Buffer().write(tinyPngBytes))
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start()
            try {
                val baseUrl = server.url("").toString().trimEnd('/')
                val config = ImageGenRuntimeConfig(
                    enabled = true,
                    backend = ImageGenBackend.COMFYUI,
                    model = "Local Comfy",
                    baseUrl = baseUrl,
                    apiKey = secret,
                    comfyUi = ComfyUiRuntimeProfile(
                        authMode = mode,
                        basicUsername = user,
                        timeoutSeconds = 30,
                        txt2img = sampleTxt2ImgTemplate(),
                        img2img = sampleImg2ImgTemplate(),
                    ),
                )
                val outputs = ComfyUiGenerationPipeline.generate(
                    config = config,
                    request = ImageGenRequest(
                        prompt = "auth verification",
                        referenceImages = listOf(ImageGenInputImage(tinyPngBytes, "image/png", 1, 1)),
                    ),
                    httpClient = testClient(),
                    pollIntervalMs = 50L,
                    wsHandshakeTimeoutMs = 2_000L,
                )
                assertEquals(1, outputs.size)

                // 验证 /prompt body 结构与 client_id 与 /ws?clientId=... 完全一致
                assertTrue(wsClientId.isNotBlank())
                val promptEnvelope = JSONObject(promptBodyText)
                assertEquals(wsClientId, promptEnvelope.getString("client_id"))
                val promptGraph = promptEnvelope.getJSONObject("prompt")
                assertEquals("auth verification", promptGraph.getJSONObject("6").getJSONObject("inputs").getString("text"))
                assertEquals("uploaded_auth.png", promptGraph.getJSONObject("10").getJSONObject("inputs").getString("image"))

                // 验证 /ws, /upload/image, /prompt 均携带正确的 Authorization 头
                val authByPath = recordedHeaders.toMap()
                assertEquals(expectedAuthHeader, authByPath["/ws"])
                assertEquals(expectedAuthHeader, authByPath["/upload/image"])
                assertEquals(expectedAuthHeader, authByPath["/prompt"])
            } finally {
                wsServerRef.forEach { runCatching { it.close(1000, null) } }
                server.shutdown()
            }
        }
    }

    @Test
    fun `ws execution_error aborts generation immediately with COMFYUI_EXECUTION_ERROR`() {
        val server = MockWebServer()
        val wsServerRef = CopyOnWriteArrayList<WebSocket>()
        val wsOpenedLatch = CountDownLatch(1)
        val cancelCalls = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            wsServerRef.add(webSocket)
                            wsOpenedLatch.countDown()
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(1000, null)
                        }
                    })
                    path == "/prompt" -> {
                        Thread {
                            wsOpenedLatch.await(2, TimeUnit.SECONDS)
                            wsServerRef.firstOrNull()?.send(
                                """
                                {
                                  "type": "execution_error",
                                  "data": {
                                    "prompt_id": "ws-err-job",
                                    "node_id": "3",
                                    "node_type": "KSampler",
                                    "exception_type": "ValueError",
                                    "exception_message": "Invalid latent shape"
                                  }
                                }
                                """.trimIndent(),
                            )
                        }.start()
                        MockResponse().setResponseCode(200).setBody("""{"prompt_id":"ws-err-job"}""")
                    }
                    path.contains("/cancel") -> {
                        cancelCalls += path
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val config = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "Local Comfy",
                baseUrl = baseUrl,
                apiKey = "",
                comfyUi = ComfyUiRuntimeProfile(
                    authMode = ComfyUiAuthMode.NONE,
                    timeoutSeconds = 30,
                    txt2img = sampleTxt2ImgTemplate(),
                ),
            )
            try {
                ComfyUiGenerationPipeline.generate(
                    config = config,
                    request = ImageGenRequest(prompt = "trigger ws error"),
                    httpClient = testClient(),
                    pollIntervalMs = 50L,
                    wsHandshakeTimeoutMs = 2_000L,
                )
                fail("Expected COMFYUI_EXECUTION_ERROR")
            } catch (e: ImageGenException) {
                assertEquals("COMFYUI_EXECUTION_ERROR", e.code)
                assertTrue(e.message.contains("KSampler(#3)"))
                assertTrue(e.message.contains("Invalid latent shape"))
            }
            // 服务端已进入错误终态，不应再补发无意义远端 cancel
            assertTrue(cancelCalls.isEmpty())
        } finally {
            wsServerRef.forEach { runCatching { it.close(1000, null) } }
            server.shutdown()
        }
    }

    @Test
    fun `auth config toString redacts secret and blocks redirects even with redirecting client`() {
        val auth = ComfyUiAuthConfig(mode = ComfyUiAuthMode.BASIC, username = "alice", secret = "super-secret-value")
        val rendered = auth.toString()
        assertFalse(rendered.contains("super-secret-value"))
        assertFalse(rendered.contains("alice"))

        assertTrue(ComfyUiHttp.isPrivateNetworkUrl("http://comfy.lan:8188"))
        assertTrue(ComfyUiHttp.isPrivateNetworkUrl("http://gpu.home.arpa:8188"))
        assertTrue(ComfyUiHttp.isPrivateNetworkUrl("http://comfy-pc:8188"))
        assertTrue(ComfyUiHttp.isPrivateNetworkUrl("http://100.64.0.5:8188"))
        assertFalse(ComfyUiHttp.isPrivateNetworkUrl("http://100.128.0.1:8188"))

        // 即使外部注入 followRedirects(true) 的客户端，内部也必须强制禁重定向
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "https://evil.example.com/leak"),
        )
        server.start()
        try {
            val redirectingClient = OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
            val baseUrl = server.url("").toString().trimEnd('/')
            try {
                ComfyUiConnectionProbe.probe(
                    rawBaseUrl = baseUrl,
                    auth = ComfyUiAuthConfig(ComfyUiAuthMode.BEARER, secret = "tok"),
                    client = redirectingClient,
                )
                fail("Expected HTTP_302_REDIRECT_BLOCKED")
            } catch (e: ImageGenException) {
                assertEquals("HTTP_302_REDIRECT_BLOCKED", e.code)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `pipeline uses profile custom dimensions when configured and falls back to aspect ratio otherwise`() {
        val submittedGraphs = CopyOnWriteArrayList<JSONObject>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/prompt" -> {
                        val body = JSONObject(request.body.readUtf8())
                        submittedGraphs += body.getJSONObject("prompt")
                        MockResponse().setResponseCode(200).setBody("""{"prompt_id":"pid-dim"}""")
                    }
                    path == "/history/pid-dim" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "pid-dim": {
                            "status": {"completed": true, "status_str": "success"},
                            "outputs": {
                              "9": {
                                "images": [{"filename": "out.png", "subfolder": "", "type": "output"}]
                              }
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                    path.startsWith("/view?") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(tinyPngBytes))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val sizedTemplate = ComfyUiWorkflowTemplate(
                taggedWorkflowJson = """
                    {
                      "3": {
                        "class_type": "KSampler",
                        "inputs": {
                          "seed": "__ETA_SEED__",
                          "positive": ["6", 0],
                          "latent_image": ["5", 0]
                        }
                      },
                      "5": {
                        "class_type": "EmptyLatentImage",
                        "inputs": {
                          "width": "__ETA_WIDTH__",
                          "height": "__ETA_HEIGHT__",
                          "batch_size": 1
                        }
                      },
                      "6": {
                        "class_type": "CLIPTextEncode",
                        "inputs": {"text": "__ETA_PROMPT__"}
                      }
                    }
                """.trimIndent(),
            )

            // 1. 启用自定义分辨率 832x1216：覆盖 request 的 16:9 / 2K
            val customConfig = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "CustomDim",
                baseUrl = baseUrl,
                apiKey = "",
                defaultAspectRatio = ImageGenAspectRatio.RATIO_16_9,
                defaultResolution = ImageGenResolution.R_2K,
                comfyUi = ComfyUiRuntimeProfile(
                    txt2img = sizedTemplate,
                    defaultAspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    defaultResolution = ImageGenResolution.R_2K,
                    customWidth = 835,
                    customHeight = 1217,
                ),
            )
            ComfyUiGenerationPipeline.generate(
                config = customConfig,
                request = ImageGenRequest(
                    prompt = "custom size test",
                    aspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    resolution = ImageGenResolution.R_2K,
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            assertEquals(1, submittedGraphs.size)
            val customLatent = submittedGraphs[0].getJSONObject("5").getJSONObject("inputs")
            assertEquals(832, customLatent.getInt("width"))
            assertEquals(1216, customLatent.getInt("height"))

            // 2. 未启用自定义分辨率（0x0）：走标准 resolveDimensions(RATIO_16_9, R_1K)
            val standardConfig = customConfig.copy(
                comfyUi = customConfig.comfyUi!!.copy(customWidth = 0, customHeight = 0),
            )
            ComfyUiGenerationPipeline.generate(
                config = standardConfig,
                request = ImageGenRequest(
                    prompt = "standard size test",
                    aspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    resolution = ImageGenResolution.R_1K,
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            assertEquals(2, submittedGraphs.size)
            val (expectedW, expectedH) = ComfyUiWorkflow.resolveDimensions(
                ImageGenAspectRatio.RATIO_16_9,
                ImageGenResolution.R_1K,
            )
            val standardLatent = submittedGraphs[1].getJSONObject("5").getJSONObject("inputs")
            assertEquals(expectedW, standardLatent.getInt("width"))
            assertEquals(expectedH, standardLatent.getInt("height"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `pipeline strictly follows workflow native size for txt2img and img2img, respects custom override, and falls back safely when missing`() {
        val submittedGraphs = CopyOnWriteArrayList<JSONObject>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/ws?") -> MockResponse().setResponseCode(404)
                    path == "/upload/image" -> MockResponse().setResponseCode(200)
                        .setBody("""{"name":"uploaded_ref.png","subfolder":"","type":"input"}""")
                    path == "/prompt" -> {
                        val body = JSONObject(request.body.readUtf8())
                        submittedGraphs += body.getJSONObject("prompt")
                        MockResponse().setResponseCode(200).setBody("""{"prompt_id":"pid-follow"}""")
                    }
                    path == "/history/pid-follow" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "pid-follow": {
                            "status": {"completed": true, "status_str": "success"},
                            "outputs": {
                              "9": {
                                "images": [{"filename": "out.png", "subfolder": "", "type": "output"}]
                              }
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                    path.startsWith("/view?") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(tinyPngBytes))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')

            // 通过真实 inspectWorkflow + applyBindings 构建文生图模板（原生 832 × 1216）
            val txtRaw = """
                {
                  "3": {
                    "class_type": "KSampler",
                    "inputs": {
                      "seed": 111,
                      "positive": ["6", 0],
                      "latent_image": ["5", 0]
                    }
                  },
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": 832,
                      "height": 1216,
                      "batch_size": 1
                    }
                  },
                  "6": {
                    "class_type": "CLIPTextEncode",
                    "inputs": {"text": "portrait"}
                  }
                }
            """.trimIndent()
            val txtInspect = ComfyUiWorkflow.inspectWorkflow(txtRaw)
            val txtTemplate = ComfyUiWorkflow.applyBindings(
                rawWorkflowJson = txtInspect.normalizedPromptJson,
                bindings = txtInspect.suggestedBindings,
                sourceName = "txt.json",
            )

            // 通过真实 inspectWorkflow + applyBindings 构建图生图模板（原生 768 × 1024）
            val imgRaw = """
                {
                  "10": {
                    "class_type": "LoadImage",
                    "inputs": {"image": "ref.png"}
                  },
                  "3": {
                    "class_type": "KSampler",
                    "inputs": {
                      "seed": 222,
                      "positive": ["6", 0],
                      "latent_image": ["5", 0]
                    }
                  },
                  "5": {
                    "class_type": "EmptyLatentImage",
                    "inputs": {
                      "width": 768,
                      "height": 1024,
                      "batch_size": 1
                    }
                  },
                  "6": {
                    "class_type": "CLIPTextEncode",
                    "inputs": {"text": "edit portrait"}
                  }
                }
            """.trimIndent()
            val imgInspect = ComfyUiWorkflow.inspectWorkflow(imgRaw)
            val imgTemplate = ComfyUiWorkflow.applyBindings(
                rawWorkflowJson = imgInspect.normalizedPromptJson,
                bindings = imgInspect.suggestedBindings,
                sourceName = "img.json",
            )

            // 预打标且无 originalValue 的模板
            val preTaggedNoOriginal = ComfyUiWorkflowTemplate(
                taggedWorkflowJson = """
                    {
                      "3": {
                        "class_type": "KSampler",
                        "inputs": {
                          "seed": "__ETA_SEED__",
                          "positive": ["6", 0],
                          "latent_image": ["5", 0]
                        }
                      },
                      "5": {
                        "class_type": "EmptyLatentImage",
                        "inputs": {
                          "width": "__ETA_WIDTH__",
                          "height": "__ETA_HEIGHT__",
                          "batch_size": 1
                        }
                      },
                      "6": {
                        "class_type": "CLIPTextEncode",
                        "inputs": {"text": "__ETA_PROMPT__"}
                      }
                    }
                """.trimIndent(),
            )

            val baseComfyProfile = ComfyUiRuntimeProfile(
                txt2img = txtTemplate,
                img2img = imgTemplate,
                defaultAspectRatio = ImageGenAspectRatio.RATIO_4_3,
                defaultResolution = ImageGenResolution.R_1K,
                followWorkflowSize = true,
            )
            val baseConfig = ImageGenRuntimeConfig(
                enabled = true,
                backend = ImageGenBackend.COMFYUI,
                model = "FollowWorkflow",
                baseUrl = baseUrl,
                apiKey = "",
                defaultAspectRatio = ImageGenAspectRatio.RATIO_4_3,
                defaultResolution = ImageGenResolution.R_1K,
                comfyUi = baseComfyProfile,
            )

            // 1. 文生图开启 followWorkflowSize：忽略 Agent 传入的 RATIO_16_9 + R_2K，严格提交 832 × 1216
            ComfyUiGenerationPipeline.generate(
                config = baseConfig,
                request = ImageGenRequest(
                    prompt = "follow txt2img native",
                    aspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    resolution = ImageGenResolution.R_2K,
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            val txtLatent = submittedGraphs[0].getJSONObject("5").getJSONObject("inputs")
            assertEquals(832, txtLatent.getInt("width"))
            assertEquals(1216, txtLatent.getInt("height"))

            // 2. 图生图开启 followWorkflowSize：独立跟随图生图模板原生尺寸 768 × 1024
            ComfyUiGenerationPipeline.generate(
                config = baseConfig,
                request = ImageGenRequest(
                    prompt = "follow img2img native",
                    aspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    resolution = ImageGenResolution.R_4K,
                    referenceImages = listOf(ImageGenInputImage(tinyPngBytes, "image/png", 1, 1)),
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            val imgLatent = submittedGraphs[1].getJSONObject("5").getJSONObject("inputs")
            assertEquals(768, imgLatent.getInt("width"))
            assertEquals(1024, imgLatent.getInt("height"))

            // 3. 自定义分辨率优先级高于跟随工作流
            val customOverrideConfig = baseConfig.copy(
                comfyUi = baseComfyProfile.copy(
                    followWorkflowSize = true,
                    customWidth = 640,
                    customHeight = 960,
                ),
            )
            ComfyUiGenerationPipeline.generate(
                config = customOverrideConfig,
                request = ImageGenRequest(
                    prompt = "custom beats follow",
                    aspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    resolution = ImageGenResolution.R_2K,
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            val overrideLatent = submittedGraphs[2].getJSONObject("5").getJSONObject("inputs")
            assertEquals(640, overrideLatent.getInt("width"))
            assertEquals(960, overrideLatent.getInt("height"))

            // 4. 预打标缺失原值时安全回退到 profile.defaultAspectRatio / profile.defaultResolution（4:3 @ 1K = 1152 × 896）
            val fallbackConfig = baseConfig.copy(
                comfyUi = baseComfyProfile.copy(
                    txt2img = preTaggedNoOriginal,
                    followWorkflowSize = true,
                ),
            )
            ComfyUiGenerationPipeline.generate(
                config = fallbackConfig,
                request = ImageGenRequest(
                    prompt = "missing native fallback",
                    aspectRatio = ImageGenAspectRatio.RATIO_16_9,
                    resolution = ImageGenResolution.R_4K,
                ),
                httpClient = testClient(),
                pollIntervalMs = 50L,
                wsHandshakeTimeoutMs = 500L,
            )
            val (fallbackW, fallbackH) = ComfyUiWorkflow.resolveDimensions(
                ImageGenAspectRatio.RATIO_4_3,
                ImageGenResolution.R_1K,
            )
            val fallbackLatent = submittedGraphs[3].getJSONObject("5").getJSONObject("inputs")
            assertEquals(fallbackW, fallbackLatent.getInt("width"))
            assertEquals(fallbackH, fallbackLatent.getInt("height"))
        } finally {
            server.shutdown()
        }
    }
}
