package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Eta 自研 COUI/ColorOS 17 风格图标矢量库（纯 [ImageVector]，不依赖 Composable 上下文）。
 *
 * 设计规范：
 * - 24×24 viewport，内容安全区约 2–22，视觉重量与 24dp 下的 2dp 笔画一致；
 * - 描边路径统一 2dp、Round 端帽、Round 连接，线面结合时以实心细节做点缀；
 * - 成对图标（如 [Favorites]/[FavoritesFill]、[Show]/[Hide]、[VolumeUp]/[VolumeOff]）共用轮廓或互补造型；
 * - 有方向语义的图标在 [ImageVector.Builder] 上设置 `autoMirror = true`，由 Compose 自动处理 RTL 镜像；
 * - 路径数据为自研/参考 COUI-Kit demo 与 Lucide 造型语言重绘的纯矢量，不引用 Material Icons。
 */
internal object EtaIconVectors {

    private fun build(
        name: String,
        paths: List<Pair<String, Boolean>>,
        autoMirror: Boolean,
    ): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror,
        )
        for ((pathData, filled) in paths) {
            val nodes = PathParser().parsePathString(pathData).toNodes()
            if (filled) {
                builder.addPath(
                    pathData = nodes,
                    fill = SolidColor(Color.Black),
                )
            } else {
                builder.addPath(
                    pathData = nodes,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        return builder.build()
    }

    private fun stroke(name: String, d: String, autoMirror: Boolean = false): ImageVector =
        build(name, listOf(d to false), autoMirror)

    private fun filled(name: String, d: String, autoMirror: Boolean = false): ImageVector =
        build(name, listOf(d to true), autoMirror)

    private fun layered(name: String, fill: String, stroke: String, autoMirror: Boolean = false): ImageVector =
        build(name, listOf(fill to true, stroke to false), autoMirror)

    // ---- A ----
    val AccountCircle: ImageVector by lazy {
        stroke("AccountCircle", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M9 9.5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M6.5 18.5a5.5 5.5 0 0 1 11 0")
    }
    val AccountTree: ImageVector by lazy {
        stroke("AccountTree", "M10 3h4a1.5 1.5 0 0 1 1.5 1.5v2A1.5 1.5 0 0 1 14 8h-4a1.5 1.5 0 0 1 -1.5 -1.5v-2A1.5 1.5 0 0 1 10 3zM4.5 16h3A1.5 1.5 0 0 1 9 17.5v2A1.5 1.5 0 0 1 7.5 21h-3A1.5 1.5 0 0 1 3 19.5v-2A1.5 1.5 0 0 1 4.5 16zM16.5 16h3a1.5 1.5 0 0 1 1.5 1.5v2a1.5 1.5 0 0 1 -1.5 1.5h-3a1.5 1.5 0 0 1 -1.5 -1.5v-2a1.5 1.5 0 0 1 1.5 -1.5zM12 8v4M6 16v-2a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v2")
    }
    val Add: ImageVector by lazy {
        stroke("Add", "M12 5v14M5 12h14")
    }
    val AddFolder: ImageVector by lazy {
        stroke("AddFolder", "M3 7.5A2.5 2.5 0 0 1 5.5 5H9l2 2h7.5A2.5 2.5 0 0 1 21 9.5v7A2.5 2.5 0 0 1 18.5 19h-13A2.5 2.5 0 0 1 3 16.5zM12 10.5v5M9.5 13h5")
    }
    val Ai: ImageVector by lazy {
        layered(
            "Ai",
            fill = "M18.5 2.5l.8 2.2 2.2.8 -2.2.8 -.8 2.2 -.8 -2.2 -2.2 -.8 2.2 -.8z",
            stroke = "M10 3.5l2.1 5.4 5.4 2.1 -5.4 2.1L10 18.5l-2.1 -5.4L2.5 11l5.4 -2.1z",
        )
    }
    val AiWriting: ImageVector by lazy {
        stroke("AiWriting", "M4 7h7M4 12h4M17 3a2.83 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5 -5.5zM15 5l4 4")
    }
    val Alarm: ImageVector by lazy {
        stroke("Alarm", "M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0M12 9v4l2.5 1.5M5 3L2.5 5.5M19 3l2.5 2.5M7 19.5L5.8 21.5M17 19.5l1.2 2")
    }
    val Annotation: ImageVector by lazy {
        stroke("Annotation", "M21 6a2 2 0 0 0 -2 -2H5a2 2 0 0 0 -2 2v10a2 2 0 0 0 2 2h3v4l5 -4h6a2 2 0 0 0 2 -2zM7 9h10M7 13h6", autoMirror = true)
    }
    val ArrowDown: ImageVector by lazy {
        stroke("ArrowDown", "M6 9l6 6 6 -6")
    }
    val ArrowUp: ImageVector by lazy {
        stroke("ArrowUp", "M6 15l6 -6 6 6")
    }
    val Autorenew: ImageVector by lazy {
        stroke("Autorenew", "M3 12a9 9 0 0 1 9 -9 9.75 9.75 0 0 1 6.74 2.74L21 8M21 3v5h-5M21 12a9 9 0 0 1 -9 9 9.75 9.75 0 0 1 -6.74 -2.74L3 16M8 16H3v5")
    }

    // ---- B ----
    val Back: ImageVector by lazy {
        stroke("Back", "M19 12H5M12 19l-7 -7 7 -7", autoMirror = true)
    }
    val BookCourseSchedule: ImageVector by lazy {
        stroke("BookCourseSchedule", "M12 7v14M3.5 18a1 1 0 0 1 -1 -1V4.5a1 1 0 0 1 1 -1H8a4 4 0 0 1 4 4 4 4 0 0 1 4 -4h4.5a1 1 0 0 1 1 1V17a1 1 0 0 1 -1 1H15a3 3 0 0 0 -3 3 3 3 0 0 0 -3 -3z", autoMirror = true)
    }
    val Bookmark: ImageVector by lazy {
        filled("Bookmark", "M18 4a2 2 0 0 0 -2 -2H8a2 2 0 0 0 -2 2v17l6 -4 6 4z")
    }
    val BookmarkAdded: ImageVector by lazy {
        stroke("BookmarkAdded", "M18 4a2 2 0 0 0 -2 -2H8a2 2 0 0 0 -2 2v17l6 -4 6 4zM9.5 9.5l2 2 3.5 -3.5")
    }
    val BookmarkBorder: ImageVector by lazy {
        stroke("BookmarkBorder", "M18 4a2 2 0 0 0 -2 -2H8a2 2 0 0 0 -2 2v17l6 -4 6 4z")
    }
    val BrokenImage: ImageVector by lazy {
        stroke("BrokenImage", "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v11a2.5 2.5 0 0 1 -2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5v-11A2.5 2.5 0 0 1 5.5 4zM12 4v3.5L9.5 10l2.5 2.5L9.5 15l2.5 2.5V20M5.8 8.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0")
    }

    // ---- C ----
    val CheckBox: ImageVector by lazy {
        stroke("CheckBox", "M8 3.5h8a4.5 4.5 0 0 1 4.5 4.5v8a4.5 4.5 0 0 1 -4.5 4.5H8a4.5 4.5 0 0 1 -4.5 -4.5V8A4.5 4.5 0 0 1 8 3.5zM8 12.2l2.7 2.7 5.3 -5.6")
    }
    val CheckBoxOutlineBlank: ImageVector by lazy {
        stroke("CheckBoxOutlineBlank", "M8 3.5h8a4.5 4.5 0 0 1 4.5 4.5v8a4.5 4.5 0 0 1 -4.5 4.5H8a4.5 4.5 0 0 1 -4.5 -4.5V8A4.5 4.5 0 0 1 8 3.5z")
    }
    val CheckCircle: ImageVector by lazy {
        stroke("CheckCircle", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M8.5 12.2l2.4 2.4 4.6 -4.8")
    }
    val ChevronBackward: ImageVector by lazy {
        stroke("ChevronBackward", "M15 6l-6 6 6 6")
    }
    val ChevronForward: ImageVector by lazy {
        stroke("ChevronForward", "M9 6l6 6 -6 6")
    }
    val CleaningServices: ImageVector by lazy {
        stroke("CleaningServices", "M20 4l-7.5 7.5M12.5 11.5L4.5 15a1.5 1.5 0 0 0 -.3 2.6l2.2 2.2a1.5 1.5 0 0 0 2.6 -.3l3.5 -8zM8 15l1.5 4M10.5 13.5l1.5 4")
    }
    val Clear: ImageVector by lazy {
        stroke("Clear", "M7 21l-4.3 -4.3a2.4 2.4 0 0 1 0 -3.4l9.6 -9.6a2.4 2.4 0 0 1 3.4 0l5.6 5.6a2.4 2.4 0 0 1 0 3.4L13 21M22 21H7M5 11l9 9")
    }
    val Close1: ImageVector by lazy {
        stroke("Close1", "M18 6L6 18M6 6l12 12")
    }
    val Cloud: ImageVector by lazy {
        stroke("Cloud", "M17.5 19H9a7 7 0 1 1 6.71 -9h1.79a4.5 4.5 0 1 1 0 9z")
    }
    val Code: ImageVector by lazy {
        stroke("Code", "M16 18l6 -6 -6 -6M8 6l-6 6 6 6")
    }
    val CollapseList: ImageVector by lazy {
        stroke("CollapseList", "M6 15l6 -6 6 6")
    }
    val Compress: ImageVector by lazy {
        stroke("Compress", "M4 12h16M12 3v6M9.5 6.5L12 9l2.5 -2.5M12 21v-6M9.5 17.5L12 15l2.5 2.5")
    }
    val Computer: ImageVector by lazy {
        stroke("Computer", "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v7a2.5 2.5 0 0 1 -2.5 2.5h-13A2.5 2.5 0 0 1 3 13.5v-7A2.5 2.5 0 0 1 5.5 4zM8 20.5h8M12 16v4.5")
    }
    val Contacts: ImageVector by lazy {
        stroke("Contacts", "M5 3h12a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2zM19 8h2M19 12h2M19 16h2M8.5 10a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0M6.5 17a4.5 4.5 0 0 1 9 0")
    }
    val Copy: ImageVector by lazy {
        stroke("Copy", "M10 8h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM16 8V6a2 2 0 0 0 -2 -2H6a2 2 0 0 0 -2 2v8a2 2 0 0 0 2 2h2")
    }

    // ---- D ----
    val Date: ImageVector by lazy {
        stroke("Date", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2zM8 3v4M16 3v4M3 10h18M8 14h1M12 14h1M16 14h1M8 17.5h1M12 17.5h1")
    }
    val Delete: ImageVector by lazy {
        stroke("Delete", "M4 6h16M9 6V4a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v2M18 6l-1 14a2 2 0 0 1 -2 2H9a2 2 0 0 1 -2 -2L6 6M10 11v6M14 11v6")
    }
    val DeleteOutline: ImageVector by lazy { Delete }
    val DigitalStatistics: ImageVector by lazy {
        stroke("DigitalStatistics", "M3 3v16a2 2 0 0 0 2 2h16M8 17v-4M13 17V9M18 17V5")
    }
    val Document: ImageVector by lazy {
        stroke("Document", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8zM14 3v5h5M9 13h6M9 17h4")
    }
    val Download: ImageVector by lazy {
        stroke("Download", "M21 15v4a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-4M7 10l5 5 5 -5M12 15V3")
    }

    // ---- E ----
    val Edit: ImageVector by lazy {
        stroke("Edit", "M17 3a2.83 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5 -5.5zM15 5l4 4")
    }
    val Error2: ImageVector by lazy {
        stroke("Error2", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 7.5V13M12 16.5v.01")
    }
    val ErrorCorrection: ImageVector by lazy {
        stroke("ErrorCorrection", "M3 18l4.5 -12L12 18M4.5 14h6M14 14.5l2.5 2.5 4.5 -5")
    }
    val EventAvailable: ImageVector by lazy {
        stroke("EventAvailable", "M6 5h12a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3H6a3 3 0 0 1 -3 -3V8a3 3 0 0 1 3 -3zM8 3v4M16 3v4M3 10h18M9 15l2 2 4 -4")
    }
    val ExpandLess: ImageVector by lazy {
        stroke("ExpandLess", "M6 15l6 -6 6 6")
    }
    val ExpandList: ImageVector by lazy {
        stroke("ExpandList", "M6 9l6 6 6 -6")
    }

    // ---- F ----
    val Favorites: ImageVector by lazy {
        stroke("Favorites", "M19 14c1.49 -1.46 3 -3.21 3 -5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0 -3 .5 -4.5 2 -1.5 -1.5 -2.74 -2 -4.5 -2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7z")
    }
    val FavoritesFill: ImageVector by lazy {
        filled("FavoritesFill", "M19 14c1.49 -1.46 3 -3.21 3 -5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0 -3 .5 -4.5 2 -1.5 -1.5 -2.74 -2 -4.5 -2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7z")
    }
    val Feedback: ImageVector by lazy {
        stroke("Feedback", "M21 6a2 2 0 0 0 -2 -2H5a2 2 0 0 0 -2 2v10a2 2 0 0 0 2 2h3v4l5 -4h6a2 2 0 0 0 2 -2zM12 8v4.5M12 15.5v.01")
    }
    val File: ImageVector by lazy {
        stroke("File", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8zM14 3v5h5", autoMirror = true)
    }
    val Folder: ImageVector by lazy {
        stroke("Folder", "M3 7.5A2.5 2.5 0 0 1 5.5 5H9l2 2h7.5A2.5 2.5 0 0 1 21 9.5v7A2.5 2.5 0 0 1 18.5 19h-13A2.5 2.5 0 0 1 3 16.5z")
    }
    val FormatListBulleted: ImageVector by lazy {
        stroke("FormatListBulleted", "M3 6a1 1 0 1 0 2 0a1 1 0 1 0 -2 0M3 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0M3 18a1 1 0 1 0 2 0a1 1 0 1 0 -2 0M9 6h11M9 12h11M9 18h11", autoMirror = true)
    }
    val Forward: ImageVector by lazy {
        stroke("Forward", "M4 19c0 -7 5 -11 12 -11h4M16 4l4 4 -4 4", autoMirror = true)
    }
    val FullScreen: ImageVector by lazy {
        stroke("FullScreen", "M8 3H5a2 2 0 0 0 -2 2v3M21 8V5a2 2 0 0 0 -2 -2h-3M3 16v3a2 2 0 0 0 2 2h3M16 21h3a2 2 0 0 0 2 -2v-3")
    }
    val FullscreenExit: ImageVector by lazy {
        stroke("FullscreenExit", "M8 3v3a2 2 0 0 1 -2 2H3M21 8h-3a2 2 0 0 1 -2 -2V3M3 16h3a2 2 0 0 1 2 2v3M16 21v-3a2 2 0 0 1 2 -2h3")
    }

    // ---- G ----
    val GlobalVpn: ImageVector by lazy {
        stroke("GlobalVpn", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M3 12h18M12 3a13 13 0 0 0 0 18 13 13 0 0 0 0 -18")
    }
    val GridView: ImageVector by lazy {
        stroke("GridView", "M5.5 3h3A2.5 2.5 0 0 1 11 5.5v3A2.5 2.5 0 0 1 8.5 11h-3A2.5 2.5 0 0 1 3 8.5v-3A2.5 2.5 0 0 1 5.5 3zM15.5 3h3A2.5 2.5 0 0 1 21 5.5v3A2.5 2.5 0 0 1 18.5 11h-3A2.5 2.5 0 0 1 13 8.5v-3A2.5 2.5 0 0 1 15.5 3zM5.5 13h3a2.5 2.5 0 0 1 2.5 2.5v3A2.5 2.5 0 0 1 8.5 21h-3A2.5 2.5 0 0 1 3 18.5v-3A2.5 2.5 0 0 1 5.5 13zM15.5 13h3a2.5 2.5 0 0 1 2.5 2.5v3a2.5 2.5 0 0 1 -2.5 2.5h-3a2.5 2.5 0 0 1 -2.5 -2.5v-3a2.5 2.5 0 0 1 2.5 -2.5z")
    }

    // ---- H ----
    val HapticIntensity: ImageVector by lazy {
        stroke("HapticIntensity", "M10.5 4h3A2 2 0 0 1 15.5 6v12a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2V6a2 2 0 0 1 2 -2zM2.5 9.5v5M21.5 9.5v5M5 7v10M19 7v10")
    }
    val Hide: ImageVector by lazy {
        stroke("Hide", "M10.73 5.08A10.43 10.43 0 0 1 12 5c7 0 10 7 10 7a13.16 13.16 0 0 1 -1.67 2.68M6.61 6.61A13.53 13.53 0 0 0 2 12s3 7 10 7a9.74 9.74 0 0 0 5.39 -1.61M14.12 14.12a3 3 0 1 1 -4.24 -4.24M2 2l20 20")
    }
    val HighQuality: ImageVector by lazy {
        stroke("HighQuality", "M6.5 4h11A3.5 3.5 0 0 1 21 7.5v9a3.5 3.5 0 0 1 -3.5 3.5h-11A3.5 3.5 0 0 1 3 16.5v-9A3.5 3.5 0 0 1 6.5 4zM7 8.5v7M11 8.5v7M7 12h4M13.5 11.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0M17.3 13.3l1.7 1.7")
    }

    // ---- I ----
    val Image: ImageVector by lazy {
        stroke("Image", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2zM7 8.5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0M21 15l-4.5 -4.5L6 21")
    }
    val Import: ImageVector by lazy {
        stroke("Import", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8zM14 3v5h5M12 11v6M9.5 14.5L12 17l2.5 -2.5")
    }
    val Info: ImageVector by lazy {
        stroke("Info", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 11v5.5M12 7.8v.01")
    }

    // ---- K ----
    val Key: ImageVector by lazy {
        stroke("Key", "M3 16a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M10.4 12.6L20.5 2.5M15.5 7.5l3 3M18 5l2.5 2.5")
    }
    val Keyboard: ImageVector by lazy {
        stroke("Keyboard", "M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H4a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2zM6 10h.01M10 10h.01M14 10h.01M18 10h.01M8 14h8")
    }

    // ---- L ----
    val Layers: ImageVector by lazy {
        stroke("Layers", "M12 3L3 7.5 12 12l9 -4.5zM3 12l9 4.5 9 -4.5M3 16.5l9 4.5 9 -4.5")
    }
    val Leaderboard: ImageVector by lazy {
        stroke("Leaderboard", "M4 20v-8h4v8M10 20V4h4v16M16 20v-6h4v6M3 20h18")
    }
    val Lightbulb: ImageVector by lazy {
        stroke("Lightbulb", "M9 18h6M10 21h4M12 3a6 6 0 0 0 -4 10.5c.7 .7 1 1.6 1 2.5h6c0 -.9 .3 -1.8 1 -2.5A6 6 0 0 0 12 3z")
    }
    val ListView: ImageVector by lazy {
        layered(
            "ListView",
            fill = "M2.8 6a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0M2.8 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0M2.8 18a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0",
            stroke = "M9 6h11M9 12h11M9 18h11",
            autoMirror = true,
        )
    }
    val Location: ImageVector by lazy {
        stroke("Location", "M20 10c0 6 -8 12 -8 12s-8 -6 -8 -12a8 8 0 0 1 16 0zM9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    }
    val Lock: ImageVector by lazy {
        stroke("Lock", "M7 10.5h10a2.5 2.5 0 0 1 2.5 2.5v5.5a2.5 2.5 0 0 1 -2.5 2.5H7a2.5 2.5 0 0 1 -2.5 -2.5V13A2.5 2.5 0 0 1 7 10.5zM8 10.5V7a4 4 0 0 1 8 0v3.5M12 14.5v2.5")
    }
    val Login: ImageVector by lazy {
        stroke("Login", "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-4M10 17l5 -5 -5 -5M15 12H3", autoMirror = true)
    }
    val Logout: ImageVector by lazy {
        stroke("Logout", "M9 21H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2h4M16 17l5 -5 -5 -5M21 12H9", autoMirror = true)
    }

    // ---- M ----
    val Maintenance: ImageVector by lazy {
        stroke("Maintenance", "M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77 -3.77a6 6 0 0 1 -7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1 -3 -3l6.91 -6.91a6 6 0 0 1 7.94 -7.94l-3.76 3.76z")
    }
    val MemoryFunction: ImageVector by lazy {
        stroke("MemoryFunction", "M8 5h8a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3H8a3 3 0 0 1 -3 -3V8a3 3 0 0 1 3 -3zM9 2.5V5M15 2.5V5M9 19v2.5M15 19v2.5M2.5 9H5M2.5 15H5M19 9h2.5M19 15h2.5M8 12h2l1.5 -3 2 6 1.5 -3h1")
    }
    val Mic: ImageVector by lazy {
        stroke("Mic", "M12 2a3 3 0 0 0 -3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0 -3 -3zM19 10v2a7 7 0 0 1 -14 0v-2M12 19v3")
    }
    val More: ImageVector by lazy {
        filled("More", "M3.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0M17.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0")
    }
    val MoreConnections: ImageVector by lazy {
        stroke("MoreConnections", "M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0M3 5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M17 5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M3 19a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M17 19a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M10.2 10.2L6.5 6.5M13.8 10.2l3.7 -3.7M10.2 13.8L6.5 17.5M13.8 13.8l3.7 3.7")
    }
    val MoveFile: ImageVector by lazy {
        stroke("MoveFile", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8zM14 3v5h5M9 14h6M12.5 11.5L15 14l-2.5 2.5", autoMirror = true)
    }
    val MultiSelect: ImageVector by lazy {
        stroke("MultiSelect", "M3 6l2 2 4 -4M3 15l2 2 4 -4M13 6h8M13 12h8M13 18h8")
    }
    val Music1: ImageVector by lazy {
        stroke("Music1", "M9 18V5l11 -2v13M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M14 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    }
    val MyDevice: ImageVector by lazy {
        stroke("MyDevice", "M9 2.5h6A2.5 2.5 0 0 1 17.5 5v14a2.5 2.5 0 0 1 -2.5 2.5H9A2.5 2.5 0 0 1 6.5 19V5A2.5 2.5 0 0 1 9 2.5zM11 18h2")
    }

    // ---- N ----
    val NavigateBefore: ImageVector by lazy {
        stroke("NavigateBefore", "M14.5 5.5L8 12l6.5 6.5", autoMirror = true)
    }
    val NavigateNext: ImageVector by lazy {
        stroke("NavigateNext", "M9.5 5.5L16 12l-6.5 6.5", autoMirror = true)
    }
    val NetworkCheck: ImageVector by lazy {
        stroke("NetworkCheck", "M2.5 8.5a13 13 0 0 1 19 0M5.5 12a8.5 8.5 0 0 1 13 0M9 16.5l2.5 2.5L18 12.5")
    }
    val NewMessage: ImageVector by lazy {
        stroke("NewMessage", "M21 6a2 2 0 0 0 -2 -2H5a2 2 0 0 0 -2 2v10a2 2 0 0 0 2 2h3v4l5 -4h6a2 2 0 0 0 2 -2zM12 8v6M9 11h6")
    }
    val NextForward: ImageVector by lazy {
        filled("NextForward", "M5.5 6.2v11.6a1 1 0 0 0 1.6 .8l7.4 -5.8a1 1 0 0 0 0 -1.6L7.1 5.4a1 1 0 0 0 -1.6 .8zM13.5 6.2v11.6a1 1 0 0 0 1.6 .8l6.4 -5.8a1 1 0 0 0 0 -1.6l-6.4 -5.8a1 1 0 0 0 -1.6 .8z")
    }
    val NoNetwork1: ImageVector by lazy {
        stroke("NoNetwork1", "M12 20h.01M8.5 16.5a5 5 0 0 1 7 0M2 8.82a15 15 0 0 1 4.17 -2.65M10.66 5c4.01 -.36 8.14 .9 11.34 3.76M16.85 11.25a10.78 10.78 0 0 1 2.22 1.68M5 12.86a10.8 10.8 0 0 1 5.17 -2.69M2 2l20 20")
    }
    val Notes: ImageVector by lazy {
        stroke("Notes", "M16 3H5a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h9l7 -7V5a2 2 0 0 0 -2 -2zM15 21v-5a2 2 0 0 1 2 -2h4M7 8h8M7 12h5", autoMirror = true)
    }
    val Notifications: ImageVector by lazy {
        stroke("Notifications", "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3 -2 3 -9M10.3 21a1.94 1.94 0 0 0 3.4 0")
    }

    // ---- O ----
    val Ok: ImageVector by lazy {
        stroke("Ok", "M20 6L9 17l-5 -5")
    }
    val OpenInFull: ImageVector by lazy {
        stroke("OpenInFull", "M15 3h6v6M9 21H3v-6M21 3l-7 7M3 21l7 -7")
    }
    val OpenInNew: ImageVector by lazy {
        stroke("OpenInNew", "M15 3h6v6M10 14L21 3M18 13v6a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2h6", autoMirror = true)
    }

    // ---- P ----
    val Palette: ImageVector by lazy {
        layered(
            "Palette",
            fill = "M6.2 10.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0M8.2 7a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0M12.2 6.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0M15.7 10.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0",
            stroke = "M12 22a1 1 0 0 1 0 -20 10 9 0 0 1 10 9 5 5 0 0 1 -5 5h-2.25a1.75 1.75 0 0 0 -1.4 2.8l.3 .4a1.75 1.75 0 0 1 -1.4 2.8z",
        )
    }
    val Paste: ImageVector by lazy {
        stroke("Paste", "M9 2h6a1 1 0 0 1 1 1v2a1 1 0 0 1 -1 1H9a1 1 0 0 1 -1 -1V3a1 1 0 0 1 1 -1zM16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2V6a2 2 0 0 1 2 -2h2M9 11h6M9 15h4")
    }
    val Pause: ImageVector by lazy {
        filled("Pause", "M8 4.5h1A1.5 1.5 0 0 1 10.5 6v12a1.5 1.5 0 0 1 -1.5 1.5H8A1.5 1.5 0 0 1 6.5 18V6A1.5 1.5 0 0 1 8 4.5zM15 4.5h1a1.5 1.5 0 0 1 1.5 1.5v12a1.5 1.5 0 0 1 -1.5 1.5h-1a1.5 1.5 0 0 1 -1.5 -1.5V6A1.5 1.5 0 0 1 15 4.5z")
    }
    val Person: ImageVector by lazy {
        stroke("Person", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M4.5 20.5a7.5 7.5 0 0 1 15 0")
    }
    val PersonAdd: ImageVector by lazy {
        stroke("PersonAdd", "M6 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M3 20.5a7 7 0 0 1 14 0M19 8v6M16 11h6")
    }
    val PersonRemove: ImageVector by lazy {
        stroke("PersonRemove", "M6 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M3 20.5a7 7 0 0 1 14 0M16 11h6")
    }
    val Phone: ImageVector by lazy {
        stroke("Phone", "M22 16.92v3a2 2 0 0 1 -2.18 2 19.79 19.79 0 0 1 -8.63 -3.07 19.5 19.5 0 0 1 -6 -6 19.79 19.79 0 0 1 -3.07 -8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1 -.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27 -1.27a2 2 0 0 1 2.11 -.45 12.84 12.84 0 0 0 2.81 .7A2 2 0 0 1 22 16.92z")
    }
    val Play: ImageVector by lazy {
        filled("Play", "M7 4.8v14.4a1.5 1.5 0 0 0 2.3 1.27l11 -7.2a1.5 1.5 0 0 0 0 -2.54l-11 -7.2A1.5 1.5 0 0 0 7 4.8z")
    }
    val Processor: ImageVector by lazy {
        stroke("Processor", "M8 5h8a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3H8a3 3 0 0 1 -3 -3V8a3 3 0 0 1 3 -3zM9 2.5V5M15 2.5V5M9 19v2.5M15 19v2.5M2.5 9H5M2.5 15H5M19 9h2.5M19 15h2.5M10.7 9.5h2.6a1.2 1.2 0 0 1 1.2 1.2v2.6a1.2 1.2 0 0 1 -1.2 1.2h-2.6a1.2 1.2 0 0 1 -1.2 -1.2v-2.6a1.2 1.2 0 0 1 1.2 -1.2z")
    }
    val Prohibit: ImageVector by lazy {
        stroke("Prohibit", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M5.6 5.6l12.8 12.8")
    }

    // ---- R ----
    val Refresh: ImageVector by lazy {
        stroke("Refresh", "M21 12a9 9 0 1 1 -2.64 -6.36L21 8M21 3v5h-5")
    }
    val Remove2: ImageVector by lazy {
        stroke("Remove2", "M5 12h14")
    }
    val Replace: ImageVector by lazy {
        stroke("Replace", "M4 8h11M12 5l3 3 -3 3M20 16H9M12 13l-3 3 3 3")
    }
    val Report: ImageVector by lazy {
        stroke("Report", "M8.2 3h7.6L21 8.2v7.6L15.8 21H8.2L3 15.8V8.2zM12 8v5M12 16.5v.01")
    }
    val Reset: ImageVector by lazy {
        stroke("Reset", "M3 12a9 9 0 1 0 2.64 -6.36L3 8M3 3v5h5")
    }
    val Rocket: ImageVector by lazy {
        stroke("Rocket", "M4.5 16.5c-1.5 1.26 -2 5 -2 5s3.74 -.5 5 -2c.71 -.84 .7 -2.13 -.09 -2.91a2.18 2.18 0 0 0 -2.91 -.09zM12 15l-3 -3a22 22 0 0 1 2 -3.95A12.88 12.88 0 0 1 22 2c0 2.72 -.78 7.5 -6 11a22.35 22.35 0 0 1 -4 2zM9 12H4s.55 -3.03 2 -4c1.62 -1.08 5 0 5 0M12 15v5s3.03 -.55 4 -2c1.08 -1.62 0 -5 0 -5")
    }
    val Router: ImageVector by lazy {
        stroke("Router", "M5.5 13h13a2.5 2.5 0 0 1 2.5 2.5v3a2.5 2.5 0 0 1 -2.5 2.5h-13A2.5 2.5 0 0 1 3 18.5v-3A2.5 2.5 0 0 1 5.5 13zM7 13V6M17 13V6M7 3.5v.01M17 3.5v.01M7 17h1M11 17h1M15 17h1")
    }

    // ---- S ----
    val Scan: ImageVector by lazy {
        stroke("Scan", "M3 8V5a2 2 0 0 1 2 -2h3M16 3h3a2 2 0 0 1 2 2v3M21 16v3a2 2 0 0 1 -2 2h-3M8 21H5a2 2 0 0 1 -2 -2v-3M4 12h16")
    }
    val Schedule: ImageVector by lazy {
        stroke("Schedule", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 7v5l3.5 2")
    }
    val Schema: ImageVector by lazy {
        stroke("Schema", "M10.5 3h3A1.5 1.5 0 0 1 15 4.5v2A1.5 1.5 0 0 1 13.5 8h-3A1.5 1.5 0 0 1 9 6.5v-2A1.5 1.5 0 0 1 10.5 3zM4.5 16h3A1.5 1.5 0 0 1 9 17.5v2A1.5 1.5 0 0 1 7.5 21h-3A1.5 1.5 0 0 1 3 19.5v-2A1.5 1.5 0 0 1 4.5 16zM16.5 16h3a1.5 1.5 0 0 1 1.5 1.5v2a1.5 1.5 0 0 1 -1.5 1.5h-3a1.5 1.5 0 0 1 -1.5 -1.5v-2a1.5 1.5 0 0 1 1.5 -1.5zM12 8v4M6 16v-2a1 1 0 0 1 1 -1h10a1 1 0 0 1 1 1v2")
    }
    val ScreenCapture: ImageVector by lazy {
        stroke("ScreenCapture", "M3 8V5a2 2 0 0 1 2 -2h3M16 3h3a2 2 0 0 1 2 2v3M21 16v3a2 2 0 0 1 -2 2h-3M8 21H5a2 2 0 0 1 -2 -2v-3M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    }
    val Search: ImageVector by lazy {
        stroke("Search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M16.2 16.2L20.5 20.5")
    }
    val SearchBoxClear: ImageVector by lazy {
        stroke("SearchBoxClear", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M15 9l-6 6M9 9l6 6")
    }
    val Security2: ImageVector by lazy {
        stroke("Security2", "M20 13c0 5 -3.5 7.5 -7.66 8.95a1 1 0 0 1 -.67 -.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1 -1c2 0 4.5 -1.2 6.24 -2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1zM9 12l2 2 4 -4")
    }
    val Send: ImageVector by lazy {
        stroke("Send", "M22 2L11 13M22 2l-7 20 -4 -9 -9 -4z", autoMirror = true)
    }
    val Settings: ImageVector by lazy {
        stroke("Settings", "M12.22 2h-.44a2 2 0 0 0 -2 2v.18a2 2 0 0 1 -1 1.73l-.43 .25a2 2 0 0 1 -2 0l-.15 -.08a2 2 0 0 0 -2.73 .73l-.22 .38a2 2 0 0 0 .73 2.73l.15 .1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1 -1 1.74l-.15 .09a2 2 0 0 0 -.73 2.73l.22 .38a2 2 0 0 0 2.73 .73l.15 -.08a2 2 0 0 1 2 0l.43 .25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2 -2v-.18a2 2 0 0 1 1 -1.73l.43 -.25a2 2 0 0 1 2 0l.15 .08a2 2 0 0 0 2.73 -.73l.22 -.39a2 2 0 0 0 -.73 -2.73l-.15 -.08a2 2 0 0 1 -1 -1.74v-.5a2 2 0 0 1 1 -1.74l.15 -.09a2 2 0 0 0 .73 -2.73l-.22 -.38a2 2 0 0 0 -2.73 -.73l-.15 .08a2 2 0 0 1 -2 0l-.43 -.25a2 2 0 0 1 -1 -1.73V4a2 2 0 0 0 -2 -2zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    }
    val Share: ImageVector by lazy {
        stroke("Share", "M18 5a3 3 0 1 0 0 6a3 3 0 1 0 0 -6zM6 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6zM18 16a3 3 0 1 0 0 6a3 3 0 1 0 0 -6zM8.7 13.5l6.6 3.9M15.3 6.6l-6.6 3.9")
    }
    val SharedMembers: ImageVector by lazy {
        stroke("SharedMembers", "M16 21v-2a4 4 0 0 0 -4 -4H6a4 4 0 0 0 -4 4v2M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M22 21v-2a4 4 0 0 0 -3 -3.87M16 3.13a4 4 0 0 1 0 7.75")
    }
    val Shield: ImageVector by lazy {
        stroke("Shield", "M12 3L4.5 6v5.5c0 4.6 3.1 8.2 7.5 9.8 4.4 -1.6 7.5 -5.2 7.5 -9.8V6z")
    }
    val Show: ImageVector by lazy {
        stroke("Show", "M2 12s3.5 -7 10 -7 10 7 10 7 -3.5 7 -10 7 -10 -7 -10 -7zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    }
    val Sidebar: ImageVector by lazy {
        stroke("Sidebar", "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v11a2.5 2.5 0 0 1 -2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5v-11A2.5 2.5 0 0 1 5.5 4zM9 4v16", autoMirror = true)
    }
    val SmallWindow: ImageVector by lazy {
        layered(
            "SmallWindow",
            fill = "M13.2 12.5h3.6a1.2 1.2 0 0 1 1.2 1.2v2.6a1.2 1.2 0 0 1 -1.2 1.2h-3.6a1.2 1.2 0 0 1 -1.2 -1.2v-2.6a1.2 1.2 0 0 1 1.2 -1.2z",
            stroke = "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v11a2.5 2.5 0 0 1 -2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5v-11A2.5 2.5 0 0 1 5.5 4z",
        )
    }
    val Sort1: ImageVector by lazy {
        stroke("Sort1", "M3 6h18M6 12h12M10 18h4", autoMirror = true)
    }
    val Storage: ImageVector by lazy {
        stroke("Storage", "M5 3.5h14A2 2 0 0 1 21 5.5v1a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-1a2 2 0 0 1 2 -2zM5 9.5h14a2 2 0 0 1 2 2v1a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-1a2 2 0 0 1 2 -2zM5 15.5h14a2 2 0 0 1 2 2v1a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-1a2 2 0 0 1 2 -2zM7 6h.01M7 12h.01M7 18h.01")
    }
    val Store: ImageVector by lazy {
        stroke("Store", "M4.5 4h15l1.5 5H3zM3 9a2.25 2.25 0 0 0 4.5 0M7.5 9a2.25 2.25 0 0 0 4.5 0M12 9a2.25 2.25 0 0 0 4.5 0M16.5 9a2.25 2.25 0 0 0 4.5 0M4.5 12v6.5a2 2 0 0 0 2 2h11a2 2 0 0 0 2 -2V12M9.5 20.5V16h5v4.5")
    }
    val SwapHoriz: ImageVector by lazy {
        stroke("SwapHoriz", "M3.5 8h17M16.5 4l4 4 -4 4M20.5 16h-17M7.5 12l-4 4 4 4")
    }
    val SwapVert: ImageVector by lazy {
        stroke("SwapVert", "M8 3.5v17M4 16.5l4 4 4 -4M16 20.5v-17M12 7.5l4 -4 4 4")
    }

    // ---- T ----
    val TakePhoto: ImageVector by lazy {
        stroke("TakePhoto", "M5.5 7.5h1.8l1.5 -2.5h6.4l1.5 2.5h1.8A2 2 0 0 1 21.5 9.5v8a2 2 0 0 1 -2 2h-15a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM8.5 13.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0")
    }
    val Tasks: ImageVector by lazy {
        stroke("Tasks", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M8.5 12l2.5 2.5 4.5 -5")
    }
    val Tune: ImageVector by lazy {
        stroke("Tune", "M21 4h-7M10 4H3M21 12h-9M8 12H3M21 20h-5M12 20H3M14 2v4M8 10v4M16 18v4")
    }

    // ---- U ----
    val Undo: ImageVector by lazy {
        stroke("Undo", "M20 19c0 -7 -5 -11 -12 -11H4M8 4L4 8l4 4", autoMirror = true)
    }

    // ---- V ----
    val Videocam: ImageVector by lazy {
        stroke("Videocam", "M5.5 6h7A3 3 0 0 1 15.5 9v6a3 3 0 0 1 -3 3h-7a3 3 0 0 1 -3 -3V9a3 3 0 0 1 3 -3zM15.5 10.5l5.5 -3v9l-5.5 -3z")
    }
    val VolumeOff: ImageVector by lazy {
        stroke("VolumeOff", "M11 4.7a.7 .7 0 0 0 -1.2 -.5L5.6 8H3a1 1 0 0 0 -1 1v6a1 1 0 0 0 1 1h2.6l4.2 3.8a.7 .7 0 0 0 1.2 -.5zM16 9l5 6M21 9l-5 6", autoMirror = true)
    }
    val VolumeUp: ImageVector by lazy {
        stroke("VolumeUp", "M11 4.7a.7 .7 0 0 0 -1.2 -.5L5.6 8H3a1 1 0 0 0 -1 1v6a1 1 0 0 0 1 1h2.6l4.2 3.8a.7 .7 0 0 0 1.2 -.5zM15.5 8.5a5 5 0 0 1 0 7M18.5 5.5a9 9 0 0 1 0 13", autoMirror = true)
    }

    // ---- W ----
    val Waiting: ImageVector by lazy {
        stroke("Waiting", "M5 22h14M5 2h14M17 22v-4.17a2 2 0 0 0 -.59 -1.42L12 12l-4.41 4.41A2 2 0 0 0 7 17.83V22M7 2v4.17a2 2 0 0 0 .59 1.42L12 12l4.41 -4.41A2 2 0 0 0 17 6.17V2")
    }
    val Warning: ImageVector by lazy {
        stroke("Warning", "M10.3 4.2L2.6 17.5A2 2 0 0 0 4.3 20.5h15.4a2 2 0 0 0 1.7 -3L13.7 4.2a2 2 0 0 0 -3.4 0zM12 9v4.5M12 16.8v.01")
    }
    val Widget: ImageVector by lazy {
        stroke("Widget", "M5.5 3h3A2.5 2.5 0 0 1 11 5.5v3A2.5 2.5 0 0 1 8.5 11h-3A2.5 2.5 0 0 1 3 8.5v-3A2.5 2.5 0 0 1 5.5 3zM15.5 3h3A2.5 2.5 0 0 1 21 5.5v3A2.5 2.5 0 0 1 18.5 11h-3A2.5 2.5 0 0 1 13 8.5v-3A2.5 2.5 0 0 1 15.5 3zM5.5 13h3a2.5 2.5 0 0 1 2.5 2.5v3A2.5 2.5 0 0 1 8.5 21h-3A2.5 2.5 0 0 1 3 18.5v-3A2.5 2.5 0 0 1 5.5 13zM13 17a4 4 0 1 0 8 0a4 4 0 1 0 -8 0")
    }
    val Wlan: ImageVector by lazy {
        stroke("Wlan", "M12 20h.01M2 8.82a15 15 0 0 1 20 0M5 12.86a10 10 0 0 1 14 0M8.5 16.43a5 5 0 0 1 7 0")
    }
}
