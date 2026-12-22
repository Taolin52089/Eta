package io.github.qilaiwing.eta.ui.components.chat.dock.memory

import java.security.MessageDigest

/**
 * MEMORY.md 的轻量结构解析。
 *
 * 顶层 `# ` 是章节；`##` 及更深标题与其正文组成一个可整体移动的条目；
 * 列表项各自成为条目；连续普通文本合并为段落条目。条目保存 1 起始的行号，
 * 所有写入都通过完整文件替换完成，避免局部移动时出现半完成状态。
 */
internal object MemoryDockDocumentParser {
    private val topHeading = Regex("""^#(?!#)[ \t]+(.*)$""")
    private val anyHeading = Regex("""^#{1,6}[ \t]+.*$""")
    private val subHeading = Regex("""^#{2,6}[ \t]+(.*)$""")
    private val headingPrefix = Regex("""^(#{1,6})([ \t]+)""")
    private val bullet = Regex("""^([ \t]*)([-*+]|\d+[.)])([ \t]+)(.*)$""")
    private val fence = Regex("""^[ \t]*(```|~~~).*$""")
    private val headingLinePrefix = Regex("""(?m)^#{1,6}[ \t]+""")
    private val bulletLinePrefix = Regex("""(?m)^[ \t]*(?:[-*+]|\d+[.)])[ \t]+""")
    private val whitespace = Regex("""\s+""")

