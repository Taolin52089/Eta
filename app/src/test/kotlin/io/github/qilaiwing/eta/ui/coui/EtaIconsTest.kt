package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaIconsTest {

    /** 通过 rg 从 app/src/main/kotlin 提取的全部 MiuixIcons.Symbol 名称（97 个）。 */
    private val expectedSymbolNames: Set<String> = setOf(
        "Add", "AddFolder", "Ai", "AiWriting", "Alarm", "Annotation", "ArrowDown", "Back",
        "BookCourseSchedule", "Bookmark", "ChevronBackward", "ChevronForward", "Clear", "Close1",
        "CollapseList", "Compress", "Computer", "Contacts", "Copy", "Date", "Delete",
        "DigitalStatistics", "Document", "Download", "Edit", "Error2", "ErrorCorrection",
        "ExpandLess", "ExpandList", "Favorites", "FavoritesFill", "File", "Folder", "Forward",
        "FullScreen", "GlobalVpn", "GridView", "HapticIntensity", "Hide", "Image", "Import", "Info",
        "Key", "Keyboard", "Layers", "ListView", "Location", "Lock", "Maintenance", "MemoryFunction",
        "Mic", "More", "MoreConnections", "MoveFile", "MultiSelect", "Music1", "MyDevice",
        "NewMessage", "NextForward", "NoNetwork1", "Notes", "Notifications", "Ok", "Paste", "Pause",
        "Phone", "Play", "Processor", "Prohibit", "Refresh", "Remove2", "Replace", "Reset", "Rocket",
        "Router", "Scan", "ScreenCapture", "Search", "SearchBoxClear", "Security2", "Send",
        "Settings", "Share", "SharedMembers", "Show", "Sidebar", "SmallWindow", "Sort1", "Store",
        "TakePhoto", "Tasks", "Tune", "VolumeOff", "VolumeUp", "Waiting", "Widget", "Wlan",
    )

    /** 从主源码直接 Material Icons 引用迁移而来的新增语义化条目。 */
    private val migratedNames: Set<String> = setOf(
        "AccountCircle", "AccountTree", "ArrowUp", "Autorenew", "BookmarkAdded", "BookmarkBorder",
        "BrokenImage", "CheckBox", "CheckBoxOutlineBlank", "CheckCircle", "CleaningServices",
        "Cloud", "Code", "DeleteOutline", "EventAvailable", "Feedback", "FormatListBulleted",
        "FullscreenExit", "HighQuality", "Leaderboard", "Lightbulb", "Login", "Logout",
        "NavigateBefore", "NavigateNext", "NetworkCheck", "OpenInFull", "OpenInNew", "Palette",
        "Person", "PersonAdd", "PersonRemove", "Report", "Schedule", "Schema", "Shield", "Storage",
        "SwapHoriz", "SwapVert", "Undo", "Videocam", "Warning",
    )

    private fun projectRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.absoluteFile.normalize() }
        return candidates.firstOrNull { File(it, "app/src/main/kotlin").isDirectory }
            ?: candidates.firstOrNull { File(it, "src/main/kotlin").isDirectory }?.parentFile
            ?: error("Cannot locate project root from ${File(".").absolutePath}")
    }

    @Test
    fun expectedSymbolListHas97UniqueNames() {
        assertEquals(97, expectedSymbolNames.size)
        assertEquals(97, EtaIcons.legacySymbolNames.size)
        assertEquals(expectedSymbolNames, EtaIcons.legacySymbolNames)
    }

    @Test
    fun catalogCoversAll97MiuixSymbolNamesAndMigratedEntries() {
        val expectedAll = expectedSymbolNames + migratedNames
        assertEquals(expectedAll.size, EtaIcons.all.size)
        assertEquals(expectedAll, EtaIcons.all.keys)
        for (name in expectedAll) {
            assertNotNull("EtaIcons.resolve($name) must be mapped", EtaIcons.resolve(name))
            assertTrue("$name getter must be listed in all", name in EtaIcons.all)
        }
        assertNull(EtaIcons.resolve("NotARealMiuixSymbol"))
    }

    @Test
    fun everyPublicImageVectorGetterIsExposedInCatalog() {
        val getters = EtaIcons::class.java.methods
            .filter { it.parameterCount == 0 && it.returnType == ImageVector::class.java }
            .map { it.name.removePrefix("get") }
            .filter { it != "all" && it != "legacySymbolNames" }
            .toSet()
        assertEquals(EtaIcons.all.keys, getters)
    }

    @Test
    fun everyMappedIconIsNonEmptyImageVectorWithUnifiedGeometry() {
        for ((name, icon) in EtaIcons.all) {
            assertTrue("$name name blank", icon.name.isNotBlank())
            assertTrue("$name defaultWidth=${icon.defaultWidth}", icon.defaultWidth.value > 0f)
            assertTrue("$name defaultHeight=${icon.defaultHeight}", icon.defaultHeight.value > 0f)
            assertEquals("$name must use 24dp default width", 24f, icon.defaultWidth.value, 0.001f)
            assertEquals("$name must use 24dp default height", 24f, icon.defaultHeight.value, 0.001f)
            assertEquals("$name must use 24x24 viewport", 24f, icon.viewportWidth, 0.001f)
            assertEquals("$name must use 24x24 viewport", 24f, icon.viewportHeight, 0.001f)
            assertTrue("$name has no vector paths", countPaths(icon.root) > 0)
            assertTrue("$name has no path commands", countPathCommands(icon.root) > 0)
            for (path in collectPaths(icon.root)) {
                if (path.stroke != null) {
                    assertEquals("$name stroke width must be 2dp", 2f, path.strokeLineWidth, 0.001f)
                    assertEquals("$name stroke cap must be Round", StrokeCap.Round, path.strokeLineCap)
                    assertEquals("$name stroke join must be Round", StrokeJoin.Round, path.strokeLineJoin)
                }
            }
        }
    }

    @Test
    fun pairedIconsShareCoordinatedGeometryAndDirectionalIconsAutoMirror() {
        assertEquals(
            "Favorites and FavoritesFill must share the same heart silhouette",
            collectPaths(EtaIcons.Favorites.root).single().pathData,
            collectPaths(EtaIcons.FavoritesFill.root).single().pathData,
        )
        assertSame(EtaIcons.Delete, EtaIcons.DeleteOutline)

        val autoMirrored = listOf(
            "Annotation", "Back", "BookCourseSchedule", "File", "FormatListBulleted", "Forward",
            "ListView", "Login", "Logout", "MoveFile", "NavigateBefore", "NavigateNext", "Notes",
            "OpenInNew", "Send", "Sidebar", "Sort1", "Undo", "VolumeOff", "VolumeUp",
        )
        for (name in autoMirrored) {
            assertTrue("$name must enable autoMirror for RTL", EtaIcons.resolve(name)!!.autoMirror)
        }
        for (name in listOf("Add", "Close1", "Ok", "Search", "Settings", "Warning", "Favorites")) {
            assertFalse("$name must not auto-mirror", EtaIcons.resolve(name)!!.autoMirror)
        }
    }

    @Test
    fun mainSourcesHaveNoDirectMaterialIconsAndAllEtaIconsReferencesResolve() {
        val root = projectRoot()
        val base = File(root, "app/src/main/kotlin")
        val offenders = mutableListOf<String>()
        val unresolved = mutableListOf<String>()
        val reference = Regex("""\bEtaIcons\.(\w+)""")
        val materialIconCall = Regex("""(?<![A-Za-z])Icons\.(Rounded|AutoMirrored\.Rounded|Filled)\.""")
        base.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                val rel = file.relativeTo(root).invariantSeparatorsPath
                if (text.contains("androidx.compose.material.icons") ||
                    materialIconCall.containsMatchIn(text)
                ) {
                    offenders += rel
                }
                if (!rel.endsWith("/EtaIcons.kt") && !rel.endsWith("/EtaIconVectors.kt")) {
                    for (match in reference.findAll(text)) {
                        val name = match.groupValues[1]
                        if (name !in EtaIcons.all) unresolved += "$rel -> EtaIcons.$name"
                    }
                }
            }
        assertTrue("Main sources still reference Material Icons: $offenders", offenders.isEmpty())
        assertTrue("Unresolved EtaIcons references: $unresolved", unresolved.isEmpty())

        val build = File(root, "app/build.gradle.kts").readText()
        assertFalse("material-icons-extended must be removed from app/build.gradle.kts", build.contains("material.icons.extended"))
        val versions = File(root, "gradle/libs.versions.toml").readText()
        assertFalse("material-icons-extended must be removed from libs.versions.toml", versions.contains("material-icons-extended"))
    }

    private fun collectPaths(group: VectorGroup): List<VectorPath> {
        val result = mutableListOf<VectorPath>()
        for (node in group) {
            when (node) {
                is VectorPath -> result += node
                is VectorGroup -> result += collectPaths(node)
            }
        }
        return result
    }

    private fun countPaths(group: VectorGroup): Int = collectPaths(group).size

    private fun countPathCommands(group: VectorGroup): Int = collectPaths(group).sumOf { it.pathData.size }
}
