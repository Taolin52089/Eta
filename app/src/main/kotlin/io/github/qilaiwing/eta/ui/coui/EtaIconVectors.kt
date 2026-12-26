package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Eta 鍥炬爣鐭㈤噺搴擄紙绾� [ImageVector]锛屼笉渚濊禆 Composable 涓婁笅鏂囷級銆俓n *
 * 璁捐瑙勮寖锛歕n * - 24脳24 viewport锛涗富浣撳厜瀛﹀昂瀵哥粺涓�绾� 16鈥�19.5 鍗曚綅锛岃瑙夐噸蹇冨眳涓紱
 * - 鎻忚竟璺緞缁熶竴 2dp銆丷ound 绔附銆丷ound 杩炴帴锛沑n * - 浠呭湪鎴愬鐘舵�佸浘鏍囦笌濯掍綋鎺у埗涓娇鐢ㄥ疄蹇冨～鍏咃紱
 * - 鎴愬鍥炬爣鍏辩敤杞粨锛屾柟鍚戣涔夊浘鏍囧惎鐢� `autoMirror`锛沑n * - 閫犲瀷閬靛惊 Lucide / COUI锛圕olorOS 17锛夊渾娑︾嚎鏉¤瑷�锛屼笉寮曠敤 Material Icons銆俓n */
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
        stroke("AccountCircle", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 8.917 9.431 a 3.083 3.083 0 1 0 6.167 0 a 3.083 3.083 0 1 0 -6.167 0 M 6.347 18.681 a 5.653 5.653 0 0 1 11.306 0")
    }
    val AccountTree: ImageVector by lazy {
        stroke("AccountTree", "M 9.889 2.5 h 4.222 a 1.583 1.583 0 0 1 1.583 1.583 v 2.111 A 1.583 1.583 0 0 1 14.111 7.778 h -4.222 a 1.583 1.583 0 0 1 -1.583 -1.583 v -2.111 A 1.583 1.583 0 0 1 9.889 2.5 z M 4.083 16.222 h 3.167 A 1.583 1.583 0 0 1 8.833 17.806 v 2.111 A 1.583 1.583 0 0 1 7.25 21.5 h -3.167 A 1.583 1.583 0 0 1 2.5 19.917 v -2.111 A 1.583 1.583 0 0 1 4.083 16.222 z M 16.75 16.222 h 3.167 a 1.583 1.583 0 0 1 1.583 1.583 v 2.111 a 1.583 1.583 0 0 1 -1.583 1.583 h -3.167 a 1.583 1.583 0 0 1 -1.583 -1.583 v -2.111 a 1.583 1.583 0 0 1 1.583 -1.583 z M 12 7.778 v 4.222 M 5.667 16.222 v -2.111 a 2.111 2.111 0 0 1 2.111 -2.111 h 8.444 a 2.111 2.111 0 0 1 2.111 2.111 v 2.111")
    }
    val Add: ImageVector by lazy {
        stroke("Add", "M 12 3.75 v 16.5 M 3.75 12 h 16.5")
    }
    val AddFolder: ImageVector by lazy {
        stroke("AddFolder", "M 2.5 7.25 A 2.639 2.639 0 0 1 5.139 4.611 H 8.833 l 2.111 2.111 h 7.917 A 2.639 2.639 0 0 1 21.5 9.361 v 7.389 A 2.639 2.639 0 0 1 18.861 19.389 h -13.722 A 2.639 2.639 0 0 1 2.5 16.75 z M 12 10.417 v 5.278 M 9.361 13.056 h 5.278")
    }
    val Ai: ImageVector by lazy {
        layered(
            "Ai",
            fill = "M 18.5 4 l 0.8 2.2 l 2.2 0.8 l -2.2 0.8 l -0.8 2.2 l -0.8 -2.2 l -2.2 -0.8 l 2.2 -0.8 z",
            stroke = "M 10 5 l 2.1 5.4 l 5.4 2.1 l -5.4 2.1 L 10 20 l -2.1 -5.4 L 2.5 12.5 l 5.4 -2.1 z",
        )
    }
    val AiWriting: ImageVector by lazy {
        stroke("AiWriting", "M 4.41 7.176 h 6.685 M 4.41 11.951 h 3.82 M 16.824 3.356 a 2.703 2.703 0 1 1 3.82 3.82 L 7.752 20.068 L 2.5 21.5 l 1.432 -5.252 z M 14.914 5.266 l 3.82 3.82")
    }
    val Alarm: ImageVector by lazy {
        stroke("Alarm", "M 4 12.75 a 8 8 0 1 0 16 0 a 8 8 0 1 0 -16 0 M 12 8.75 v 4 l 2.5 1.5 M 5 2.75 L 2.5 5.25 M 19 2.75 l 2.5 2.5 M 7 19.25 L 5.8 21.25 M 17 19.25 l 1.2 2")
    }
    val Annotation: ImageVector by lazy {
        stroke("Annotation", "M 21.5 4.611 a 2.111 2.111 0 0 0 -2.111 -2.111 H 4.611 a 2.111 2.111 0 0 0 -2.111 2.111 v 10.556 a 2.111 2.111 0 0 0 2.111 2.111 h 3.167 v 4.222 l 5.278 -4.222 h 6.333 a 2.111 2.111 0 0 0 2.111 -2.111 z M 6.722 7.778 h 10.556 M 6.722 12 h 6.333", autoMirror = true)
    }
    val ArrowDown: ImageVector by lazy {
        stroke("ArrowDown", "M 3 7.5 l 9 9 l 9 -9")
    }
    val ArrowUp: ImageVector by lazy {
        stroke("ArrowUp", "M 3 16.5 l 9 -9 l 9 9")
    }
    val Autorenew: ImageVector by lazy {
        stroke("Autorenew", "M 2.5 12 a 9.5 9.5 0 0 1 9.5 -9.5 a 10.292 10.292 0 0 1 7.114 2.892 L 21.5 7.778 M 21.5 2.5 v 5.278 h -5.278 M 21.5 12 a 9.5 9.5 0 0 1 -9.5 9.5 a 10.292 10.292 0 0 1 -7.114 -2.892 L 2.5 16.222 M 7.778 16.222 H 2.5 v 5.278")
    }
    // ---- B ----
    val Back: ImageVector by lazy {
        stroke("Back", "M 21.5 12 H 2.5 M 12 21.5 l -9.5 -9.5 l 9.5 -9.5", autoMirror = true)
    }
    val BookCourseSchedule: ImageVector by lazy {
        stroke("BookCourseSchedule", "M 12 6.75 v 14 M 3.5 17.75 a 1 1 0 0 1 -1 -1 V 4.25 a 1 1 0 0 1 1 -1 H 8 a 4 4 0 0 1 4 4 a 4 4 0 0 1 4 -4 h 4.5 a 1 1 0 0 1 1 1 V 16.75 a 1 1 0 0 1 -1 1 H 15 a 3 3 0 0 0 -3 3 a 3 3 0 0 0 -3 -3 z", autoMirror = true)
    }
    val Bookmark: ImageVector by lazy {
        filled("Bookmark", "M 18 4.5 a 2 2 0 0 0 -2 -2 H 8 a 2 2 0 0 0 -2 2 v 17 l 6 -4 l 6 4 z")
    }
    val BookmarkAdded: ImageVector by lazy {
        stroke("BookmarkAdded", "M 18 4.5 a 2 2 0 0 0 -2 -2 H 8 a 2 2 0 0 0 -2 2 v 17 l 6 -4 l 6 4 z M 9.5 10 l 2 2 l 3.5 -3.5")
    }
    val BookmarkBorder: ImageVector by lazy {
        stroke("BookmarkBorder", "M 18 4.5 a 2 2 0 0 0 -2 -2 H 8 a 2 2 0 0 0 -2 2 v 17 l 6 -4 l 6 4 z")
    }
    val BrokenImage: ImageVector by lazy {
        stroke("BrokenImage", "M 5.139 3.556 h 13.722 A 2.639 2.639 0 0 1 21.5 6.194 v 11.611 a 2.639 2.639 0 0 1 -2.639 2.639 h -13.722 A 2.639 2.639 0 0 1 2.5 17.806 v -11.611 A 2.639 2.639 0 0 1 5.139 3.556 z M 12 3.556 v 3.694 L 9.361 9.889 l 2.639 2.639 L 9.361 15.167 l 2.639 2.639 V 20.444 M 5.456 8.306 a 1.267 1.267 0 1 0 2.533 0 a 1.267 1.267 0 1 0 -2.533 0")
    }
    // ---- C ----
    val CheckBox: ImageVector by lazy {
        stroke("CheckBox", "M 7.882 3.25 h 8.235 a 4.632 4.632 0 0 1 4.632 4.632 v 8.235 a 4.632 4.632 0 0 1 -4.632 4.632 H 7.882 a 4.632 4.632 0 0 1 -4.632 -4.632 V 7.882 A 4.632 4.632 0 0 1 7.882 3.25 z M 7.882 12.206 l 2.779 2.779 l 5.456 -5.765")
    }
    val CheckBoxOutlineBlank: ImageVector by lazy {
        stroke("CheckBoxOutlineBlank", "M 7.882 3.25 h 8.235 a 4.632 4.632 0 0 1 4.632 4.632 v 8.235 a 4.632 4.632 0 0 1 -4.632 4.632 H 7.882 a 4.632 4.632 0 0 1 -4.632 -4.632 V 7.882 A 4.632 4.632 0 0 1 7.882 3.25 z")
    }
    val CheckCircle: ImageVector by lazy {
        stroke("CheckCircle", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 8.403 12.206 l 2.467 2.467 l 4.728 -4.933")
    }
    val ChevronBackward: ImageVector by lazy {
        stroke("ChevronBackward", "M 16.5 3 l -9 9 l 9 9")
    }
    val ChevronForward: ImageVector by lazy {
        stroke("ChevronForward", "M 7.5 3 l 9 9 l -9 9")
    }
    val CleaningServices: ImageVector by lazy {
        stroke("CleaningServices", "M 21.5 2.5 l -8.678 8.678 M 12.822 11.178 L 3.566 15.227 a 1.736 1.736 0 0 0 -0.347 3.008 l 2.545 2.545 a 1.736 1.736 0 0 0 3.008 -0.347 l 4.05 -9.256 z M 7.616 15.227 l 1.736 4.628 M 10.508 13.492 l 1.736 4.628")
    }
    val Clear: ImageVector by lazy {
        stroke("Clear", "M 7.252 20.548 l -4.083 -4.083 a 2.279 2.279 0 0 1 0 -3.228 l 9.116 -9.116 a 2.279 2.279 0 0 1 3.228 0 l 5.317 5.317 a 2.279 2.279 0 0 1 0 3.228 L 12.95 20.548 M 21.496 20.548 H 7.252 M 5.353 11.053 l 8.546 8.546")
    }
    val Close1: ImageVector by lazy {
        stroke("Close1", "M 20 4 L 4 20 M 4 4 l 16 16")
    }
    val Cloud: ImageVector by lazy {
        stroke("Cloud", "M 17.225 18.65 H 9.149 a 6.651 6.651 0 1 1 6.375 -8.551 h 1.701 a 4.275 4.275 0 1 1 0 8.551 z")
    }
    val Code: ImageVector by lazy {
        stroke("Code", "M 15.8 17.7 l 5.7 -5.7 l -5.7 -5.7 M 8.2 6.3 l -5.7 5.7 l 5.7 5.7")
    }
    val CollapseList: ImageVector by lazy {
        stroke("CollapseList", "M 3 16.5 l 9 -9 l 9 9")
    }
    val Compress: ImageVector by lazy {
        stroke("Compress", "M 3.556 12 h 16.889 M 12 2.5 v 6.333 M 9.361 6.194 L 12 8.833 l 2.639 -2.639 M 12 21.5 v -6.333 M 9.361 17.806 L 12 15.167 l 2.639 2.639")
    }
    val Computer: ImageVector by lazy {
        stroke("Computer", "M 5.139 3.292 h 13.722 A 2.639 2.639 0 0 1 21.5 5.931 v 7.389 a 2.639 2.639 0 0 1 -2.639 2.639 h -13.722 A 2.639 2.639 0 0 1 2.5 13.319 v -7.389 A 2.639 2.639 0 0 1 5.139 3.292 z M 7.778 20.708 h 8.444 M 12 15.958 v 4.75")
    }
    val Contacts: ImageVector by lazy {
        stroke("Contacts", "M 4.611 2.5 h 12.667 a 2.111 2.111 0 0 1 2.111 2.111 v 14.778 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 V 4.611 a 2.111 2.111 0 0 1 2.111 -2.111 z M 19.389 7.778 h 2.111 M 19.389 12 h 2.111 M 19.389 16.222 h 2.111 M 8.306 9.889 a 2.639 2.639 0 1 0 5.278 0 a 2.639 2.639 0 1 0 -5.278 0 M 6.194 17.278 a 4.75 4.75 0 0 1 9.5 0")
    }
    val Copy: ImageVector by lazy {
        stroke("Copy", "M 9.625 7.25 h 9.5 a 2.375 2.375 0 0 1 2.375 2.375 v 9.5 a 2.375 2.375 0 0 1 -2.375 2.375 h -9.5 a 2.375 2.375 0 0 1 -2.375 -2.375 v -9.5 a 2.375 2.375 0 0 1 2.375 -2.375 z M 16.75 7.25 V 4.875 a 2.375 2.375 0 0 0 -2.375 -2.375 H 4.875 a 2.375 2.375 0 0 0 -2.375 2.375 v 9.5 a 2.375 2.375 0 0 0 2.375 2.375 h 2.375")
    }
    // ---- D ----
    val Date: ImageVector by lazy {
        stroke("Date", "M 4.806 4.806 h 14.389 a 2.056 2.056 0 0 1 2.056 2.056 v 12.333 a 2.056 2.056 0 0 1 -2.056 2.056 H 4.806 a 2.056 2.056 0 0 1 -2.056 -2.056 V 6.861 a 2.056 2.056 0 0 1 2.056 -2.056 z M 7.889 2.75 v 4.111 M 16.111 2.75 v 4.111 M 2.75 9.944 h 18.5 M 7.889 14.056 h 1.028 M 12 14.056 h 1.028 M 16.111 14.056 h 1.028 M 7.889 17.653 h 1.028 M 12 17.653 h 1.028")
    }
    val Delete: ImageVector by lazy {
        stroke("Delete", "M 4 5.5 h 16 M 9 5.5 V 3.5 a 1 1 0 0 1 1 -1 h 4 a 1 1 0 0 1 1 1 v 2 M 18 5.5 l -1 14 a 2 2 0 0 1 -2 2 H 9 a 2 2 0 0 1 -2 -2 L 6 5.5 M 10 10.5 v 6 M 14 10.5 v 6")
    }
    val DeleteOutline: ImageVector by lazy {
        Delete
    }
    val DigitalStatistics: ImageVector by lazy {
        stroke("DigitalStatistics", "M 2.5 2.5 v 16.889 a 2.111 2.111 0 0 0 2.111 2.111 h 16.889 M 7.778 17.278 v -4.222 M 13.056 17.278 V 8.833 M 18.333 17.278 V 4.611")
    }
    val Document: ImageVector by lazy {
        stroke("Document", "M 14.111 2.5 H 6.722 a 2.111 2.111 0 0 0 -2.111 2.111 v 14.778 a 2.111 2.111 0 0 0 2.111 2.111 h 10.556 a 2.111 2.111 0 0 0 2.111 -2.111 V 7.778 z M 14.111 2.5 v 5.278 h 5.278 M 8.833 13.056 h 6.333 M 8.833 17.278 h 4.222")
    }
    val Download: ImageVector by lazy {
        stroke("Download", "M 21.5 15.167 v 4.222 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 v -4.222 M 6.722 9.889 l 5.278 5.278 l 5.278 -5.278 M 12 15.167 V 2.5")
    }
    // ---- E ----
    val Edit: ImageVector by lazy {
        stroke("Edit", "M 16.824 3.356 a 2.703 2.703 0 1 1 3.82 3.82 L 7.752 20.068 L 2.5 21.5 l 1.432 -5.252 z M 14.914 5.266 l 3.82 3.82")
    }
    val Error2: ImageVector by lazy {
        stroke("Error2", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 12 7.375 V 13.028 M 12 16.625 v 0.01")
    }
    val ErrorCorrection: ImageVector by lazy {
        stroke("ErrorCorrection", "M 2.5 18.333 l 4.75 -12.667 L 12 18.333 M 4.083 14.111 h 6.333 M 14.111 14.639 l 2.639 2.639 l 4.75 -5.278")
    }
    val EventAvailable: ImageVector by lazy {
        stroke("EventAvailable", "M 5.833 4.806 h 12.333 a 3.083 3.083 0 0 1 3.083 3.083 v 10.278 a 3.083 3.083 0 0 1 -3.083 3.083 H 5.833 a 3.083 3.083 0 0 1 -3.083 -3.083 V 7.889 a 3.083 3.083 0 0 1 3.083 -3.083 z M 7.889 2.75 v 4.111 M 16.111 2.75 v 4.111 M 2.75 9.944 h 18.5 M 8.917 15.083 l 2.056 2.056 l 4.111 -4.111")
    }
    val ExpandLess: ImageVector by lazy {
        stroke("ExpandLess", "M 3 16.5 l 9 -9 l 9 9")
    }
    val ExpandList: ImageVector by lazy {
        stroke("ExpandList", "M 3 7.5 l 9 9 l 9 -9")
    }
    // ---- F ----
    val Favorites: ImageVector by lazy {
        stroke("Favorites", "M 18.65 13.9 c 1.416 -1.387 2.85 -3.049 2.85 -5.225 A 5.225 5.225 0 0 0 16.275 3.45 c -1.672 0 -2.85 0.475 -4.275 1.9 c -1.425 -1.425 -2.603 -1.9 -4.275 -1.9 A 5.225 5.225 0 0 0 2.5 8.675 c 0 2.185 1.425 3.847 2.85 5.225 l 6.65 6.65 z")
    }
    val FavoritesFill: ImageVector by lazy {
        filled("FavoritesFill", "M 18.65 13.9 c 1.416 -1.387 2.85 -3.049 2.85 -5.225 A 5.225 5.225 0 0 0 16.275 3.45 c -1.672 0 -2.85 0.475 -4.275 1.9 c -1.425 -1.425 -2.603 -1.9 -4.275 -1.9 A 5.225 5.225 0 0 0 2.5 8.675 c 0 2.185 1.425 3.847 2.85 5.225 l 6.65 6.65 z")
    }
    val Feedback: ImageVector by lazy {
        stroke("Feedback", "M 21.5 4.611 a 2.111 2.111 0 0 0 -2.111 -2.111 H 4.611 a 2.111 2.111 0 0 0 -2.111 2.111 v 10.556 a 2.111 2.111 0 0 0 2.111 2.111 h 3.167 v 4.222 l 5.278 -4.222 h 6.333 a 2.111 2.111 0 0 0 2.111 -2.111 z M 12 6.722 v 4.75 M 12 14.639 v 0.011")
    }
    val File: ImageVector by lazy {
        stroke("File", "M 14.111 2.5 H 6.722 a 2.111 2.111 0 0 0 -2.111 2.111 v 14.778 a 2.111 2.111 0 0 0 2.111 2.111 h 10.556 a 2.111 2.111 0 0 0 2.111 -2.111 V 7.778 z M 14.111 2.5 v 5.278 h 5.278", autoMirror = true)
    }
    val Folder: ImageVector by lazy {
        stroke("Folder", "M 2.5 7.25 A 2.639 2.639 0 0 1 5.139 4.611 H 8.833 l 2.111 2.111 h 7.917 A 2.639 2.639 0 0 1 21.5 9.361 v 7.389 A 2.639 2.639 0 0 1 18.861 19.389 h -13.722 A 2.639 2.639 0 0 1 2.5 16.75 z")
    }
    val FormatListBulleted: ImageVector by lazy {
        stroke("FormatListBulleted", "M 2.5 5.294 a 1.118 1.118 0 1 0 2.235 0 a 1.118 1.118 0 1 0 -2.235 0 M 2.5 12 a 1.118 1.118 0 1 0 2.235 0 a 1.118 1.118 0 1 0 -2.235 0 M 2.5 18.706 a 1.118 1.118 0 1 0 2.235 0 a 1.118 1.118 0 1 0 -2.235 0 M 9.206 5.294 h 12.294 M 9.206 12 h 12.294 M 9.206 18.706 h 12.294", autoMirror = true)
    }
    val Forward: ImageVector by lazy {
        stroke("Forward", "M 2.5 20.906 c 0 -8.312 5.938 -13.062 14.25 -13.062 h 4.75 M 16.75 3.094 l 4.75 4.75 l -4.75 4.75", autoMirror = true)
    }
    val FullScreen: ImageVector by lazy {
        stroke("FullScreen", "M 7.778 2.5 H 4.611 a 2.111 2.111 0 0 0 -2.111 2.111 v 3.167 M 21.5 7.778 V 4.611 a 2.111 2.111 0 0 0 -2.111 -2.111 h -3.167 M 2.5 16.222 v 3.167 a 2.111 2.111 0 0 0 2.111 2.111 h 3.167 M 16.222 21.5 h 3.167 a 2.111 2.111 0 0 0 2.111 -2.111 v -3.167")
    }
    val FullscreenExit: ImageVector by lazy {
        stroke("FullscreenExit", "M 7.778 2.5 v 3.167 a 2.111 2.111 0 0 1 -2.111 2.111 H 2.5 M 21.5 7.778 h -3.167 a 2.111 2.111 0 0 1 -2.111 -2.111 V 2.5 M 2.5 16.222 h 3.167 a 2.111 2.111 0 0 1 2.111 2.111 v 3.167 M 16.222 21.5 v -3.167 a 2.111 2.111 0 0 1 2.111 -2.111 h 3.167")
    }
    // ---- G ----
    val GlobalVpn: ImageVector by lazy {
        stroke("GlobalVpn", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 2.75 12 h 18.5 M 12 2.75 a 13.361 13.361 0 0 0 0 18.5 a 13.361 13.361 0 0 0 0 -18.5")
    }
    val GridView: ImageVector by lazy {
        stroke("GridView", "M 5.139 2.5 h 3.167 A 2.639 2.639 0 0 1 10.944 5.139 v 3.167 A 2.639 2.639 0 0 1 8.306 10.944 h -3.167 A 2.639 2.639 0 0 1 2.5 8.306 v -3.167 A 2.639 2.639 0 0 1 5.139 2.5 z M 15.694 2.5 h 3.167 A 2.639 2.639 0 0 1 21.5 5.139 v 3.167 A 2.639 2.639 0 0 1 18.861 10.944 h -3.167 A 2.639 2.639 0 0 1 13.056 8.306 v -3.167 A 2.639 2.639 0 0 1 15.694 2.5 z M 5.139 13.056 h 3.167 a 2.639 2.639 0 0 1 2.639 2.639 v 3.167 A 2.639 2.639 0 0 1 8.306 21.5 h -3.167 A 2.639 2.639 0 0 1 2.5 18.861 v -3.167 A 2.639 2.639 0 0 1 5.139 13.056 z M 15.694 13.056 h 3.167 a 2.639 2.639 0 0 1 2.639 2.639 v 3.167 a 2.639 2.639 0 0 1 -2.639 2.639 h -3.167 a 2.639 2.639 0 0 1 -2.639 -2.639 v -3.167 a 2.639 2.639 0 0 1 2.639 -2.639 z")
    }
    // ---- H ----
    val HapticIntensity: ImageVector by lazy {
        stroke("HapticIntensity", "M 10.5 4 h 3 A 2 2 0 0 1 15.5 6 v 12 a 2 2 0 0 1 -2 2 h -3 a 2 2 0 0 1 -2 -2 V 6 a 2 2 0 0 1 2 -2 z M 2.5 9.5 v 5 M 21.5 9.5 v 5 M 5 7 v 10 M 19 7 v 10")
    }
    val Hide: ImageVector by lazy {
        stroke("Hide", "M 2.5 12 s 3.325 -6.65 9.5 -6.65 s 9.5 6.65 9.5 6.65 s -3.325 6.65 -9.5 6.65 s -9.5 -6.65 -9.5 -6.65 z M 9.15 12 a 2.85 2.85 0 1 0 5.7 0 a 2.85 2.85 0 1 0 -5.7 0 M 3.925 3.925 L 20.075 20.075")
    }
    val HighQuality: ImageVector by lazy {
        stroke("HighQuality", "M 6.194 3.556 h 11.611 A 3.694 3.694 0 0 1 21.5 7.25 v 9.5 a 3.694 3.694 0 0 1 -3.694 3.694 h -11.611 A 3.694 3.694 0 0 1 2.5 16.75 v -9.5 A 3.694 3.694 0 0 1 6.194 3.556 z M 6.722 8.306 v 7.389 M 10.944 8.306 v 7.389 M 6.722 12 h 4.222 M 13.583 11.472 a 2.639 2.639 0 1 0 5.278 0 a 2.639 2.639 0 1 0 -5.278 0 M 17.594 13.372 l 1.794 1.794")
    }
    // ---- I ----
    val Image: ImageVector by lazy {
        stroke("Image", "M 4.611 2.5 h 14.778 a 2.111 2.111 0 0 1 2.111 2.111 v 14.778 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 V 4.611 a 2.111 2.111 0 0 1 2.111 -2.111 z M 6.722 8.306 a 1.583 1.583 0 1 0 3.167 0 a 1.583 1.583 0 1 0 -3.167 0 M 21.5 15.167 l -4.75 -4.75 L 5.667 21.5")
    }
    val Import: ImageVector by lazy {
        stroke("Import", "M 14.111 2.5 H 6.722 a 2.111 2.111 0 0 0 -2.111 2.111 v 14.778 a 2.111 2.111 0 0 0 2.111 2.111 h 10.556 a 2.111 2.111 0 0 0 2.111 -2.111 V 7.778 z M 14.111 2.5 v 5.278 h 5.278 M 12 10.944 v 6.333 M 9.361 14.639 L 12 17.278 l 2.639 -2.639")
    }
    val Info: ImageVector by lazy {
        stroke("Info", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 12 10.972 v 5.653 M 12 7.683 v 0.01")
    }
    // ---- K ----
    val Key: ImageVector by lazy {
        stroke("Key", "M 2.5 17.157 a 4.343 4.343 0 1 0 8.686 0 a 4.343 4.343 0 1 0 -8.686 0 M 10.534 13.466 L 21.5 2.5 M 16.071 7.929 l 3.257 3.257 M 18.786 5.214 l 2.714 2.714")
    }
    val Keyboard: ImageVector by lazy {
        stroke("Keyboard", "M 4.4 6.3 h 15.2 a 1.9 1.9 0 0 1 1.9 1.9 v 7.6 a 1.9 1.9 0 0 1 -1.9 1.9 H 4.4 a 1.9 1.9 0 0 1 -1.9 -1.9 V 8.2 a 1.9 1.9 0 0 1 1.9 -1.9 z M 6.3 10.1 h 0.01 M 10.1 10.1 h 0.01 M 13.9 10.1 h 0.01 M 17.7 10.1 h 0.01 M 8.2 13.9 h 7.6")
    }
    // ---- L ----
    val Layers: ImageVector by lazy {
        stroke("Layers", "M 12 2.5 L 2.5 7.25 L 12 12 l 9.5 -4.75 z M 2.5 12 l 9.5 4.75 l 9.5 -4.75 M 2.5 16.75 l 9.5 4.75 l 9.5 -4.75")
    }
    val Leaderboard: ImageVector by lazy {
        stroke("Leaderboard", "M 3.556 20.444 v -8.444 h 4.222 v 8.444 M 9.889 20.444 V 3.556 h 4.222 v 16.889 M 16.222 20.444 v -6.333 h 4.222 v 6.333 M 2.5 20.444 h 19")
    }
    val Lightbulb: ImageVector by lazy {
        stroke("Lightbulb", "M 8.833 18.333 h 6.333 M 9.889 21.5 h 4.222 M 12 2.5 a 6.333 6.333 0 0 0 -4.222 11.083 c 0.739 0.739 1.056 1.689 1.056 2.639 h 6.333 c 0 -0.95 0.317 -1.9 1.056 -2.639 A 6.333 6.333 0 0 0 12 2.5 z")
    }
    val ListView: ImageVector by lazy {
        layered(
            "ListView",
            fill = "M 2.5 5.372 a 1.326 1.326 0 1 0 2.651 0 a 1.326 1.326 0 1 0 -2.651 0 M 2.5 12 a 1.326 1.326 0 1 0 2.651 0 a 1.326 1.326 0 1 0 -2.651 0 M 2.5 18.628 a 1.326 1.326 0 1 0 2.651 0 a 1.326 1.326 0 1 0 -2.651 0",
            stroke = "M 9.349 5.372 h 12.151 M 9.349 12 h 12.151 M 9.349 18.628 h 12.151",
            autoMirror = true,
        )
    }
    val Location: ImageVector by lazy {
        stroke("Location", "M 19.6 10.1 c 0 5.7 -7.6 11.4 -7.6 11.4 s -7.6 -5.7 -7.6 -11.4 a 7.6 7.6 0 0 1 15.2 0 z M 9.15 10.1 a 2.85 2.85 0 1 0 5.7 0 a 2.85 2.85 0 1 0 -5.7 0")
    }
    val Lock: ImageVector by lazy {
        stroke("Lock", "M 6.722 10.417 h 10.556 a 2.639 2.639 0 0 1 2.639 2.639 v 5.806 a 2.639 2.639 0 0 1 -2.639 2.639 H 6.722 a 2.639 2.639 0 0 1 -2.639 -2.639 V 13.056 A 2.639 2.639 0 0 1 6.722 10.417 z M 7.778 10.417 V 6.722 a 4.222 4.222 0 0 1 8.444 0 v 3.694 M 12 14.639 v 2.639")
    }
    val Login: ImageVector by lazy {
        stroke("Login", "M 15.167 2.5 h 4.222 a 2.111 2.111 0 0 1 2.111 2.111 v 14.778 a 2.111 2.111 0 0 1 -2.111 2.111 h -4.222 M 9.889 17.278 l 5.278 -5.278 l -5.278 -5.278 M 15.167 12 H 2.5", autoMirror = true)
    }
    val Logout: ImageVector by lazy {
        stroke("Logout", "M 8.833 21.5 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 V 4.611 a 2.111 2.111 0 0 1 2.111 -2.111 h 4.222 M 16.222 17.278 l 5.278 -5.278 l -5.278 -5.278 M 21.5 12 H 8.833", autoMirror = true)
    }
    // ---- M ----
    val Maintenance: ImageVector by lazy {
        stroke("Maintenance", "M 14.2 6.8 a 1 1 0 0 0 0 1.4 l 1.6 1.6 a 1 1 0 0 0 1.4 0 l 3.77 -3.77 a 5.999 5.999 0 0 1 -7.939 7.939 l -6.909 6.909 a 2.12 2.12 0 0 1 -3 -3 l 6.909 -6.909 a 5.999 5.999 0 0 1 7.939 -7.939 l -3.76 3.76 z")
    }
    val MemoryFunction: ImageVector by lazy {
        stroke("MemoryFunction", "M 8 5 h 8 a 3 3 0 0 1 3 3 v 8 a 3 3 0 0 1 -3 3 H 8 a 3 3 0 0 1 -3 -3 V 8 a 3 3 0 0 1 3 -3 z M 9 2.5 V 5 M 15 2.5 V 5 M 9 19 v 2.5 M 15 19 v 2.5 M 2.5 9 H 5 M 2.5 15 H 5 M 19 9 h 2.5 M 19 15 h 2.5 M 8 12 h 2 l 1.5 -3 l 2 6 l 1.5 -3 h 1")
    }
    val Mic: ImageVector by lazy {
        stroke("Mic", "M 12 2.5 a 2.85 2.85 0 0 0 -2.85 2.85 v 6.65 a 2.85 2.85 0 0 0 5.7 0 V 5.35 a 2.85 2.85 0 0 0 -2.85 -2.85 z M 18.65 10.1 v 1.9 a 6.65 6.65 0 0 1 -13.3 0 v -1.9 M 12 18.65 v 2.85")
    }
    val More: ImageVector by lazy {
        filled("More", "M 2.5 12 a 1.943 1.943 0 1 0 3.886 0 a 1.943 1.943 0 1 0 -3.886 0 M 10.057 12 a 1.943 1.943 0 1 0 3.886 0 a 1.943 1.943 0 1 0 -3.886 0 M 17.614 12 a 1.943 1.943 0 1 0 3.886 0 a 1.943 1.943 0 1 0 -3.886 0")
    }
    val MoreConnections: ImageVector by lazy {
        stroke("MoreConnections", "M 9.361 12 a 2.639 2.639 0 1 0 5.278 0 a 2.639 2.639 0 1 0 -5.278 0 M 2.5 4.611 a 2.111 2.111 0 1 0 4.222 0 a 2.111 2.111 0 1 0 -4.222 0 M 17.278 4.611 a 2.111 2.111 0 1 0 4.222 0 a 2.111 2.111 0 1 0 -4.222 0 M 2.5 19.389 a 2.111 2.111 0 1 0 4.222 0 a 2.111 2.111 0 1 0 -4.222 0 M 17.278 19.389 a 2.111 2.111 0 1 0 4.222 0 a 2.111 2.111 0 1 0 -4.222 0 M 10.1 10.1 L 6.194 6.194 M 13.9 10.1 l 3.906 -3.906 M 10.1 13.9 L 6.194 17.806 M 13.9 13.9 l 3.906 3.906")
    }
    val MoveFile: ImageVector by lazy {
        stroke("MoveFile", "M 14.111 2.5 H 6.722 a 2.111 2.111 0 0 0 -2.111 2.111 v 14.778 a 2.111 2.111 0 0 0 2.111 2.111 h 10.556 a 2.111 2.111 0 0 0 2.111 -2.111 V 7.778 z M 14.111 2.5 v 5.278 h 5.278 M 8.833 14.111 h 6.333 M 12.528 11.472 L 15.167 14.111 l -2.639 2.639", autoMirror = true)
    }
    val MultiSelect: ImageVector by lazy {
        stroke("MultiSelect", "M 2.5 6.722 l 2.111 2.111 l 4.222 -4.222 M 2.5 16.222 l 2.111 2.111 l 4.222 -4.222 M 13.056 6.722 h 8.444 M 13.056 13.056 h 8.444 M 13.056 19.389 h 8.444")
    }
    val Music1: ImageVector by lazy {
        stroke("Music1", "M 9.361 18.333 V 4.611 l 11.611 -2.111 v 13.722 M 3.028 18.333 a 3.167 3.167 0 1 0 6.333 0 a 3.167 3.167 0 1 0 -6.333 0 M 14.639 16.222 a 3.167 3.167 0 1 0 6.333 0 a 3.167 3.167 0 1 0 -6.333 0")
    }
    val MyDevice: ImageVector by lazy {
        stroke("MyDevice", "M 9 2.5 h 6 A 2.5 2.5 0 0 1 17.5 5 v 14 a 2.5 2.5 0 0 1 -2.5 2.5 H 9 A 2.5 2.5 0 0 1 6.5 19 V 5 A 2.5 2.5 0 0 1 9 2.5 z M 11 18 h 2")
    }
    // ---- N ----
    val NavigateBefore: ImageVector by lazy {
        stroke("NavigateBefore", "M 16.5 3 L 7.5 12 l 9 9", autoMirror = true)
    }
    val NavigateNext: ImageVector by lazy {
        stroke("NavigateNext", "M 7.5 3 L 16.5 12 l -9 9", autoMirror = true)
    }
    val NetworkCheck: ImageVector by lazy {
        stroke("NetworkCheck", "M 2.5 8.813 a 13 13 0 0 1 19 0 M 5.5 12.313 a 8.5 8.5 0 0 1 13 0 M 9 16.813 l 2.5 2.5 L 18 12.813")
    }
    val NewMessage: ImageVector by lazy {
        stroke("NewMessage", "M 21.5 4.611 a 2.111 2.111 0 0 0 -2.111 -2.111 H 4.611 a 2.111 2.111 0 0 0 -2.111 2.111 v 10.556 a 2.111 2.111 0 0 0 2.111 2.111 h 3.167 v 4.222 l 5.278 -4.222 h 6.333 a 2.111 2.111 0 0 0 2.111 -2.111 z M 12 6.722 v 6.333 M 8.833 9.889 h 6.333")
    }
    val NextForward: ImageVector by lazy {
        filled("NextForward", "M 3.25 5.811 v 12.378 a 1.067 1.067 0 0 0 1.707 0.854 l 7.897 -6.189 a 1.067 1.067 0 0 0 0 -1.707 L 4.957 4.957 a 1.067 1.067 0 0 0 -1.707 0.854 z M 11.787 5.811 v 12.378 a 1.067 1.067 0 0 0 1.707 0.854 l 6.829 -6.189 a 1.067 1.067 0 0 0 0 -1.707 l -6.829 -6.189 a 1.067 1.067 0 0 0 -1.707 0.854 z")
    }
    val NoNetwork1: ImageVector by lazy {
        stroke("NoNetwork1", "M 12 19.6 h 0.01 M 8.675 16.275 a 4.75 4.75 0 0 1 6.65 0 M 2.5 8.979 a 14.25 14.25 0 0 1 3.961 -2.517 M 10.727 5.35 c 3.809 -0.342 7.733 0.855 10.773 3.572 M 16.608 11.288 a 10.241 10.241 0 0 1 2.109 1.596 M 5.35 12.817 a 10.26 10.26 0 0 1 4.911 -2.556 M 2.5 2.5 l 19 19")
    }
    val Notes: ImageVector by lazy {
        stroke("Notes", "M 16.222 2.5 H 4.611 a 2.111 2.111 0 0 0 -2.111 2.111 v 14.778 a 2.111 2.111 0 0 0 2.111 2.111 h 9.5 l 7.389 -7.389 V 4.611 a 2.111 2.111 0 0 0 -2.111 -2.111 z M 15.167 21.5 v -5.278 a 2.111 2.111 0 0 1 2.111 -2.111 h 4.222 M 6.722 7.778 h 8.444 M 6.722 12 h 5.278", autoMirror = true)
    }
    val Notifications: ImageVector by lazy {
        stroke("Notifications", "M 6.301 8.199 a 5.699 5.699 0 0 1 11.398 0 c 0 6.649 2.849 8.548 2.849 8.548 H 3.452 s 2.849 -1.9 2.849 -8.548 M 10.385 20.546 a 1.843 1.843 0 0 0 3.229 0")
    }
    // ---- O ----
    val Ok: ImageVector by lazy {
        stroke("Ok", "M 20.75 5.984 L 8.719 18.016 l -5.469 -5.469")
    }
    val OpenInFull: ImageVector by lazy {
        stroke("OpenInFull", "M 15.167 2.5 h 6.333 v 6.333 M 8.833 21.5 H 2.5 v -6.333 M 21.5 2.5 l -7.389 7.389 M 2.5 21.5 l 7.389 -7.389")
    }
    val OpenInNew: ImageVector by lazy {
        stroke("OpenInNew", "M 15.167 2.5 h 6.333 v 6.333 M 9.889 14.111 L 21.5 2.5 M 18.333 13.056 v 6.333 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 V 7.778 a 2.111 2.111 0 0 1 2.111 -2.111 h 6.333", autoMirror = true)
    }
    // ---- P ----
    val Palette: ImageVector by lazy {
        layered(
            "Palette",
            fill = "M 6.49 10.575 a 1.235 1.235 0 1 0 2.47 0 a 1.235 1.235 0 1 0 -2.47 0 M 8.39 7.25 a 1.235 1.235 0 1 0 2.47 0 a 1.235 1.235 0 1 0 -2.47 0 M 12.19 6.775 a 1.235 1.235 0 1 0 2.47 0 a 1.235 1.235 0 1 0 -2.47 0 M 15.515 10.575 a 1.235 1.235 0 1 0 2.47 0 a 1.235 1.235 0 1 0 -2.47 0",
            stroke = "M 12 21.5 a 0.95 0.95 0 0 1 0 -19 a 9.5 8.55 0 0 1 9.5 8.55 a 4.75 4.75 0 0 1 -4.75 4.75 h -2.137 a 1.662 1.662 0 0 0 -1.33 2.66 l 0.285 0.38 a 1.662 1.662 0 0 1 -1.33 2.66 z",
        )
    }
    val Paste: ImageVector by lazy {
        stroke("Paste", "M 9.15 2.5 h 5.7 a 0.95 0.95 0 0 1 0.95 0.95 v 1.9 a 0.95 0.95 0 0 1 -0.95 0.95 H 9.15 a 0.95 0.95 0 0 1 -0.95 -0.95 V 3.45 a 0.95 0.95 0 0 1 0.95 -0.95 z M 15.8 4.4 h 1.9 a 1.9 1.9 0 0 1 1.9 1.9 v 13.3 a 1.9 1.9 0 0 1 -1.9 1.9 H 6.3 a 1.9 1.9 0 0 1 -1.9 -1.9 V 6.3 a 1.9 1.9 0 0 1 1.9 -1.9 h 1.9 M 9.15 11.05 h 5.7 M 9.15 14.85 h 3.8")
    }
    val Pause: ImageVector by lazy {
        filled("Pause", "M 7.467 3.5 h 1.133 A 1.7 1.7 0 0 1 10.3 5.2 v 13.6 a 1.7 1.7 0 0 1 -1.7 1.7 H 7.467 A 1.7 1.7 0 0 1 5.767 18.8 V 5.2 A 1.7 1.7 0 0 1 7.467 3.5 z M 15.4 3.5 h 1.133 a 1.7 1.7 0 0 1 1.7 1.7 v 13.6 a 1.7 1.7 0 0 1 -1.7 1.7 h -1.133 a 1.7 1.7 0 0 1 -1.7 -1.7 V 5.2 A 1.7 1.7 0 0 1 15.4 3.5 z")
    }
    val Person: ImageVector by lazy {
        stroke("Person", "M 7.394 7.106 a 4.606 4.606 0 1 0 9.212 0 a 4.606 4.606 0 1 0 -9.212 0 M 3.364 21.5 a 8.636 8.636 0 0 1 17.273 0")
    }
    val PersonAdd: ImageVector by lazy {
        stroke("PersonAdd", "M 5.5 7.75 a 4 4 0 1 0 8 0 a 4 4 0 1 0 -8 0 M 2.5 20.25 a 7 7 0 0 1 14 0 M 18.5 7.75 v 6 M 15.5 10.75 h 6")
    }
    val PersonRemove: ImageVector by lazy {
        stroke("PersonRemove", "M 5.5 7.75 a 4 4 0 1 0 8 0 a 4 4 0 1 0 -8 0 M 2.5 20.25 a 7 7 0 0 1 14 0 M 15.5 10.75 h 6")
    }
    val Phone: ImageVector by lazy {
        stroke("Phone", "M 21.481 16.726 v 2.86 a 1.907 1.907 0 0 1 -2.079 1.907 a 18.869 18.869 0 0 1 -8.228 -2.927 a 18.592 18.592 0 0 1 -5.721 -5.721 a 18.869 18.869 0 0 1 -2.927 -8.266 A 1.907 1.907 0 0 1 4.424 2.5 h 2.86 a 1.907 1.907 0 0 1 1.907 1.64 a 12.242 12.242 0 0 0 0.667 2.679 a 1.907 1.907 0 0 1 -0.429 2.012 L 8.218 10.042 a 15.255 15.255 0 0 0 5.721 5.721 l 1.211 -1.211 a 1.907 1.907 0 0 1 2.012 -0.429 a 12.242 12.242 0 0 0 2.679 0.667 A 1.907 1.907 0 0 1 21.481 16.726 z")
    }
    val Play: ImageVector by lazy {
        filled("Play", "M 4.96 4.759 v 14.481 a 1.508 1.508 0 0 0 2.313 1.277 l 11.062 -7.241 a 1.508 1.508 0 0 0 0 -2.554 l -11.062 -7.241 A 1.508 1.508 0 0 0 4.96 4.759 z")
    }
    val Processor: ImageVector by lazy {
        stroke("Processor", "M 8 5 h 8 a 3 3 0 0 1 3 3 v 8 a 3 3 0 0 1 -3 3 H 8 a 3 3 0 0 1 -3 -3 V 8 a 3 3 0 0 1 3 -3 z M 9 2.5 V 5 M 15 2.5 V 5 M 9 19 v 2.5 M 15 19 v 2.5 M 2.5 9 H 5 M 2.5 15 H 5 M 19 9 h 2.5 M 19 15 h 2.5 M 10.7 9.5 h 2.6 a 1.2 1.2 0 0 1 1.2 1.2 v 2.6 a 1.2 1.2 0 0 1 -1.2 1.2 h -2.6 a 1.2 1.2 0 0 1 -1.2 -1.2 v -2.6 a 1.2 1.2 0 0 1 1.2 -1.2 z")
    }
    val Prohibit: ImageVector by lazy {
        stroke("Prohibit", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 5.422 5.422 l 13.156 13.156")
    }
    // ---- R ----
    val Refresh: ImageVector by lazy {
        stroke("Refresh", "M 21.495 11.997 a 9.497 9.497 0 1 1 -2.786 -6.711 L 21.495 7.776 M 21.495 2.5 v 5.276 h -5.276")
    }
    val Remove2: ImageVector by lazy {
        stroke("Remove2", "M 4 12 h 16")
    }
    val Replace: ImageVector by lazy {
        stroke("Replace", "M 2.5 7.25 h 13.062 M 12 3.688 l 3.562 3.562 l -3.562 3.562 M 21.5 16.75 H 8.438 M 12 13.188 l -3.562 3.562 l 3.562 3.562")
    }
    val Report: ImageVector by lazy {
        stroke("Report", "M 8.094 2.75 h 7.811 L 21.25 8.094 v 7.811 L 15.906 21.25 H 8.094 L 2.75 15.906 V 8.094 z M 12 7.889 v 5.139 M 12 16.625 v 0.01")
    }
    val Reset: ImageVector by lazy {
        stroke("Reset", "M 2.505 11.997 a 9.497 9.497 0 1 0 2.786 -6.711 L 2.505 7.776 M 2.505 2.5 v 5.276 h 5.276")
    }
    val Rocket: ImageVector by lazy {
        stroke("Rocket", "M 4.449 16.628 c -1.462 1.228 -1.949 4.872 -1.949 4.872 s 3.644 -0.487 4.872 -1.949 c 0.692 -0.818 0.682 -2.075 -0.088 -2.835 a 2.124 2.124 0 0 0 -2.835 -0.088 z M 11.756 15.167 l -2.923 -2.923 a 21.436 21.436 0 0 1 1.949 -3.849 A 12.55 12.55 0 0 1 21.5 2.5 c 0 2.65 -0.76 7.308 -5.846 10.718 a 21.777 21.777 0 0 1 -3.897 1.949 z M 8.833 12.244 H 3.962 s 0.536 -2.952 1.949 -3.897 c 1.578 -1.052 4.872 0 4.872 0 M 11.756 15.167 v 4.872 s 2.952 -0.536 3.897 -1.949 c 1.052 -1.578 0 -4.872 0 -4.872")
    }
    val Router: ImageVector by lazy {
        stroke("Router", "M 5.139 12.792 h 13.722 a 2.639 2.639 0 0 1 2.639 2.639 v 3.167 a 2.639 2.639 0 0 1 -2.639 2.639 h -13.722 A 2.639 2.639 0 0 1 2.5 18.597 v -3.167 A 2.639 2.639 0 0 1 5.139 12.792 z M 6.722 12.792 V 5.403 M 17.278 12.792 V 5.403 M 6.722 2.764 v 0.011 M 17.278 2.764 v 0.011 M 6.722 17.014 h 1.056 M 10.944 17.014 h 1.056 M 15.167 17.014 h 1.056")
    }
    // ---- S ----
    val Scan: ImageVector by lazy {
        stroke("Scan", "M 2.5 7.778 V 4.611 a 2.111 2.111 0 0 1 2.111 -2.111 h 3.167 M 16.222 2.5 h 3.167 a 2.111 2.111 0 0 1 2.111 2.111 v 3.167 M 21.5 16.222 v 3.167 a 2.111 2.111 0 0 1 -2.111 2.111 h -3.167 M 7.778 21.5 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 v -3.167 M 3.556 12 h 16.889")
    }
    val Schedule: ImageVector by lazy {
        stroke("Schedule", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 12 6.861 v 5.139 l 3.597 2.056")
    }
    val Schema: ImageVector by lazy {
        stroke("Schema", "M 10.417 2.5 h 3.167 A 1.583 1.583 0 0 1 15.167 4.083 v 2.111 A 1.583 1.583 0 0 1 13.583 7.778 h -3.167 A 1.583 1.583 0 0 1 8.833 6.194 v -2.111 A 1.583 1.583 0 0 1 10.417 2.5 z M 4.083 16.222 h 3.167 A 1.583 1.583 0 0 1 8.833 17.806 v 2.111 A 1.583 1.583 0 0 1 7.25 21.5 h -3.167 A 1.583 1.583 0 0 1 2.5 19.917 v -2.111 A 1.583 1.583 0 0 1 4.083 16.222 z M 16.75 16.222 h 3.167 a 1.583 1.583 0 0 1 1.583 1.583 v 2.111 a 1.583 1.583 0 0 1 -1.583 1.583 h -3.167 a 1.583 1.583 0 0 1 -1.583 -1.583 v -2.111 a 1.583 1.583 0 0 1 1.583 -1.583 z M 12 7.778 v 4.222 M 5.667 16.222 v -2.111 a 1.056 1.056 0 0 1 1.056 -1.056 h 10.556 a 1.056 1.056 0 0 1 1.056 1.056 v 2.111")
    }
    val ScreenCapture: ImageVector by lazy {
        stroke("ScreenCapture", "M 2.5 7.778 V 4.611 a 2.111 2.111 0 0 1 2.111 -2.111 h 3.167 M 16.222 2.5 h 3.167 a 2.111 2.111 0 0 1 2.111 2.111 v 3.167 M 21.5 16.222 v 3.167 a 2.111 2.111 0 0 1 -2.111 2.111 h -3.167 M 7.778 21.5 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 v -3.167 M 8.833 12 a 3.167 3.167 0 1 0 6.333 0 a 3.167 3.167 0 1 0 -6.333 0")
    }
    val Search: ImageVector by lazy {
        stroke("Search", "M 2.5 10.561 a 8.061 8.061 0 1 0 16.121 0 a 8.061 8.061 0 1 0 -16.121 0 M 16.548 16.548 L 21.5 21.5")
    }
    val SearchBoxClear: ImageVector by lazy {
        stroke("SearchBoxClear", "M 3.25 12 a 8.75 8.75 0 1 0 17.5 0 a 8.75 8.75 0 1 0 -17.5 0 M 14.917 9.083 l -5.833 5.833 M 9.083 9.083 l 5.833 5.833")
    }
    val Security2: ImageVector by lazy {
        stroke("Security2", "M 19.399 12.924 c 0 4.624 -3.237 6.936 -7.084 8.277 a 0.925 0.925 0 0 1 -0.62 -0.009 C 7.838 19.86 4.601 17.548 4.601 12.924 V 6.45 a 0.925 0.925 0 0 1 0.925 -0.925 c 1.85 0 4.162 -1.11 5.771 -2.516 a 1.082 1.082 0 0 1 1.406 0 C 14.321 4.424 16.624 5.525 18.474 5.525 a 0.925 0.925 0 0 1 0.925 0.925 z M 9.225 11.999 l 1.85 1.85 l 3.699 -3.699")
    }
    val Send: ImageVector by lazy {
        stroke("Send", "M 21.5 2.5 L 11.05 12.95 M 21.5 2.5 l -6.65 19 l -3.8 -8.55 l -8.55 -3.8 z", autoMirror = true)
    }
    val Settings: ImageVector by lazy {
        stroke("Settings", "M 12.209 2.5 h -0.418 a 1.9 1.9 0 0 0 -1.9 1.9 v 0.171 a 1.9 1.9 0 0 1 -0.95 1.644 l -0.408 0.238 a 1.9 1.9 0 0 1 -1.9 0 l -0.142 -0.076 a 1.9 1.9 0 0 0 -2.593 0.694 l -0.209 0.361 a 1.9 1.9 0 0 0 0.694 2.593 l 0.142 0.095 a 1.9 1.9 0 0 1 0.95 1.634 v 0.484 a 1.9 1.9 0 0 1 -0.95 1.653 l -0.142 0.085 a 1.9 1.9 0 0 0 -0.694 2.593 l 0.209 0.361 a 1.9 1.9 0 0 0 2.593 0.694 l 0.142 -0.076 a 1.9 1.9 0 0 1 1.9 0 l 0.408 0.238 a 1.9 1.9 0 0 1 0.95 1.644 V 19.6 a 1.9 1.9 0 0 0 1.9 1.9 h 0.418 a 1.9 1.9 0 0 0 1.9 -1.9 v -0.171 a 1.9 1.9 0 0 1 0.95 -1.644 l 0.408 -0.238 a 1.9 1.9 0 0 1 1.9 0 l 0.142 0.076 a 1.9 1.9 0 0 0 2.593 -0.694 l 0.209 -0.37 a 1.9 1.9 0 0 0 -0.694 -2.593 l -0.142 -0.076 a 1.9 1.9 0 0 1 -0.95 -1.653 v -0.475 a 1.9 1.9 0 0 1 0.95 -1.653 l 0.142 -0.085 a 1.9 1.9 0 0 0 0.694 -2.593 l -0.209 -0.361 a 1.9 1.9 0 0 0 -2.593 -0.694 l -0.142 0.076 a 1.9 1.9 0 0 1 -1.9 0 l -0.408 -0.238 a 1.9 1.9 0 0 1 -0.95 -1.644 V 4.4 a 1.9 1.9 0 0 0 -1.9 -1.9 z M 9.15 12 a 2.85 2.85 0 1 0 5.7 0 a 2.85 2.85 0 1 0 -5.7 0")
    }
    val Share: ImageVector by lazy {
        stroke("Share", "M 18.333 3.028 a 3.167 3.167 0 1 0 0 6.333 a 3.167 3.167 0 1 0 0 -6.333 z M 5.667 7.25 a 3.167 3.167 0 1 0 0 6.333 a 3.167 3.167 0 1 0 0 -6.333 z M 18.333 14.639 a 3.167 3.167 0 1 0 0 6.333 a 3.167 3.167 0 1 0 0 -6.333 z M 8.517 12 l 6.967 4.117 M 15.483 4.717 l -6.967 4.117")
    }
    val SharedMembers: ImageVector by lazy {
        stroke("SharedMembers", "M 15.8 20.55 v -1.9 a 3.8 3.8 0 0 0 -3.8 -3.8 H 6.3 a 3.8 3.8 0 0 0 -3.8 3.8 v 1.9 M 5.35 7.25 a 3.8 3.8 0 1 0 7.6 0 a 3.8 3.8 0 1 0 -7.6 0 M 21.5 20.55 v -1.9 a 3.8 3.8 0 0 0 -2.85 -3.676 M 15.8 3.574 a 3.8 3.8 0 0 1 0 7.362")
    }
    val Shield: ImageVector by lazy {
        stroke("Shield", "M 12 2.5 L 4.213 5.615 v 5.71 c 0 4.776 3.219 8.514 7.787 10.175 c 4.568 -1.661 7.787 -5.399 7.787 -10.175 V 5.615 z")
    }
    val Show: ImageVector by lazy {
        stroke("Show", "M 2.5 12 s 3.325 -6.65 9.5 -6.65 s 9.5 6.65 9.5 6.65 s -3.325 6.65 -9.5 6.65 s -9.5 -6.65 -9.5 -6.65 z M 9.15 12 a 2.85 2.85 0 1 0 5.7 0 a 2.85 2.85 0 1 0 -5.7 0")
    }
    val Sidebar: ImageVector by lazy {
        stroke("Sidebar", "M 5.139 3.556 h 13.722 A 2.639 2.639 0 0 1 21.5 6.194 v 11.611 a 2.639 2.639 0 0 1 -2.639 2.639 h -13.722 A 2.639 2.639 0 0 1 2.5 17.806 v -11.611 A 2.639 2.639 0 0 1 5.139 3.556 z M 8.833 3.556 v 16.889", autoMirror = true)
    }
    val SmallWindow: ImageVector by lazy {
        layered(
            "SmallWindow",
            fill = "M 13.267 12.528 h 3.8 a 1.267 1.267 0 0 1 1.267 1.267 v 2.744 a 1.267 1.267 0 0 1 -1.267 1.267 h -3.8 a 1.267 1.267 0 0 1 -1.267 -1.267 v -2.744 a 1.267 1.267 0 0 1 1.267 -1.267 z",
            stroke = "M 5.139 3.556 h 13.722 A 2.639 2.639 0 0 1 21.5 6.194 v 11.611 a 2.639 2.639 0 0 1 -2.639 2.639 h -13.722 A 2.639 2.639 0 0 1 2.5 17.806 v -11.611 A 2.639 2.639 0 0 1 5.139 3.556 z",
        )
    }
    val Sort1: ImageVector by lazy {
        stroke("Sort1", "M 2.5 5.667 h 19 M 5.667 12 h 12.667 M 9.889 18.333 h 4.222", autoMirror = true)
    }
    val Storage: ImageVector by lazy {
        stroke("Storage", "M 4.611 3.028 h 14.778 A 2.111 2.111 0 0 1 21.5 5.139 v 1.056 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 v -1.056 a 2.111 2.111 0 0 1 2.111 -2.111 z M 4.611 9.361 h 14.778 a 2.111 2.111 0 0 1 2.111 2.111 v 1.056 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 v -1.056 a 2.111 2.111 0 0 1 2.111 -2.111 z M 4.611 15.694 h 14.778 a 2.111 2.111 0 0 1 2.111 2.111 v 1.056 a 2.111 2.111 0 0 1 -2.111 2.111 H 4.611 a 2.111 2.111 0 0 1 -2.111 -2.111 v -1.056 a 2.111 2.111 0 0 1 2.111 -2.111 z M 6.722 5.667 h 0.011 M 6.722 12 h 0.011 M 6.722 18.333 h 0.011")
    }
    val Store: ImageVector by lazy {
        stroke("Store", "M 4.083 3.292 h 15.833 l 1.583 5.278 H 2.5 z M 2.5 8.569 a 2.375 2.375 0 0 0 4.75 0 M 7.25 8.569 a 2.375 2.375 0 0 0 4.75 0 M 12 8.569 a 2.375 2.375 0 0 0 4.75 0 M 16.75 8.569 a 2.375 2.375 0 0 0 4.75 0 M 4.083 11.736 v 6.861 a 2.111 2.111 0 0 0 2.111 2.111 h 11.611 a 2.111 2.111 0 0 0 2.111 -2.111 V 11.736 M 9.361 20.708 V 15.958 h 5.278 v 4.75")
    }
    val SwapHoriz: ImageVector by lazy {
        stroke("SwapHoriz", "M 2.5 7.529 h 19 M 17.029 3.059 l 4.471 4.471 l -4.471 4.471 M 21.5 16.471 h -19 M 6.971 12 l -4.471 4.471 l 4.471 4.471")
    }
    val SwapVert: ImageVector by lazy {
        stroke("SwapVert", "M 7.529 2.5 v 19 M 3.059 17.029 l 4.471 4.471 l 4.471 -4.471 M 16.471 21.5 v -19 M 12 6.971 l 4.471 -4.471 l 4.471 4.471")
    }
    // ---- T ----
    val TakePhoto: ImageVector by lazy {
        stroke("TakePhoto", "M 5.497 7.255 h 1.798 l 1.498 -2.497 h 6.393 l 1.498 2.497 h 1.798 A 1.998 1.998 0 0 1 21.481 9.253 v 7.992 a 1.998 1.998 0 0 1 -1.998 1.998 h -14.985 a 1.998 1.998 0 0 1 -1.998 -1.998 v -7.992 a 1.998 1.998 0 0 1 1.998 -1.998 z M 8.494 13.249 a 3.496 3.496 0 1 0 6.993 0 a 3.496 3.496 0 1 0 -6.993 0")
    }
    val Tasks: ImageVector by lazy {
        stroke("Tasks", "M 2.75 12 a 9.25 9.25 0 1 0 18.5 0 a 9.25 9.25 0 1 0 -18.5 0 M 8.403 12 l 2.569 2.569 l 4.625 -5.139")
    }
    val Tune: ImageVector by lazy {
        stroke("Tune", "M 20.55 4.4 h -6.65 M 10.1 4.4 H 3.45 M 20.55 12 h -8.55 M 8.2 12 H 3.45 M 20.55 19.6 h -4.75 M 12 19.6 H 3.45 M 13.9 2.5 v 3.8 M 8.2 10.1 v 3.8 M 15.8 17.7 v 3.8")
    }
    // ---- U ----
    val Undo: ImageVector by lazy {
        stroke("Undo", "M 21.5 20.906 c 0 -8.312 -5.938 -13.062 -14.25 -13.062 H 2.5 M 7.25 3.094 L 2.5 7.844 l 4.75 4.75", autoMirror = true)
    }
    // ---- V ----
    val Videocam: ImageVector by lazy {
        stroke("Videocam", "M 5.581 5.838 h 7.189 A 3.081 3.081 0 0 1 15.851 8.919 v 6.162 a 3.081 3.081 0 0 1 -3.081 3.081 h -7.189 a 3.081 3.081 0 0 1 -3.081 -3.081 V 8.919 a 3.081 3.081 0 0 1 3.081 -3.081 z M 15.851 10.459 l 5.649 -3.081 v 9.243 l -5.649 -3.081 z")
    }
    val VolumeOff: ImageVector by lazy {
        stroke("VolumeOff", "M 11.374 4.802 a 0.69 0.69 0 0 0 -1.183 -0.493 L 6.049 8.056 H 3.486 a 0.986 0.986 0 0 0 -0.986 0.986 v 5.916 a 0.986 0.986 0 0 0 0.986 0.986 h 2.564 l 4.141 3.747 a 0.69 0.69 0 0 0 1.183 -0.493 z M 16.304 9.042 l 4.93 5.916 M 21.233 9.042 l -4.93 5.916", autoMirror = true)
    }
    val VolumeUp: ImageVector by lazy {
        stroke("VolumeUp", "M 11.374 4.802 a 0.69 0.69 0 0 0 -1.183 -0.493 L 6.049 8.056 H 3.486 a 0.986 0.986 0 0 0 -0.986 0.986 v 5.916 a 0.986 0.986 0 0 0 0.986 0.986 h 2.564 l 4.141 3.747 a 0.69 0.69 0 0 0 1.183 -0.493 z M 15.811 8.549 a 4.93 4.93 0 0 1 0 6.902 M 18.769 5.591 a 8.874 8.874 0 0 1 0 12.818", autoMirror = true)
    }
    // ---- W ----
    val Waiting: ImageVector by lazy {
        stroke("Waiting", "M 5.35 21.5 h 13.3 M 5.35 2.5 h 13.3 M 16.75 21.5 v -3.961 a 1.9 1.9 0 0 0 -0.56 -1.349 L 12 12 l -4.19 4.19 A 1.9 1.9 0 0 0 7.25 17.538 V 21.5 M 7.25 2.5 v 3.961 a 1.9 1.9 0 0 0 0.56 1.349 L 12 12 l 4.19 -4.19 A 1.9 1.9 0 0 0 16.75 6.462 V 2.5")
    }
    val Warning: ImageVector by lazy {
        stroke("Warning", "M 10.33 4.457 L 2.763 17.525 A 1.965 1.965 0 0 0 4.434 20.473 h 15.132 a 1.965 1.965 0 0 0 1.67 -2.948 L 13.67 4.457 a 1.965 1.965 0 0 0 -3.341 0 z M 12 9.173 v 4.422 M 12 16.838 v 0.01")
    }
    val Widget: ImageVector by lazy {
        stroke("Widget", "M 5.139 2.5 h 3.167 A 2.639 2.639 0 0 1 10.944 5.139 v 3.167 A 2.639 2.639 0 0 1 8.306 10.944 h -3.167 A 2.639 2.639 0 0 1 2.5 8.306 v -3.167 A 2.639 2.639 0 0 1 5.139 2.5 z M 15.694 2.5 h 3.167 A 2.639 2.639 0 0 1 21.5 5.139 v 3.167 A 2.639 2.639 0 0 1 18.861 10.944 h -3.167 A 2.639 2.639 0 0 1 13.056 8.306 v -3.167 A 2.639 2.639 0 0 1 15.694 2.5 z M 5.139 13.056 h 3.167 a 2.639 2.639 0 0 1 2.639 2.639 v 3.167 A 2.639 2.639 0 0 1 8.306 21.5 h -3.167 A 2.639 2.639 0 0 1 2.5 18.861 v -3.167 A 2.639 2.639 0 0 1 5.139 13.056 z M 13.056 17.278 a 4.222 4.222 0 1 0 8.444 0 a 4.222 4.222 0 1 0 -8.444 0")
    }
    val Wlan: ImageVector by lazy {
        stroke("Wlan", "M 12 19.121 h 0.01 M 2.5 8.5 a 14.25 14.25 0 0 1 19 0 M 5.35 12.338 a 9.5 9.5 0 0 1 13.3 0 M 8.675 15.73 a 4.75 4.75 0 0 1 6.65 0")
    }
}
