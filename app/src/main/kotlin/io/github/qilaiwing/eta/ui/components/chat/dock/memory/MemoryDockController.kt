package io.github.qilaiwing.eta.ui.components.chat.dock.memory

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.memory.AgentMemoryContextBuilder
import io.github.qilaiwing.eta.agent.model.AgentConversationCodec
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.data.db.ConversationMetadata
import io.github.qilaiwing.eta.data.db.EtaDatabase
import io.github.qilaiwing.eta.data.db.openTextStream
import io.github.qilaiwing.eta.data.repository.AgentMemoryException
import io.github.qilaiwing.eta.data.repository.AgentMemoryMutation
import io.github.qilaiwing.eta.data.repository.AgentMemoryRepository
import io.github.qilaiwing.eta.data.repository.AgentMemorySnapshot
import io.github.qilaiwing.eta.data.repository.AgentMemoryStore
import io.github.qilaiwing.eta.data.repository.AgentMemoryWriteResult
import io.github.qilaiwing.eta.data.repository.RuntimeConfigRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 记忆面板的状态与写入控制器。
 *
 * 读写都落到真实的 MEMORY.md（[AgentMemoryRepository]），因此面板里的增删改
 * 与 Agent 的 memory_get / 核心记忆注入读取的是同一份文件。会话摘要和
 * memory_write 证据只来自传入的当前会话 history，切换会话时由新的控制器重建。
 */