    fun parse(raw: String): MemoryDockDocument {
        val content = normalizeNewlines(raw)
        if (content.isBlank()) return MemoryDockDocument.Empty
        val lines = content.split('\n')
        val sections = mutableListOf<MemoryDockSection>()
        var sectionTitle = ""
        var headingLine = 0
        var sectionIsCore = false
        var entries = mutableListOf<MemoryDockEntry>()
        var coreAssigned = false

        fun flush() {
            if (headingLine == 0 && entries.isEmpty()) return
            val contentEnd = entries.lastOrNull()?.endLine ?: headingLine
            sections += MemoryDockSection(
                title = sectionTitle,
                headingLine = headingLine,
                contentEndLine = contentEnd,
                isCore = sectionIsCore,
                entries = entries.toList(),
            )
            entries = mutableListOf()
        }

        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) {
                index++
                continue
            }
            val heading = topHeading.matchEntire(line)
            if (heading != null) {
                flush()
                sectionTitle = heading.groupValues[1].trim()
                headingLine = index + 1
                sectionIsCore = sectionTitle == MemoryDockDocument.CORE_TITLE && !coreAssigned
                if (sectionIsCore) coreAssigned = true
                entries = mutableListOf()
                index++
                continue
            }
            val parsed = parseEntry(lines, index, sectionTitle, sectionIsCore)
            parsed.entry?.let(entries::add)
            index = parsed.next.coerceAtLeast(index + 1)
        }
        flush()

        return MemoryDockDocument(
            content = content,
            sections = sections,
            entries = sections.flatMap { it.entries },
        )
    }

    fun fragmentEntries(raw: String): List<MemoryDockEntry> = parse(raw).entries

    fun contentKey(rawText: String): String = sha256(normalizeForMatch(rawText))

    fun normalizeForMatch(rawText: String): String =
        normalizeNewlines(rawText)
            .replace(headingLinePrefix, "")
            .replace(bulletLinePrefix, "")
            .replace(whitespace, " ")
            .trim()

    private fun parseEntry(
        lines: List<String>,
        start: Int,
        sectionTitle: String,
        isCore: Boolean,
    ): ParsedEntry {
        val first = lines[start]
        if (subHeading.matchEntire(first) != null) {
            var end = start + 1
            var inFence = false
            while (end < lines.size) {
                val line = lines[end]
                val lineIsFence = fence.matches(line)
                if (lineIsFence) {
                    inFence = !inFence
                    end++
                    continue
                }
                if (!inFence && anyHeading.matches(line)) break
                end++
            }
            return ParsedEntry(buildEntry(lines, start, end, sectionTitle, isCore), end)
        }

        if (bullet.matchEntire(first) != null) {
            var end = start + 1
            var inFence = false
            while (end < lines.size) {
                val line = lines[end]
                val lineIsFence = fence.matches(line)
                if (lineIsFence) {
                    inFence = !inFence
                    end++
                    continue
                }
                if (!inFence) {
                    if (line.isBlank()) break
                    if (!line.startsWith(" ") && !line.startsWith("\t")) break
                }
                end++
            }
            return ParsedEntry(buildEntry(lines, start, end, sectionTitle, isCore), end)
        }

        var end = start + 1
        var inFence = fence.matches(first)
        while (end < lines.size) {
            val line = lines[end]
            val lineIsFence = fence.matches(line)
            if (lineIsFence) {
                inFence = !inFence
                end++
                continue
            }
            if (!inFence) {
                if (line.isBlank()) break
                if (anyHeading.matches(line)) break
                if (bullet.matchEntire(line) != null) break
            }
            end++
        }
        return ParsedEntry(buildEntry(lines, start, end, sectionTitle, isCore), end)
    }

    private fun buildEntry(
        lines: List<String>,
        start: Int,
        endExclusive: Int,
        sectionTitle: String,
        isCore: Boolean,
    ): MemoryDockEntry? {
        var last = endExclusive - 1
        while (last > start && lines[last].isBlank()) last--
        val effectiveEnd = last + 1
        val rawText = lines.subList(start, effectiveEnd).joinToString("\n").trimEnd()
        if (rawText.isBlank()) return null
        val firstLine = rawText.substringBefore('\n')
        val subMatch = subHeading.matchEntire(firstLine)
        val bulletMatch = if (subMatch == null) bullet.matchEntire(firstLine) else null
        val kind = when {
            subMatch != null -> MemoryDockEntryKind.Subheading
            bulletMatch != null -> MemoryDockEntryKind.Bullet
            else -> MemoryDockEntryKind.Paragraph
        }
        val prefix = when (kind) {
            MemoryDockEntryKind.Subheading -> headingPrefix.find(firstLine)?.let {
                it.groupValues[1] + it.groupValues[2]
            }
            MemoryDockEntryKind.Bullet -> bulletMatch?.let {
                it.groupValues[1] + it.groupValues[2] + it.groupValues[3]
            }
            MemoryDockEntryKind.Paragraph -> null
        }
        val displayTitle = when (kind) {
            MemoryDockEntryKind.Subheading -> subMatch?.groupValues?.get(1)?.trim().orEmpty()
            MemoryDockEntryKind.Bullet -> bulletMatch?.groupValues?.get(4)?.trim().orEmpty()
            MemoryDockEntryKind.Paragraph -> firstLine.trim()
        }
        val displayBody = rawText.substringAfter('\n', "").trim()
        if (displayTitle.isBlank() && displayBody.isBlank()) return null
        val editText = if (kind == MemoryDockEntryKind.Bullet && prefix != null && rawText.startsWith(prefix)) {
            rawText.removePrefix(prefix)
        } else {
            rawText
        }
        val key = contentKey(rawText)
        val evidenceKeys = buildSet {
            add(key)
            if (displayTitle.isNotBlank()) add(contentKey(displayTitle))
            if (displayBody.isNotBlank()) add(contentKey(displayBody))
            rawText.lineSequence()
                .filter { it.isNotBlank() }
                .forEach { line -> add(contentKey(line)) }
        }
        return MemoryDockEntry(
            contentKey = key,
            evidenceKeys = evidenceKeys,
            rawText = rawText,
            displayTitle = displayTitle,
            displayBody = displayBody,
            editText = editText,
            prefix = prefix,
            kind = kind,
            sectionTitle = sectionTitle,
            isCore = isCore,
            startLine = start + 1,
            endLine = effectiveEnd,
            charCount = rawText.length,
        )
    }

    private fun normalizeNewlines(raw: String): String =
        raw.replace("\r\n", "\n").replace('\r', '\n')

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }

    private data class ParsedEntry(
        val entry: MemoryDockEntry?,
        val next: Int,
    )
}

/** 对已解析文档做增、改、删和跨章节移动；输出仍是完整 MEMORY.md 文本。 */
internal object MemoryDockDocumentEditor {
    private val anyHeading = Regex("""^#{1,6}[ \t]+.*$""")

