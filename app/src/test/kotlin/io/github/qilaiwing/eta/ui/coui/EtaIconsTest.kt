package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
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
    fun iconSizeTokensFollowUnifiedScale() {
        val tokens = listOf(
            EtaIconSizes.Meta,
            EtaIconSizes.Inline,
            EtaIconSizes.ListAction,
            EtaIconSizes.Standard,
            EtaIconSizes.Emphasis,
        )
        assertEquals(listOf(16f, 18f, 20f, 24f, 28f), tokens.map { it.value })
        assertEquals("Default vector size must match the Standard token", EtaIconSizes.Standard.value, 24f, 0.001f)
    }

    @Test
    fun opticalSizingIsUnifiedAcrossAllIcons() {
        val offenders = mutableListOf<String>()
        for ((name, icon) in EtaIcons.all) {
            val bounds = iconBounds(icon)
            val width = bounds.maxX - bounds.minX
            val height = bounds.maxY - bounds.minY
            val maxAxis = max(width, height)
            val centerX = (bounds.minX + bounds.maxX) / 2f
            val centerY = (bounds.minY + bounds.maxY) / 2f
            if (maxAxis < MIN_OPTICAL_BODY - 0.05f || maxAxis > MAX_OPTICAL_BODY + 0.05f) {
                offenders += "$name maxAxis=${"%.2f".format(maxAxis)} (expected $MIN_OPTICAL_BODY..$MAX_OPTICAL_BODY)"
            }
            if (abs(centerX - 12f) > MAX_OPTICAL_CENTER_OFFSET || abs(centerY - 12f) > MAX_OPTICAL_CENTER_OFFSET) {
                offenders += "$name center=(${"%.2f".format(centerX)}, ${"%.2f".format(centerY)})"
            }
            if (bounds.minX - 1f < 0.5f || bounds.maxX + 1f > 23.5f ||
                bounds.minY - 1f < 0.5f || bounds.maxY + 1f > 23.5f
            ) {
                offenders += "$name stroke footprint escapes the safe area: $bounds"
            }
        }
        assertTrue(
            "Icons drift from the unified 16-19.5 optical body or centered (12,12) grid:\n${offenders.joinToString("\n")}",
            offenders.isEmpty(),
        )
    }

    @Test
    fun filledPathsAreRestrictedToStatePairsAndMediaControls() {
        val filledNames = EtaIcons.all
            .filterValues { icon -> collectPaths(icon.root).any { it.fill != null && it.stroke == null } }
            .keys
        assertEquals(
            "Only state pairs (Bookmark/FavoritesFill), dot accents (More/ListView/Palette), " +
                "SmallWindow, Ai and Play/Pause/NextForward may use filled paths",
            ALLOWED_FILLED_NAMES,
            filledNames,
        )
        for ((name, icon) in EtaIcons.all) {
            for (path in collectPaths(icon.root)) {
                if (path.fill != null) {
                    assertNull("$name filled path must not also be stroked", path.stroke)
                } else {
                    assertNotNull("$name stroke path must define a stroke", path.stroke)
                    assertEquals("$name stroke width must stay 2dp", 2f, path.strokeLineWidth, 0.001f)
                    assertEquals("$name stroke cap must stay Round", StrokeCap.Round, path.strokeLineCap)
                    assertEquals("$name stroke join must stay Round", StrokeJoin.Round, path.strokeLineJoin)
                }
            }
        }
    }

    @Test
    fun pairedIconsShareCoordinatedGeometryAndDirectionalIconsAutoMirror() {
        assertEquals(
            "Favorites and FavoritesFill must share the same heart silhouette",
            singlePathNodes(EtaIcons.Favorites),
            singlePathNodes(EtaIcons.FavoritesFill),
        )
        val bookmark = singlePathNodes(EtaIcons.BookmarkBorder)
        assertEquals("Bookmark must reuse the BookmarkBorder silhouette", bookmark, singlePathNodes(EtaIcons.Bookmark))
        assertTrue(
            "BookmarkAdded must keep the shared Bookmark silhouette as its prefix",
            singlePathNodes(EtaIcons.BookmarkAdded).startsWithPrefix(bookmark),
        )
        val checkBox = singlePathNodes(EtaIcons.CheckBoxOutlineBlank)
        assertTrue(
            "CheckBox must keep the shared CheckBoxOutlineBlank frame as its prefix",
            singlePathNodes(EtaIcons.CheckBox).startsWithPrefix(checkBox),
        )
        val show = singlePathNodes(EtaIcons.Show)
        assertTrue(
            "Hide must keep the shared Show eye silhouette and only add the slash",
            singlePathNodes(EtaIcons.Hide).startsWithPrefix(show),
        )
        assertEquals(
            "VolumeUp and VolumeOff must share the same speaker silhouette prefix",
            firstSubpath(singlePathNodes(EtaIcons.VolumeUp)),
            firstSubpath(singlePathNodes(EtaIcons.VolumeOff)),
        )
        assertEquals(
            "CollapseList, ExpandLess and ArrowUp must share one chevron-up geometry",
            singlePathNodes(EtaIcons.ExpandLess),
            singlePathNodes(EtaIcons.ArrowUp),
        )
        assertEquals(singlePathNodes(EtaIcons.ExpandLess), singlePathNodes(EtaIcons.CollapseList))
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

    private fun singlePathNodes(icon: ImageVector): List<PathNode> =
        collectPaths(icon.root).single().pathData

    private fun List<PathNode>.startsWithPrefix(prefix: List<PathNode>): Boolean =
        size >= prefix.size && subList(0, prefix.size) == prefix

    private fun firstSubpath(nodes: List<PathNode>): List<PathNode> {
        val end = nodes.indexOfFirst { it is PathNode.Close }
        assertTrue("Path must contain a closed sub-path: $nodes", end >= 0)
        return nodes.subList(0, end + 1)
    }

    private data class Bounds(
        var minX: Double = Double.POSITIVE_INFINITY,
        var minY: Double = Double.POSITIVE_INFINITY,
        var maxX: Double = Double.NEGATIVE_INFINITY,
        var maxY: Double = Double.NEGATIVE_INFINITY,
    ) {
        override fun toString(): String =
            "[${"%.2f".format(minX)}..${"%.2f".format(maxX)}, ${"%.2f".format(minY)}..${"%.2f".format(maxY)}]"
    }

    private fun iconBounds(icon: ImageVector): Bounds {
        val bounds = Bounds()
        for (path in collectPaths(icon.root)) {
            expandBounds(bounds, path.pathData)
        }
        return bounds
    }

    private fun addPoint(bounds: Bounds, x: Double, y: Double) {
        bounds.minX = minOf(bounds.minX, x)
        bounds.maxX = maxOf(bounds.maxX, x)
        bounds.minY = minOf(bounds.minY, y)
        bounds.maxY = maxOf(bounds.maxY, y)
    }

    /**
     * 解析 Compose 已解析的 PathNode，按与运行时一致的相对/绝对语义采样曲线与圆弧，
     * 得到不含描边宽度的几何包围盒，用于断言光学主体尺寸与视觉重心。
     */
    private fun expandBounds(bounds: Bounds, nodes: List<PathNode>) {
        var cx = 0.0
        var cy = 0.0
        var sx = 0.0
        var sy = 0.0
        var lastCtrlX = 0.0
        var lastCtrlY = 0.0
        var lastCurve = false
        var lastQuad = false
        for (node in nodes) {
            when (node) {
                is PathNode.MoveTo -> {
                    cx = node.x.toDouble(); cy = node.y.toDouble()
                    sx = cx; sy = cy
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.RelativeMoveTo -> {
                    cx += node.dx; cy += node.dy
                    sx = cx; sy = cy
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.LineTo -> {
                    cx = node.x.toDouble(); cy = node.y.toDouble()
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.RelativeLineTo -> {
                    cx += node.dx; cy += node.dy
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.HorizontalTo -> {
                    cx = node.x.toDouble()
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.RelativeHorizontalTo -> {
                    cx += node.dx
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.VerticalTo -> {
                    cy = node.y.toDouble()
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.RelativeVerticalTo -> {
                    cy += node.dy
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
                is PathNode.CurveTo -> {
                    val x1 = node.x1.toDouble(); val y1 = node.y1.toDouble()
                    val x2 = node.x2.toDouble(); val y2 = node.y2.toDouble()
                    val x = node.x3.toDouble(); val y = node.y3.toDouble()
                    sampleCubic(bounds, cx, cy, x1, y1, x2, y2, x, y)
                    lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                    lastCurve = true; lastQuad = false
                }
                is PathNode.RelativeCurveTo -> {
                    val x1 = cx + node.dx1; val y1 = cy + node.dy1
                    val x2 = cx + node.dx2; val y2 = cy + node.dy2
                    val x = cx + node.dx3; val y = cy + node.dy3
                    sampleCubic(bounds, cx, cy, x1, y1, x2, y2, x, y)
                    lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                    lastCurve = true; lastQuad = false
                }
                is PathNode.ReflectiveCurveTo -> {
                    val x1 = if (lastCurve) 2 * cx - lastCtrlX else cx
                    val y1 = if (lastCurve) 2 * cy - lastCtrlY else cy
                    val x2 = node.x1.toDouble(); val y2 = node.y1.toDouble()
                    val x = node.x2.toDouble(); val y = node.y2.toDouble()
                    sampleCubic(bounds, cx, cy, x1, y1, x2, y2, x, y)
                    lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                    lastCurve = true; lastQuad = false
                }
                is PathNode.RelativeReflectiveCurveTo -> {
                    val x1 = if (lastCurve) 2 * cx - lastCtrlX else cx
                    val y1 = if (lastCurve) 2 * cy - lastCtrlY else cy
                    val x2 = cx + node.dx1; val y2 = cy + node.dy1
                    val x = cx + node.dx2; val y = cy + node.dy2
                    sampleCubic(bounds, cx, cy, x1, y1, x2, y2, x, y)
                    lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                    lastCurve = true; lastQuad = false
                }
                is PathNode.QuadTo -> {
                    val x1 = node.x1.toDouble(); val y1 = node.y1.toDouble()
                    val x = node.x2.toDouble(); val y = node.y2.toDouble()
                    sampleQuad(bounds, cx, cy, x1, y1, x, y)
                    lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                    lastCurve = false; lastQuad = true
                }
                is PathNode.RelativeQuadTo -> {
                    val x1 = cx + node.dx1; val y1 = cy + node.dy1
                    val x = cx + node.dx2; val y = cy + node.dy2
                    sampleQuad(bounds, cx, cy, x1, y1, x, y)
                    lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                    lastCurve = false; lastQuad = true
                }
                is PathNode.ReflectiveQuadTo -> {
                    val x1 = if (lastQuad) 2 * cx - lastCtrlX else cx
                    val y1 = if (lastQuad) 2 * cy - lastCtrlY else cy
                    val x = node.x.toDouble(); val y = node.y.toDouble()
                    sampleQuad(bounds, cx, cy, x1, y1, x, y)
                    lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                    lastCurve = false; lastQuad = true
                }
                is PathNode.RelativeReflectiveQuadTo -> {
                    val x1 = if (lastQuad) 2 * cx - lastCtrlX else cx
                    val y1 = if (lastQuad) 2 * cy - lastCtrlY else cy
                    val x = cx + node.dx; val y = cy + node.dy
                    sampleQuad(bounds, cx, cy, x1, y1, x, y)
                    lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                    lastCurve = false; lastQuad = true
                }
                is PathNode.ArcTo -> {
                    val x = node.arcStartX.toDouble(); val y = node.arcStartY.toDouble()
                    sampleArc(
                        bounds, cx, cy,
                        node.horizontalEllipseRadius.toDouble(), node.verticalEllipseRadius.toDouble(),
                        node.theta.toDouble(), node.isMoreThanHalf, node.isPositiveArc, x, y,
                    )
                    cx = x; cy = y; lastCurve = false; lastQuad = false
                }
                is PathNode.RelativeArcTo -> {
                    val x = cx + node.arcStartDx; val y = cy + node.arcStartDy
                    sampleArc(
                        bounds, cx, cy,
                        node.horizontalEllipseRadius.toDouble(), node.verticalEllipseRadius.toDouble(),
                        node.theta.toDouble(), node.isMoreThanHalf, node.isPositiveArc, x, y,
                    )
                    cx = x; cy = y; lastCurve = false; lastQuad = false
                }
                is PathNode.Close -> {
                    cx = sx; cy = sy
                    addPoint(bounds, cx, cy)
                    lastCurve = false; lastQuad = false
                }
            }
        }
    }

    private fun sampleCubic(
        b: Bounds, x0: Double, y0: Double, x1: Double, y1: Double,
        x2: Double, y2: Double, x3: Double, y3: Double,
    ) {
        for (i in 0..64) {
            val t = i / 64.0
            val mt = 1 - t
            val x = mt * mt * mt * x0 + 3 * mt * mt * t * x1 + 3 * mt * t * t * x2 + t * t * t * x3
            val y = mt * mt * mt * y0 + 3 * mt * mt * t * y1 + 3 * mt * t * t * y2 + t * t * t * y3
            addPoint(b, x, y)
        }
    }

    private fun sampleQuad(
        b: Bounds, x0: Double, y0: Double, x1: Double, y1: Double, x2: Double, y2: Double,
    ) {
        for (i in 0..64) {
            val t = i / 64.0
            val mt = 1 - t
            addPoint(
                b,
                mt * mt * x0 + 2 * mt * t * x1 + t * t * x2,
                mt * mt * y0 + 2 * mt * t * y1 + t * t * y2,
            )
        }
    }

    private fun sampleArc(
        b: Bounds, x0: Double, y0: Double, rxIn: Double, ryIn: Double, phiDeg: Double,
        largeArc: Boolean, sweep: Boolean, x: Double, y: Double,
    ) {
        if (rxIn == 0.0 || ryIn == 0.0) {
            addPoint(b, x, y)
            return
        }
        var rx = abs(rxIn)
        var ry = abs(ryIn)
        val phi = Math.toRadians(phiDeg % 360.0)
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val dx2 = (x0 - x) / 2
        val dy2 = (y0 - y) / 2
        val x1p = cosPhi * dx2 + sinPhi * dy2
        val y1p = -sinPhi * dx2 + cosPhi * dy2
        val lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if (lambda > 1) {
            val scale = sqrt(lambda)
            rx *= scale
            ry *= scale
        }
        val num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        val den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        var coef = sqrt(max(0.0, num / den))
        if (largeArc == sweep) coef = -coef
        val cxp = coef * (rx * y1p / ry)
        val cyp = coef * (-ry * x1p / rx)
        val ccx = cosPhi * cxp - sinPhi * cyp + (x0 + x) / 2
        val ccy = sinPhi * cxp + cosPhi * cyp + (y0 + y) / 2
        val ux = (x1p - cxp) / rx
        val uy = (y1p - cyp) / ry
        val vx = (-x1p - cxp) / rx
        val vy = (-y1p - cyp) / ry
        val theta1 = atan2(uy, ux)
        var dTheta = atan2(ux * vy - uy * vx, ux * vx + uy * vy)
        if (!sweep && dTheta > 0) dTheta -= 2 * PI
        if (sweep && dTheta < 0) dTheta += 2 * PI
        val steps = max(16, ceil(abs(dTheta) / (PI / 48)).toInt())
        for (i in 0..steps) {
            val angle = theta1 + dTheta * i / steps
            val px = ccx + cosPhi * rx * cos(angle) - sinPhi * ry * sin(angle)
            val py = ccy + sinPhi * rx * cos(angle) + cosPhi * ry * sin(angle)
            addPoint(b, px, py)
        }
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

    private companion object {
        const val MIN_OPTICAL_BODY = 16f
        const val MAX_OPTICAL_BODY = 19.5f
        const val MAX_OPTICAL_CENTER_OFFSET = 0.75f

        val ALLOWED_FILLED_NAMES = setOf(
            "Ai",
            "Bookmark",
            "FavoritesFill",
            "ListView",
            "More",
            "NextForward",
            "Palette",
            "Pause",
            "Play",
            "SmallWindow",
        )
    }
}
