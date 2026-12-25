package io.github.qilaiwing.eta.ui.state

import android.content.Context
import io.github.qilaiwing.eta.agent.roleplay.CharacterCardCodec
import io.github.qilaiwing.eta.agent.roleplay.RoleplayBinding
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.config.Prefs
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.db.EtaDatabase
import io.github.qilaiwing.eta.data.model.Project
import io.github.qilaiwing.eta.data.repository.ProviderRepository
import io.github.qilaiwing.eta.ui.model.AgentChatHomeUiState
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS")
class AgentAppStateNewConversationContextTest {
    private lateinit var context: Context
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
        SettingsDataStore.init(context)
        ProviderRepository.init(context)
    }

    @After
    fun tearDown() {
        Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
        scope.cancel()
        awaitCondition { job.isCompleted }
        EtaDatabase.closeForTests()
    }

    @Test
    fun sidebarNewChatInheritsProjectFromSelectedProjectConversation() {
        val state = createState(
            selectedConversationId = "conv-project",
            projectIds = mapOf("conv-project" to "proj-1"),
        )

        assertEquals("proj-1", state.currentConversationProject?.id)
        state.createConversationInContext()

        assertNull(state.conversationPaneState.selectedConversationId)
        assertEquals("proj-1", state.currentConversationProject?.id)
        assertEquals("proj-1", state.conversationPaneState.activeProjectId)
    }

    @Test
    fun sidebarNewChatHasNoProjectForUnprojectedConversationOrBlankDraft() {
        val state = createState(
            selectedConversationId = "conv-plain",
            projectIds = mapOf("conv-project" to "proj-1"),
        )

        assertNull(state.currentConversationProject)
        state.createConversationInContext()

        assertNull(state.currentConversationProject)
        assertNull(state.conversationPaneState.activeProjectId)

        val blankDraft = createState(
            selectedConversationId = null,
            projectIds = mapOf("conv-project" to "proj-1"),
        )
        assertNull(blankDraft.currentConversationProject)
        blankDraft.createConversationInContext()
        assertNull(blankDraft.currentConversationProject)
        assertNull(blankDraft.conversationPaneState.activeProjectId)
    }

    @Test
    fun sidebarNewChatKeepsProjectWhileInProjectDraftAndClearsAfterLeaving() {
        val state = createState(
            selectedConversationId = "conv-project",
            projectIds = mapOf("conv-project" to "proj-1"),
        )

        state.createConversationInContext()
        assertEquals("proj-1", state.currentConversationProject?.id)

        // 连续从项目草稿新建仍留在同一项目上下文。
        state.createConversationInContext()
        assertEquals("proj-1", state.currentConversationProject?.id)
        assertEquals("proj-1", state.conversationPaneState.activeProjectId)

        state.selectConversation("conv-plain")
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS)
        state.createConversationInContext()

        assertNull(state.currentConversationProject)
        assertNull(state.conversationPaneState.activeProjectId)
    }

    @Test
    fun roleplayConversationStartDoesNotInheritActiveProjectDraft() {
        val state = createState(
            selectedConversationId = "conv-project",
            projectIds = mapOf("conv-project" to "proj-1"),
        )
        state.createConversationInContext()
        assertEquals("proj-1", state.currentConversationProject?.id)

        val binding = RoleplayBinding(
            characterId = "char-1",
            cardSnapshotJson = CharacterCardCodec.encodeJson(CharacterCardCodec.create("角色")),
            characterName = "角色",
            userName = "用户",
            userDescription = "",
        )
        state.startCharacterConversation(binding, "你好")

        assertNotNull(state.conversationPaneState.selectedConversationId)
        assertNull(state.currentConversationProject)
        assertNull(state.conversationPaneState.activeProjectId)
    }

    private fun createState(
        selectedConversationId: String?,
        projectIds: Map<String, String> = emptyMap(),
    ): AgentAppState {
        fun conversation(): AgentChatHomeUiState = AgentChatHomeUiState(
            messages = emptyList(),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
            isConversationLoaded = true,
        )
        val conversations = mapOf(
            "conv-project" to conversation(),
            "conv-plain" to conversation(),
        )
        val snapshot = AgentConversationStore.Snapshot(
            selectedConversationId = selectedConversationId,
            conversationsById = conversations,
            titles = mapOf(
                "conv-project" to "项目会话",
                "conv-plain" to "普通会话",
            ),
            updatedAt = mapOf(
                "conv-project" to 2L,
                "conv-plain" to 1L,
            ),
            projectIds = projectIds,
            projects = listOf(Project(id = "proj-1", name = "Eta", updatedAt = 10L)),
        )
        return AgentAppState(
            context = context,
            scope = scope,
            initialConversations = snapshot,
        )
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition() && System.nanoTime() < deadline) {
            ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
            Thread.sleep(1)
        }
        assertTrue("条件未在限定时间内满足", condition())
    }
}