    fun add(
        document: MemoryDockDocument,
        sectionTitle: String,
        block: String,
        createSection: Boolean = true,
    ): String {
        val normalizedBlock = normalizeBlock(block)
        if (normalizedBlock.isBlank()) return document.content
        if (normalizedBlock.startsWith("# ")) {
            return appendBlock(document.content, normalizedBlock)
        }
        val section = findSection(document, sectionTitle)
        if (section == null) {
            if (!createSection) return document.content
            return when {
                sectionTitle == MemoryDockDocument.CORE_TITLE -> prependCore(document.content, normalizedBlock)
                sectionTitle.isBlank() -> appendBlock(document.content, normalizedBlock)
                else -> appendSection(document.content, sectionTitle, normalizedBlock)
            }
        }
        val lines = document.content.split('\n').toMutableList()
        val lastEntry = section.entries.lastOrNull()
        val insertIndex = when {
            section.entries.isEmpty() -> section.headingLine.coerceIn(0, lines.size)
            // 末尾的 `##` 子标题会一直吞到下一个顶层标题；独立条目必须插在它前面，
            // 否则会被解析成该子标题正文的一部分，后续编辑/删除会连带整块。
            lastEntry?.kind == MemoryDockEntryKind.Subheading ->
                (lastEntry.startLine - 1).coerceIn(0, lines.size)
            else -> section.contentEndLine.coerceIn(0, lines.size)
        }
        val blockLines = normalizedBlock.split('\n')
        lines.addAll(insertIndex, blockLines)
        val after = insertIndex + blockLines.size
        if (after < lines.size && anyHeading.matches(lines[after]) && blockLines.last().isNotBlank()) {
            lines.add(after, "")
        }
        return normalizeDocument(lines.joinToString("\n"))
    }

    fun replace(
        document: MemoryDockDocument,
        entry: MemoryDockEntry,
        block: String,
    ): String {
        val normalizedBlock = normalizeBlock(block)
        val lines = document.content.split('\n').toMutableList()
        val start = entry.startLine - 1
        val end = entry.endLine
        if (start < 0 || end > lines.size || start >= end) return document.content
        lines.subList(start, end).clear()
        if (normalizedBlock.isNotBlank()) {
            lines.addAll(start, normalizedBlock.split('\n'))
        }
        return normalizeDocument(lines.joinToString("\n"))
    }

    fun delete(document: MemoryDockDocument, entry: MemoryDockEntry): String {
        val lines = document.content.split('\n').toMutableList()
        val start = entry.startLine - 1
        val end = entry.endLine
        if (start < 0 || end > lines.size || start >= end) return document.content
        lines.subList(start, end).clear()
        return normalizeDocument(lines.joinToString("\n"))
    }

    fun move(
        document: MemoryDockDocument,
        entry: MemoryDockEntry,
        destinationTitle: String,
    ): String {
        val destinationIsCore = destinationTitle == MemoryDockDocument.CORE_TITLE
        if (entry.sectionTitle == destinationTitle && entry.isCore == destinationIsCore) {
            return document.content
        }
        val without = delete(document, entry)
        val withoutDocument = MemoryDockDocumentParser.parse(without)
        return add(withoutDocument, destinationTitle, entry.rawText, createSection = true)
    }

    private fun findSection(document: MemoryDockDocument, title: String): MemoryDockSection? =
        if (title == MemoryDockDocument.CORE_TITLE) {
            document.coreSection
        } else {
            document.sections.firstOrNull { !it.isCore && it.title == title }
        }

    private fun appendSection(content: String, title: String, block: String): String {
        val base = content.trimEnd('\n')
        val section = "# $title\n$block"
        return normalizeDocument(if (base.isEmpty()) section else "$base\n\n$section")
    }

    private fun prependCore(content: String, block: String): String {
        val base = content.trim('\n')
        val core = "# ${MemoryDockDocument.CORE_TITLE}\n$block"
        return normalizeDocument(if (base.isEmpty()) core else "$core\n\n$base")
    }

    private fun appendBlock(content: String, block: String): String {
        val base = content.trimEnd('\n')
        return normalizeDocument(if (base.isEmpty()) block else "$base\n\n$block")
    }

    private fun normalizeBlock(block: String): String =
        block.replace("\r\n", "\n").replace('\r', '\n').trim('\n')

    private fun normalizeDocument(content: String): String = content.trim('\n')
}
