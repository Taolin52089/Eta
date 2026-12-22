package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaFavoritesToolExecutorTest {

    private class FakeFavoritesDataSource(
        var account: MangaAccount? = MangaAccount(uid = "1001", username = "Sensei"),
    ) : MangaDataSource {
        var setFavoriteCalls = 0
        var deleteFolderCalls = 0
        var createFolderCalls = 0
        var moveFolderCalls = 0
        var checkinCalls = 0

        override suspend fun search(
            query: String,
            order: MangaSearchOrder,
            page: Int,
            scope: MangaSearchScope,
        ): MangaSearchPage = MangaSearchPage(query = query)

        override suspend fun browse(
            category: MangaBrowseCategory,
            timeRange: MangaTimeRange,
            order: MangaSearchOrder,
            page: Int,
        ): MangaSearchPage = MangaSearchPage(query = "")

        override suspend fun fetchAlbum(albumId: String): MangaAlbumDetail =
            MangaAlbumDetail(albumId = albumId, title = "Title $albumId")

        override suspend fun fetchChapter(chapterId: String, albumIdHint: String): MangaChapterDetail =
            MangaChapterDetail(chapterId = chapterId, albumId = albumIdHint, title = "Ch1", images = emptyList())

        override suspend fun testConnectivity(): MangaConnectivityResult = MangaConnectivityResult(ok = true)

        override fun currentAccount(): MangaAccount? = account

        override suspend fun fetchFavorites(
            page: Int,
            folderId: String,
            order: MangaFavoriteOrder,
        ): MangaFavoritesPage {
            if (account == null || account!!.expired) {
                throw MangaException(MangaErrorCode.AUTH_REQUIRED, "请先登录")
            }
            return MangaFavoritesPage(
                folderId = folderId,
                folderName = if (folderId == "10") "精选" else "",
                order = order.wireValue,
                page = page,
                total = 2,
                folders = listOf(MangaFolderBrief("10", "精选", 2)),
                items = listOf(
                    MangaSearchItem("1494553", "测试收藏 https://evil.test/pic.jpg", "画师", "同人", "2026-01-01"),
                ),
            )
        }

        override suspend fun setFavorite(albumId: String, desiredAdded: Boolean): MangaFavoriteMutationResult {
            setFavoriteCalls += 1
            if (account == null || account!!.expired) {
                throw MangaException(MangaErrorCode.AUTH_REQUIRED, "请先登录")
            }
            return MangaFavoriteMutationResult(
                albumId = albumId,
                desiredAdded = desiredAdded,
                appliedType = if (desiredAdded) "add" else "remove",
                alreadyInTargetState = false,
                message = "已加入收藏",
            )
        }

        override suspend fun createFavoriteFolder(folderName: String): MangaFolderMutationResult {
            createFolderCalls += 1
            return MangaFolderMutationResult(action = "create", folderName = folderName, message = "已新建收藏夹")
        }

        override suspend fun moveFavoriteToFolder(albumId: String, folderId: String): MangaFolderMutationResult {
            moveFolderCalls += 1
            return MangaFolderMutationResult(action = "move", folderId = folderId, albumId = albumId, message = "已移入收藏夹")
        }

        override suspend fun deleteFavoriteFolder(folderId: String): MangaFolderMutationResult {
            deleteFolderCalls += 1
            return MangaFolderMutationResult(action = "delete", folderId = folderId, message = "已删除收藏夹")
        }

        override suspend fun dailyCheckin(): MangaCheckinResult {
            checkinCalls += 1
            if (account == null || account!!.expired) {
                throw MangaException(MangaErrorCode.AUTH_REQUIRED, "请先登录")
            }
            return MangaCheckinResult(alreadyCheckedIn = false, message = "签到成功 +10 金币", dailyId = "20261202")
        }
    }

    private fun toolCall(args: JSONObject): AgentModelClient.ToolCall =
        AgentModelClient.ToolCall("call-test", MangaToolCatalog.TOOL_NAME, args.toString())

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(ctx)
        MangaConfigStore.update(ctx) { it.copy(enabled = true) }
    }

    @After
    fun tearDown() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @Test
    fun schemaIncludesFavoritesAndCheckinAndForbidsLoginOrCredentialParams() {
        val arr = JSONArray()
        MangaToolCatalog.appendTo(arr)
        assertEquals(1, arr.length())

        val fn = arr.getJSONObject(0).getJSONObject("function")
        val params = fn.getJSONObject("parameters")
        val props = params.getJSONObject("properties")

        val actionEnum = props.getJSONObject("action").getJSONArray("enum")
        val actions = (0 until actionEnum.length()).map { actionEnum.getString(it) }.toSet()
        assertTrue(actions.containsAll(setOf("favorites", "favorite", "favorite_folder", "checkin")))
        assertFalse(actions.contains("login"))
        assertFalse(actions.contains("logout"))

        val propKeys = props.keys().asSequence().map { it.lowercase() }.toSet()
        for (forbidden in listOf("username", "password", "cookie", "avs", "token", "login")) {
            assertFalse("Schema must never declare $forbidden", propKeys.contains(forbidden))
        }
    }

    @Test
    fun executorRejectsLoginActionAndCredentialKeysWithoutEchoingSecrets() {
        val ctx = RuntimeEnvironment.getApplication()
        val fake = FakeFavoritesDataSource()
        val executor = MangaToolExecutor(
            context = ctx,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
        )

        val loginRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "login")
                    .put("username", "secret_user_abc")
                    .put("password", "super_secret_pw_999"),
            ),
        )
        assertTrue(loginRes.images.isEmpty())
        val loginJson = JSONObject(loginRes.content)
        assertFalse(loginJson.getBoolean("ok"))
        assertEquals("INVALID_ARGUMENT", loginJson.getString("code"))
        assertFalse(loginRes.content.contains("super_secret_pw_999"))
        assertFalse(loginRes.command.orEmpty().contains("super_secret_pw_999"))

        val cookieInjectRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorites")
                    .put("cookie", "AVS=hijack_token_777"),
            ),
        )
        val cookieJson = JSONObject(cookieInjectRes.content)
        assertFalse(cookieJson.getBoolean("ok"))
        assertEquals("INVALID_ARGUMENT", cookieJson.getString("code"))
        assertFalse(cookieInjectRes.content.contains("hijack_token_777"))
        assertFalse(cookieInjectRes.command.orEmpty().contains("hijack_token_777"))
    }

    @Test
    fun destructiveActionsNeverMutateServerFromLlmAndReturnConfirmRequiredCard() {
        val ctx = RuntimeEnvironment.getApplication()
        val fake = FakeFavoritesDataSource()
        val executor = MangaToolExecutor(
            context = ctx,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
        )

        val removeRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite")
                    .put("album_id", "1494553")
                    .put("favorite_action", "remove"),
            ),
        )
        assertEquals(0, fake.setFavoriteCalls)
        assertTrue(removeRes.images.isEmpty())
        val removeJson = JSONObject(removeRes.content)
        assertEquals("CONFIRM_REQUIRED", removeJson.getString("code"))
        assertTrue(removeJson.getBoolean("confirm_required"))
        assertFalse(removeJson.getBoolean("executed"))
        val removePayload = MangaActivityPayload.decode(removeRes.command)
        assertNotNull(removePayload)
        assertTrue(removePayload!!.confirmRequired)
        assertEquals("remove", removePayload.favoriteAction?.action)
        assertEquals("1494553", removePayload.favoriteAction?.albumId)
        assertEquals("1001", removePayload.favoriteAction?.accountUid)

        val delRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "delete")
                    .put("folder_id", "10")
                    .put("folder_name", "精选"),
            ),
        )
        assertEquals(0, fake.deleteFolderCalls)
        assertTrue(delRes.images.isEmpty())
        val delJson = JSONObject(delRes.content)
        assertEquals("CONFIRM_REQUIRED", delJson.getString("code"))
        assertTrue(delJson.getBoolean("confirm_required"))
        val delPayload = MangaActivityPayload.decode(delRes.command)
        assertNotNull(delPayload)
        assertTrue(delPayload!!.confirmRequired)
        assertEquals("delete", delPayload.favoriteAction?.action)
        assertEquals("10", delPayload.favoriteAction?.folderId)
        assertEquals("1001", delPayload.favoriteAction?.accountUid)
    }

    @Test
    fun unauthenticatedCallsReturnLoginRequiredPayload() {
        val ctx = RuntimeEnvironment.getApplication()
        val fake = FakeFavoritesDataSource(account = null)
        val executor = MangaToolExecutor(
            context = ctx,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
        )

        val res = executor.execute(toolCall(JSONObject().put("action", "favorites")))
        assertTrue(res.images.isEmpty())
        val json = JSONObject(res.content)
        assertEquals("AUTH_REQUIRED", json.getString("code"))
        assertTrue(json.getBoolean("login_required"))
        val payload = MangaActivityPayload.decode(res.command)
        assertNotNull(payload)
        assertTrue(payload!!.loginRequired)
    }

    @Test
    fun favoritesAddFolderAndCheckinRespectBudgetsAndSanitizeUrls() {
        val ctx = RuntimeEnvironment.getApplication()
        val fake = FakeFavoritesDataSource()
        val executor = MangaToolExecutor(
            context = ctx,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
        )

        val favRes = executor.execute(toolCall(JSONObject().put("action", "favorites")))
        assertTrue(favRes.images.isEmpty())
        assertTrue(favRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertTrue(favRes.command!!.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES)
        assertFalse(favRes.content.contains("https://evil.test"))

        val addRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite")
                    .put("album_id", "1494553")
                    .put("favorite_action", "add"),
            ),
        )
        assertEquals(1, fake.setFavoriteCalls)
        assertTrue(JSONObject(addRes.content).getBoolean("ok"))

        val createRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "create")
                    .put("folder_name", "收藏夹A"),
            ),
        )
        assertEquals(1, fake.createFolderCalls)
        assertTrue(JSONObject(createRes.content).getBoolean("ok"))

        val moveRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "move")
                    .put("album_id", "1494553")
                    .put("folder_id", "10"),
            ),
        )
        assertEquals(1, fake.moveFolderCalls)
        assertTrue(JSONObject(moveRes.content).getBoolean("ok"))

        val chkRes = executor.execute(toolCall(JSONObject().put("action", "checkin")))
        assertEquals(1, fake.checkinCalls)
        val chkPayload = MangaActivityPayload.decode(chkRes.command)
        assertNotNull(chkPayload?.checkin)
        assertFalse(chkPayload!!.checkin!!.alreadyCheckedIn)
    }

    @Test
    fun deleteFolderConfirmCardUsesAuthoritativeServerNameAndRejectsNonExistentId() {
        val ctx = RuntimeEnvironment.getApplication()
        val fake = FakeFavoritesDataSource()
        val executor = MangaToolExecutor(
            context = ctx,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
        )

        // 1. 传入合法 folder_id="10"，但 LLM 编造了假名：确认卡必须以服务端权威名称「精选」为准
        val spoofedRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "delete")
                    .put("folder_id", "10")
                    .put("folder_name", "LLM幻觉假名字"),
            ),
        )
        assertEquals(0, fake.deleteFolderCalls)
        val spoofedJson = JSONObject(spoofedRes.content)
        assertEquals("CONFIRM_REQUIRED", spoofedJson.getString("code"))
        assertEquals("精选", spoofedJson.getString("folder_name"))
        assertFalse(spoofedRes.content.contains("LLM幻觉假名字"))
        val spoofedPayload = MangaActivityPayload.decode(spoofedRes.command)
        assertNotNull(spoofedPayload)
        assertTrue(spoofedPayload!!.confirmRequired)
        assertEquals("精选", spoofedPayload.favoriteAction?.folderName)
        assertTrue(spoofedPayload.favoriteAction?.message.orEmpty().contains("精选"))
        assertFalse(spoofedPayload.favoriteAction?.message.orEmpty().contains("LLM幻觉假名字"))

        // 2. 传入服务端不存在的 folder_id="999"：直接返回 NOT_FOUND，绝不生成确认卡
        val missingRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "delete")
                    .put("folder_id", "999")
                    .put("folder_name", "不存在的夹"),
            ),
        )
        assertEquals(0, fake.deleteFolderCalls)
        val missingJson = JSONObject(missingRes.content)
        assertFalse(missingJson.getBoolean("ok"))
        assertEquals("NOT_FOUND", missingJson.getString("code"))
        val missingPayload = MangaActivityPayload.decode(missingRes.command)
        assertNotNull(missingPayload)
        assertFalse(missingPayload!!.confirmRequired)
    }

    @Test
    fun malformedNumericIdsReturnInvalidArgumentInsteadOfSilentDigitExtraction() {
        val ctx = RuntimeEnvironment.getApplication()
        val fake = FakeFavoritesDataSource()
        val executor = MangaToolExecutor(
            context = ctx,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
        )

        val badAlbumRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite")
                    .put("album_id", "12x34")
                    .put("favorite_action", "add"),
            ),
        )
        assertEquals(0, fake.setFavoriteCalls)
        assertEquals("INVALID_ARGUMENT", JSONObject(badAlbumRes.content).getString("code"))

        val badFolderListRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorites")
                    .put("folder_id", "folder_2"),
            ),
        )
        assertEquals("INVALID_ARGUMENT", JSONObject(badFolderListRes.content).getString("code"))

        val badFolderDelRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "delete")
                    .put("folder_id", "folder_2"),
            ),
        )
        assertEquals(0, fake.deleteFolderCalls)
        assertEquals("INVALID_ARGUMENT", JSONObject(badFolderDelRes.content).getString("code"))

        val badMoveRes = executor.execute(
            toolCall(
                JSONObject()
                    .put("action", "favorite_folder")
                    .put("folder_action", "move")
                    .put("album_id", "12x34")
                    .put("folder_id", "folder_2"),
            ),
        )
        assertEquals(0, fake.moveFolderCalls)
        assertEquals("INVALID_ARGUMENT", JSONObject(badMoveRes.content).getString("code"))
    }
}
