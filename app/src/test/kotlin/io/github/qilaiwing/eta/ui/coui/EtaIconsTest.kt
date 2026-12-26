package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun expectedSymbolListHas97UniqueNames() {
        assertEquals(97, expectedSymbolNames.size)
    }

    @Test
    fun catalogCoversAll97MiuixSymbolNames() {
        assertEquals(97, EtaIcons.all.size)
        assertEquals(expectedSymbolNames, EtaIcons.all.keys)
        for (name in expectedSymbolNames) {
            assertNotNull("EtaIcons.resolve($name) must be mapped", EtaIcons.resolve(name))
        }
        assertNull(EtaIcons.resolve("NotARealMiuixSymbol"))
    }

    @Test
    fun everyMappedIconIsNonEmptyImageVector() {
        for ((name, icon) in EtaIcons.all) {
            assertTrue("$name name blank", icon.name.isNotBlank())
            assertTrue("$name defaultWidth=${icon.defaultWidth}", icon.defaultWidth.value > 0f)
            assertTrue("$name defaultHeight=${icon.defaultHeight}", icon.defaultHeight.value > 0f)
            assertTrue("$name viewportWidth=${icon.viewportWidth}", icon.viewportWidth > 0f)
            assertTrue("$name viewportHeight=${icon.viewportHeight}", icon.viewportHeight > 0f)
            assertTrue("$name has no vector paths", countPaths(icon.root) > 0)
            assertTrue("$name has no path commands", countPathCommands(icon.root) > 0)
        }
    }

    private fun countPaths(group: VectorGroup): Int = group.sumOf { node ->
        when (node) {
            is VectorPath -> 1
            is VectorGroup -> countPaths(node)
            else -> 0
        }
    }

    private fun countPathCommands(group: VectorGroup): Int = group.sumOf { node ->
        when (node) {
            is VectorPath -> node.pathData.size
            is VectorGroup -> countPathCommands(node)
            else -> 0
        }
    }
}