@Stable
internal class MemoryDockController(
    private val appContext: Context,
    initialConversation: MemoryDockConversation,
) {
    private var conversation = initialConversation
    private val provenanceStore = MemoryDockProvenanceStore(
        File(appContext.applicationContext.filesDir, MemoryDockProvenanceStore.DIRECTORY_NAME),
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var sessionJob: Job? = null
    private var loadGeneration = 0
    private var sessionGeneration = 0
    private var writeGeneration = 0
    private var provenance = MemoryDockProvenanceIndex.Empty
    private var sessionScan = MemoryDockSessionScan()
    private var sessionHistory: List<AgentModelClient.ConversationMessage> =
        initialConversation.history
    private var contextWindow: Int? = initialConversation.contextWindow
    private var conversationTitle: String = initialConversation.title
    private var conversationUpdatedAt: Long? = null
    private var editorSession = 0L

    var uiState by mutableStateOf(MemoryDockUiState())
        private set

    fun refresh() {
        if (uiState.isSaving) return
        val generation = ++loadGeneration
        val writeGen = writeGeneration
        sessionGeneration++
        val sessionGen = sessionGeneration
        sessionJob?.cancel()
        uiState = uiState.copy(isLoading = true, loadErrorRes = null)
        loadJob = scope.launch {
            runCatching { loadData() }.fold(
                onSuccess = { loaded ->
                    if (generation != loadGeneration) return@fold
                    if (writeGeneration != writeGen) {
                        uiState = uiState.copy(isLoading = false)
                        return@fold
                    }
                    contextWindow = loaded.contextWindow
                    if (sessionGen == sessionGeneration) {
                        conversationTitle = loaded.title
                        conversationUpdatedAt = loaded.updatedAt
                        sessionScan = loaded.scan
                        sessionHistory = loaded.history
                    }
                    provenance = loaded.provenance
                    val editor = editorAfterDocument(loaded.document)
                    uiState = uiState.copy(
                        isLoading = false,
                        isSaving = false,
                        enabled = loaded.enabled,
                        snapshot = loaded.snapshot,
                        document = loaded.document,
                        context = loaded.context,
                        session = buildSession(loaded.context, sessionScan),
                        sources = buildSources(loaded.document, loaded.provenance, sessionScan),
                        editor = editor,
                        deletingKey = uiState.deletingKey?.takeIf { key ->
                            loaded.document.entries.any { it.contentKey == key }
                        },
                        loadErrorRes = null,
                    )
                },
                onFailure = { failure ->
                    if (generation != loadGeneration) return@fold
                    if (writeGeneration != writeGen) {
                        uiState = uiState.copy(isLoading = false)
                        return@fold
                    }
                    if (uiState.document != null) {
                        uiState = uiState.copy(
                            isLoading = false,
                            isSaving = false,
                            notice = MemoryDockNotice(
                                messageRes = R.string.dock_memory_refresh_failed,
                                tone = MemoryDockNoticeTone.Warning,
                            ),
                        )
                    } else {
                        uiState = uiState.copy(
                            isLoading = false,
                            isSaving = false,
                            loadErrorRes = loadErrorRes(failure),
                            editor = null,
                            deletingKey = null,
                        )
                    }
                },
            )
        }
    }

    fun updateConversation(next: MemoryDockConversation) {
        if (next.id != conversation.id) return
        conversation = next
        conversationTitle = next.title.ifBlank { conversationTitle }
        contextWindow = next.contextWindow ?: contextWindow
        if (next.history.isNotEmpty()) sessionHistory = next.history
        if (uiState.document == null) return
        val generation = ++sessionGeneration
        sessionJob?.cancel()
        sessionJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val metadata = lookupConversation(next.id)
                val title = next.title.ifBlank { metadata?.title.orEmpty() }.ifBlank { conversationTitle }
                val history = next.history.ifEmpty { sessionHistory }
                val scan = MemoryDockSessionEvidence.scan(history)
                Triple(title, metadata?.updatedAt, scan)
            }
            if (generation != sessionGeneration) return@launch
            if (conversation.id != next.id) return@launch
            conversationTitle = loaded.first
            conversationUpdatedAt = loaded.second
            sessionScan = loaded.third
            val document = uiState.document ?: return@launch
            val context = uiState.context ?: return@launch
            uiState = uiState.copy(
                session = buildSession(context, sessionScan),
                sources = buildSources(document, provenance, sessionScan),
            )
        }
    }

    fun updateQuery(query: String) {
        uiState = uiState.copy(query = query)
    }

    fun toggleExpanded(contentKey: String) {
        val next = if (contentKey in uiState.expandedKeys) {
            uiState.expandedKeys - contentKey
        } else {
            uiState.expandedKeys + contentKey
        }
        uiState = uiState.copy(expandedKeys = next)
    }

    fun toggleSessionExpanded() {
        uiState = uiState.copy(sessionExpanded = !uiState.sessionExpanded)
    }

    fun startAdd(sectionTitle: String?, pinToCore: Boolean) {
        if (uiState.isSaving) return
        uiState = uiState.copy(
            editor = MemoryDockEditorState(
                sessionId = ++editorSession,
                mode = MemoryDockEditorMode.Add,
                text = "",
                initialText = "",
                pinToCore = pinToCore || sectionTitle == MemoryDockDocument.CORE_TITLE,
                targetSectionTitle = sectionTitle,
                originalContentKey = null,
                originalSectionTitle = null,
            ),
            deletingKey = null,
            notice = null,
        )
    }

    fun startEdit(entry: MemoryDockEntry) {
        if (uiState.isSaving) return
        uiState = uiState.copy(
            editor = MemoryDockEditorState(
                sessionId = ++editorSession,
                mode = MemoryDockEditorMode.Edit,
                text = entry.editText,
                initialText = entry.editText,
                pinToCore = entry.isCore,
                targetSectionTitle = null,
                originalContentKey = entry.contentKey,
                originalSectionTitle = entry.sectionTitle,
                originalKind = entry.kind,
                originalPrefix = entry.prefix,
            ),
            deletingKey = null,
            notice = null,
        )
    }

    fun updateEditorText(text: String) {
        uiState = uiState.copy(editor = uiState.editor?.copy(text = text, errorRes = null))
    }

    fun setEditorPin(pin: Boolean) {
        uiState = uiState.copy(editor = uiState.editor?.copy(pinToCore = pin, errorRes = null))
    }

    fun cancelEditor() {
        if (uiState.isSaving) return
        uiState = uiState.copy(editor = null)
    }

    fun saveEditor() {
        val editor = uiState.editor ?: return
        if (uiState.isSaving) return
        val text = editor.text.trim()
        if (text.isBlank()) {
            uiState = uiState.copy(editor = editor.copy(errorRes = R.string.dock_memory_editor_empty))
            return
        }
        if (!editor.isAdd && text == editor.initialText.trim()) {
            uiState = uiState.copy(editor = null)
            return
        }
        val block = buildBlock(editor, text)
        writeGeneration++
        uiState = uiState.copy(isSaving = true, notice = null)
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { save(editor, block) }) {
                is SaveResult.Success -> onSaveSuccess(result)
                is SaveResult.Conflict -> onSaveConflict(result)
                is SaveResult.Failure -> onSaveFailure(result)
            }
        }
    }

    fun requestDelete(contentKey: String) {
        if (uiState.isSaving) return
        uiState = uiState.copy(deletingKey = contentKey, notice = null)
    }

    fun cancelDelete() {
        uiState = uiState.copy(deletingKey = null)
    }

    fun confirmDelete() {
        val contentKey = uiState.deletingKey ?: return
        if (uiState.isSaving) return
        writeGeneration++
        uiState = uiState.copy(isSaving = true, notice = null)
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { delete(contentKey) }) {
                is WriteResult.Success -> onWriteSuccess(
                    result = result,
                    notice = MemoryDockNotice(R.string.dock_memory_deleted, MemoryDockNoticeTone.Success),
                )
                is WriteResult.Conflict -> onWriteConflict(result)
                WriteResult.Missing -> {
                    writeGeneration++
                    uiState = uiState.copy(
                        isSaving = false,
                        deletingKey = null,
                        notice = MemoryDockNotice(
                            messageRes = R.string.dock_memory_item_missing,
                            tone = MemoryDockNoticeTone.Warning,
                        ),
                    )
                    refresh()
                }
                is WriteResult.Failure -> {
                    writeGeneration++
                    uiState = uiState.copy(
                        isSaving = false,
                        notice = MemoryDockNotice(result.noticeRes, MemoryDockNoticeTone.Error),
                    )
                }
            }
        }
    }

    fun togglePin(entry: MemoryDockEntry) {
        if (uiState.isSaving) return
        writeGeneration++
        uiState = uiState.copy(isSaving = true, notice = null)
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { togglePinInternal(entry) }) {
                is WriteResult.Success -> onWriteSuccess(
                    result = result,
                    notice = if (result.pinned) {
                        MemoryDockNotice(R.string.dock_memory_pinned_notice, MemoryDockNoticeTone.Success)
                    } else {
                        MemoryDockNotice(R.string.dock_memory_unpinned_notice, MemoryDockNoticeTone.Info)
                    },
                )
                is WriteResult.Conflict -> onWriteConflict(result)
                WriteResult.Missing -> {
                    writeGeneration++
                    uiState = uiState.copy(
                        isSaving = false,
                        notice = MemoryDockNotice(
                            messageRes = R.string.dock_memory_item_missing,
                            tone = MemoryDockNoticeTone.Warning,
                        ),
                    )
                    refresh()
                }
                is WriteResult.Failure -> {
                    writeGeneration++
                    uiState = uiState.copy(
                        isSaving = false,
                        notice = MemoryDockNotice(result.noticeRes, MemoryDockNoticeTone.Error),
                    )
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (uiState.isSaving || uiState.enabled == enabled) return
        uiState = uiState.copy(isSaving = true, notice = null)
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { AgentMemoryRepository.setEnabled(enabled) }
            }.fold(
                onSuccess = {
                    uiState = uiState.copy(isSaving = false, enabled = enabled)
                },
                onFailure = {
                    uiState = uiState.copy(
                        isSaving = false,
                        notice = MemoryDockNotice(
                            messageRes = R.string.dock_memory_enable_failed,
                            tone = MemoryDockNoticeTone.Error,
                        ),
                    )
                },
            )
        }
    }

    fun dismissNotice() {
        uiState = uiState.copy(notice = null)
    }

    fun close() {
        scope.cancel()
    }

    private fun onSaveSuccess(result: SaveResult.Success) {
        writeGeneration++
        provenance = result.provenance
        val notice = when {
            result.itemMissing -> MemoryDockNotice(
                messageRes = R.string.dock_memory_item_missing_saved,
                tone = MemoryDockNoticeTone.Warning,
            )
            !uiState.enabled -> MemoryDockNotice(
                messageRes = R.string.dock_memory_saved_disabled,
                tone = MemoryDockNoticeTone.Info,
            )
            else -> MemoryDockNotice(
                messageRes = R.string.dock_memory_saved,
                tone = MemoryDockNoticeTone.Success,
            )
        }
        uiState = uiState.copy(
            isSaving = false,
            snapshot = result.snapshot,
            document = result.document,
            context = result.context,
            session = buildSession(result.context, sessionScan),
            sources = buildSources(result.document, result.provenance, sessionScan),
            editor = null,
            deletingKey = null,
            notice = notice,
            loadErrorRes = null,
        )
    }

    private fun onSaveConflict(result: SaveResult.Conflict) {
        writeGeneration++
        val editor = uiState.editor?.copy(isStale = true)
        uiState = uiState.copy(
            isSaving = false,
            snapshot = result.snapshot,
            document = result.document,
            context = result.context,
            session = buildSession(result.context, sessionScan),
            sources = buildSources(result.document, provenance, sessionScan),
            editor = editor,
            notice = MemoryDockNotice(
                messageRes = R.string.dock_memory_conflict,
                tone = MemoryDockNoticeTone.Warning,
                actionRes = R.string.dock_memory_conflict_reload,
                action = MemoryDockNoticeAction.Reload,
            ),
            loadErrorRes = null,
        )
    }

    private fun onSaveFailure(result: SaveResult.Failure) {
        writeGeneration++
        val editor = uiState.editor
        if (result.editorError != null && editor != null) {
            uiState = uiState.copy(
                isSaving = false,
                editor = editor.copy(errorRes = result.editorError),
            )
        } else {
            uiState = uiState.copy(
                isSaving = false,
                notice = MemoryDockNotice(
                    messageRes = result.noticeRes ?: R.string.dock_memory_write_failed,
                    tone = MemoryDockNoticeTone.Error,
                ),
            )
        }
        if (uiState.document == null) {
            refresh()
        }
    }

    private fun onWriteSuccess(result: WriteResult.Success, notice: MemoryDockNotice) {
        writeGeneration++
        provenance = result.provenance
        uiState = uiState.copy(
            isSaving = false,
            snapshot = result.snapshot,
            document = result.document,
            context = result.context,
            session = buildSession(result.context, sessionScan),
            sources = buildSources(result.document, result.provenance, sessionScan),
            editor = editorAfterDocument(result.document),
            deletingKey = null,
            notice = notice,
            loadErrorRes = null,
        )
    }

    private fun onWriteConflict(result: WriteResult.Conflict) {
        writeGeneration++
        uiState = uiState.copy(
            isSaving = false,
            snapshot = result.snapshot,
            document = result.document,
            context = result.context,
            session = buildSession(result.context, sessionScan),
            sources = buildSources(result.document, provenance, sessionScan),
            editor = editorAfterDocument(result.document),
            deletingKey = uiState.deletingKey?.takeIf { key ->
                result.document.entries.any { it.contentKey == key }
            },
            notice = MemoryDockNotice(
                messageRes = R.string.dock_memory_conflict,
                tone = MemoryDockNoticeTone.Warning,
                actionRes = R.string.dock_memory_conflict_reload,
                action = MemoryDockNoticeAction.Reload,
            ),
            loadErrorRes = null,
        )
    }

    private fun editorAfterDocument(document: MemoryDockDocument): MemoryDockEditorState? =
        uiState.editor?.let { current ->
            if (current.isAdd) {
                current
            } else {
                current.copy(
                    isStale = document.entries.none { it.contentKey == current.originalContentKey },
                )
            }
        }

    private fun buildSession(
        context: MemoryDockInjection,
        scan: MemoryDockSessionScan,
    ): MemoryDockSessionSummary = MemoryDockSessionSummary(
        conversationId = conversation.id,
        title = conversationTitle,
        updatedAtMillis = conversationUpdatedAt,
        messageCount = scan.messageCount,
        userTurns = scan.userTurns,
        toolCalls = scan.toolCalls,
        compactionSummary = scan.compactionSummary,
        compactionCoveredTurns = scan.compactionCoveredTurns,
        writes = scan.writes,
        coreContent = context.coreContent,
        coreTruncated = context.coreTruncated,
        coreBudgetChars = context.coreBudgetChars,
        revision = context.revision,
        byteSize = context.byteSize,
        lineCount = context.lineCount,
        hasHistory = sessionHistory.isNotEmpty(),
    )

    private fun buildSources(
        document: MemoryDockDocument,
        provenance: MemoryDockProvenanceIndex,
        scan: MemoryDockSessionScan,
    ): Map<String, MemoryDockSource> {
        val sessionByKey = scan.successfulWrites
            .flatMap { write -> write.contentKeys.map { key -> key to write } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, writes) -> writes.maxByOrNull { it.turn } ?: writes.last() }
        return buildMap {
            document.entries.forEach { entry ->
                val record = entry.evidenceKeys.firstNotNullOfOrNull { provenance.records[it] }
                val session = entry.evidenceKeys.firstNotNullOfOrNull { sessionByKey[it] }
                val source = when {
                    record != null -> record.toSource(
                        currentConversationId = conversation.id,
                        currentConversationTitle = conversationTitle,
                        sessionTurn = session?.turn,
                    )
                    session != null -> MemoryDockSource(
                        kind = MemoryDockSourceKind.Agent,
                        operation = session.operation,
                        recordedAtMillis = null,
                        conversationId = conversation.id,
                        conversationTitle = conversationTitle,
                        turn = session.turn,
                        isCurrentConversation = true,
                    )
                    else -> null
                }
                if (source != null) put(entry.contentKey, source)
            }
        }
    }

    private fun MemoryDockProvenanceRecord.toSource(
        currentConversationId: String?,
        currentConversationTitle: String,
        sessionTurn: Int?,
    ): MemoryDockSource {
        val isCurrent = conversationId != null && conversationId == currentConversationId
        return MemoryDockSource(
            kind = source,
            operation = operation,
            recordedAtMillis = recordedAtMillis,
            conversationId = conversationId,
            conversationTitle = if (isCurrent) currentConversationTitle else conversationTitle,
            turn = if (source == MemoryDockSourceKind.Agent && isCurrent) sessionTurn else null,
            isCurrentConversation = isCurrent,
        )
    }

    private fun buildBlock(editor: MemoryDockEditorState, text: String): String {
        if (editor.isAdd) {
            return when {
                text.startsWith("#") -> text
                BULLET_START.containsMatchIn(text) -> text
                else -> "- $text"
            }
        }
        return when (editor.originalKind) {
            MemoryDockEntryKind.Bullet -> {
                if (BULLET_START.containsMatchIn(text)) text else editor.originalPrefix.orEmpty() + text
            }
            MemoryDockEntryKind.Subheading -> {
                if (text.startsWith("#")) text else editor.originalPrefix.orEmpty() + text
            }
            MemoryDockEntryKind.Paragraph, null -> text
        }
    }

    private fun save(editor: MemoryDockEditorState, block: String): SaveResult {
        return try {
            val snapshot = AgentMemoryRepository.snapshot()
        val document = MemoryDockDocumentParser.parse(snapshot.content)
        val blockEntries = MemoryDockDocumentParser.fragmentEntries(block)
        if (blockEntries.isEmpty()) {
            return SaveResult.Failure(editorError = R.string.dock_memory_editor_empty)
        }
        val newKeys = blockEntries.map { it.contentKey }.toSet()
        if (newKeys.size != blockEntries.size) {
            return SaveResult.Failure(editorError = R.string.dock_memory_editor_duplicate)
        }
        val oldKey = if (editor.mode == MemoryDockEditorMode.Edit) editor.originalContentKey else null
        val duplicate = document.entries.any { it.contentKey in newKeys && it.contentKey != oldKey }
        if (duplicate) {
            return SaveResult.Failure(editorError = R.string.dock_memory_editor_duplicate)
        }
        val targetSection = editor.targetSectionTitle
        val destination = when {
            editor.isAdd && editor.pinToCore -> MemoryDockDocument.CORE_TITLE
            editor.isAdd && targetSection != null -> targetSection
            editor.isAdd -> MemoryDockDocument.MANUAL_SECTION_TITLE
            else -> editor.originalSectionTitle ?: MemoryDockDocument.MANUAL_SECTION_TITLE
        }
        var itemMissing = false
        val newContent = if (editor.isAdd) {
            MemoryDockDocumentEditor.add(document, destination, block, createSection = true)
        } else {
            val target = document.entries.firstOrNull { it.contentKey == oldKey }
            if (target != null) {
                MemoryDockDocumentEditor.replace(document, target, block)
            } else {
                itemMissing = true
                val fallback = destination.takeIf { title ->
                    document.sections.any { it.title == title }
                } ?: MemoryDockDocument.MANUAL_SECTION_TITLE
                MemoryDockDocumentEditor.add(document, fallback, block, createSection = true)
            }
        }
        if (newContent.toByteArray(Charsets.UTF_8).size > AgentMemoryStore.MAX_FILE_BYTES) {
            return SaveResult.Failure(editorError = R.string.dock_memory_editor_too_large)
        }
        when (val write = writeDocument(newContent, snapshot)) {
            is AgentMemoryWriteResult.Success -> {
                recordManualProvenance(editor, oldKey, newKeys)
                val newDocument = MemoryDockDocumentParser.parse(write.snapshot.content)
                val newProvenance = runCatching { provenanceStore.load() }.getOrDefault(provenance)
                SaveResult.Success(
                    snapshot = write.snapshot,
                    document = newDocument,
                    context = buildContext(write.snapshot, contextWindow),
                    provenance = newProvenance,
                    itemMissing = itemMissing,
                )
            }
            is AgentMemoryWriteResult.Conflict -> SaveResult.Conflict(
                snapshot = write.snapshot,
                document = MemoryDockDocumentParser.parse(write.snapshot.content),
                context = buildContext(write.snapshot, contextWindow),
            )
        }
    } catch (failure: Throwable) {
        SaveResult.Failure(noticeRes = writeErrorRes(failure))
    }
    }

    private fun recordManualProvenance(
        editor: MemoryDockEditorState,
        oldKey: String?,
        newKeys: Set<String>,
    ) {
        if (newKeys.isEmpty()) return
        val now = System.currentTimeMillis()
        val operation = if (editor.isAdd) MemoryDockOperation.Add else MemoryDockOperation.Edit
        runCatching {
            if (!editor.isAdd && oldKey != null && oldKey !in newKeys) {
                newKeys.firstOrNull()?.let { provenanceStore.transferPin(oldKey, it) }
                provenanceStore.forget(oldKey)
            }
            provenanceStore.recordManualBatch(
                contentKeys = newKeys,
                operation = operation,
                conversationId = conversation.id,
                conversationTitle = conversationTitle,
                recordedAtMillis = now,
            )
        }
    }

    private fun delete(contentKey: String): WriteResult {
        return try {
            val snapshot = AgentMemoryRepository.snapshot()
        val document = MemoryDockDocumentParser.parse(snapshot.content)
        val entry = document.entries.firstOrNull { it.contentKey == contentKey }
            ?: return WriteResult.Missing
        val newContent = MemoryDockDocumentEditor.delete(document, entry)
        when (val write = writeDocument(newContent, snapshot)) {
            is AgentMemoryWriteResult.Success -> {
                runCatching { provenanceStore.forget(contentKey) }
                WriteResult.Success(
                    snapshot = write.snapshot,
                    document = MemoryDockDocumentParser.parse(write.snapshot.content),
                    context = buildContext(write.snapshot, contextWindow),
                    provenance = runCatching { provenanceStore.load() }.getOrDefault(provenance),
                )
            }
            is AgentMemoryWriteResult.Conflict -> WriteResult.Conflict(
                snapshot = write.snapshot,
                document = MemoryDockDocumentParser.parse(write.snapshot.content),
                context = buildContext(write.snapshot, contextWindow),
            )
        }
    } catch (failure: Throwable) {
        WriteResult.Failure(writeErrorRes(failure))
    }
    }

    private fun togglePinInternal(entry: MemoryDockEntry): WriteResult {
        return try {
            val snapshot = AgentMemoryRepository.snapshot()
        val document = MemoryDockDocumentParser.parse(snapshot.content)
        val current = document.entries.firstOrNull { it.contentKey == entry.contentKey }
            ?: return WriteResult.Missing
        val currentProvenance = provenanceStore.load()
        val destination = if (current.isCore) {
            val origin = currentProvenance.pinOrigins[current.contentKey]
            if (!origin.isNullOrBlank() && document.sections.any { !it.isCore && it.title == origin }) {
                origin
            } else {
                MemoryDockDocument.OTHER_SECTION_TITLE
            }
        } else {
            MemoryDockDocument.CORE_TITLE
        }
        val newContent = MemoryDockDocumentEditor.move(document, current, destination)
        when (val write = writeDocument(newContent, snapshot)) {
            is AgentMemoryWriteResult.Success -> {
                runCatching {
                    if (current.isCore) {
                        provenanceStore.removePin(current.contentKey)
                    } else {
                        provenanceStore.recordPin(
                            current.contentKey,
                            current.sectionTitle.takeUnless { it == MemoryDockDocument.CORE_TITLE },
                        )
                    }
                }
                WriteResult.Success(
                    snapshot = write.snapshot,
                    document = MemoryDockDocumentParser.parse(write.snapshot.content),
                    context = buildContext(write.snapshot, contextWindow),
                    provenance = runCatching { provenanceStore.load() }.getOrDefault(provenance),
                    pinned = !current.isCore,
                )
            }
            is AgentMemoryWriteResult.Conflict -> WriteResult.Conflict(
                snapshot = write.snapshot,
                document = MemoryDockDocumentParser.parse(write.snapshot.content),
                context = buildContext(write.snapshot, contextWindow),
            )
        }
    } catch (failure: Throwable) {
        WriteResult.Failure(writeErrorRes(failure))
    }
    }

    private fun writeDocument(content: String, snapshot: AgentMemorySnapshot): AgentMemoryWriteResult {
        val normalized = content.trimEnd('\n')
        return if (snapshot.lineCount == 0) {
            AgentMemoryRepository.mutate(AgentMemoryMutation.Append(snapshot.revision, normalized))
        } else {
            AgentMemoryRepository.mutate(
                AgentMemoryMutation.ReplaceRange(
                    revision = snapshot.revision,
                    startLine = 1,
                    endLine = snapshot.lineCount,
                    content = normalized,
                ),
            )
        }
    }

    private suspend fun loadData(): Loaded = withContext(Dispatchers.IO) {
        val snapshot = AgentMemoryRepository.snapshot()
        val enabled = runCatching { AgentMemoryRepository.isEnabled() }.getOrDefault(true)
        val window = conversation.contextWindow
            ?: runCatching { RuntimeConfigRepository.currentRuntimeConfig()?.contextWindow }.getOrNull()
        val metadata = lookupConversation(conversation.id)
        val title = conversation.title.ifBlank { metadata?.title.orEmpty() }.ifBlank { conversationTitle }
        val document = MemoryDockDocumentParser.parse(snapshot.content)
        val context = buildContext(snapshot, window)
        val provenance = provenanceStore.load()
        val history = if (conversation.history.isEmpty()) {
            loadPersistedHistory(conversation.id)
        } else {
            conversation.history
        }
        val scan = MemoryDockSessionEvidence.scan(history)
        Loaded(
            snapshot = snapshot,
            enabled = enabled,
            contextWindow = window,
            document = document,
            context = context,
            provenance = provenance,
            scan = scan,
            title = title,
            updatedAt = metadata?.updatedAt,
            history = history,
        )
    }

    private suspend fun loadPersistedHistory(id: String?): List<AgentModelClient.ConversationMessage> {
        val conversationId = id?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            val dao = EtaDatabase.get(appContext).conversationDao()
            val checkpoint = dao.contextCheckpoint(conversationId) ?: return@runCatching emptyList()
            val journal = checkpoint.journalJson
            val storedHistory = checkpoint.historyJson
            val (field, stored) = when {
                journal.isNotBlank() -> "journal" to journal
                storedHistory.isNotBlank() -> "history" to storedHistory
                else -> return@runCatching emptyList()
            }
            dao.openTextStream(
                "conversation_context_checkpoints",
                conversationId,
                field,
                stored,
            ).use { stream ->
                AgentConversationCodec.decodeTranscript(stream)
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun lookupConversation(id: String?): ConversationMetadata? {
        val conversationId = id?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            EtaDatabase.get(appContext).conversationDao().conversation(conversationId)
        }.getOrNull()
    }

    private fun buildContext(snapshot: AgentMemorySnapshot, window: Int?): MemoryDockInjection {
        val context = AgentMemoryContextBuilder.build(snapshot, window)
        return MemoryDockInjection(
            coreContent = context.coreContent,
            coreTruncated = context.coreTruncated,
            coreBudgetChars = context.coreBudgetChars,
            revision = context.revision,
            byteSize = snapshot.byteSize,
            lineCount = snapshot.lineCount,
        )
    }

    @StringRes
    private fun loadErrorRes(failure: Throwable): Int =
        if ((failure as? AgentMemoryException)?.code == "MEMORY_TOO_LARGE") {
            R.string.dock_memory_error_too_large
        } else {
            R.string.dock_memory_error_summary
        }

    @StringRes
    private fun writeErrorRes(failure: Throwable): Int =
        if ((failure as? AgentMemoryException)?.code == "MEMORY_TOO_LARGE") {
            R.string.dock_memory_too_large
        } else {
            R.string.dock_memory_write_failed
        }

    private data class Loaded(
        val snapshot: AgentMemorySnapshot,
        val enabled: Boolean,
        val contextWindow: Int?,
        val document: MemoryDockDocument,
        val context: MemoryDockInjection,
        val provenance: MemoryDockProvenanceIndex,
        val scan: MemoryDockSessionScan,
        val title: String,
        val updatedAt: Long?,
        val history: List<AgentModelClient.ConversationMessage>,
    )

    private sealed interface SaveResult {
        data class Success(
            val snapshot: AgentMemorySnapshot,
            val document: MemoryDockDocument,
            val context: MemoryDockInjection,
            val provenance: MemoryDockProvenanceIndex,
            val itemMissing: Boolean,
        ) : SaveResult

        data class Conflict(
            val snapshot: AgentMemorySnapshot,
            val document: MemoryDockDocument,
            val context: MemoryDockInjection,
        ) : SaveResult

        data class Failure(
            @StringRes val editorError: Int? = null,
            @StringRes val noticeRes: Int? = null,
        ) : SaveResult
    }

    private sealed interface WriteResult {
        data class Success(
            val snapshot: AgentMemorySnapshot,
            val document: MemoryDockDocument,
            val context: MemoryDockInjection,
            val provenance: MemoryDockProvenanceIndex,
            val pinned: Boolean = false,
        ) : WriteResult

        data class Conflict(
            val snapshot: AgentMemorySnapshot,
            val document: MemoryDockDocument,
            val context: MemoryDockInjection,
        ) : WriteResult

        data object Missing : WriteResult

        data class Failure(@StringRes val noticeRes: Int) : WriteResult
    }

    private companion object {
        private val BULLET_START = Regex("""^([-*+]|\d+[.)])\s+""")
    }
}
