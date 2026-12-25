package io.github.qilaiwing.eta.agent.virtualdisplay

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.Surface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 虚拟屏旋转几何约定：
 *
 * [Surface.ROTATION_90] 等常量来自 [android.view.Display.getRotation]，表示**逻辑画面内容**
 * 相对于设备/虚拟屏自然方向（即 ImageReader 输出缓冲的自然方向）的旋转角度，方向与物理设备
 * 旋转相反。例如 Display 返回 ROTATION_90 时，逻辑正向内容已顺时针旋转 90° 画入自然方向缓冲，
 * 因此从缓冲恢复逻辑正向位图需要逆变换：ROTATION_90 -> 顺时针 270°（即逆时针 90°），
 * ROTATION_270 -> 顺时针 90°，ROTATION_180 -> 180°，ROTATION_0 -> 0°。
 *
 * 90/270 旋转会交换宽高，快照的 width/height 始终表示当前逻辑正向显示尺寸。
 */
internal object VirtualDisplayGeometry {

    enum class OrientationHint {
        LANDSCAPE,
        PORTRAIT,
        UNKNOWN,
    }

    data class DisplayGeometry(
        val logicalWidth: Int,
        val logicalHeight: Int,
        val rotation: Int,
        val rotatesWithContent: Boolean,
        val forcedByHint: Boolean = false,
    )

    /**
     * 一帧原始缓冲到逻辑正向帧的确定性变换。
     *
     * 兼容三种真机输出：
     * 1. 标准 `FLAG_ROTATES_WITH_CONTENT`：ImageReader 保持自然缓冲尺寸，内容已按 Display
     *    旋转画入，需要逆旋转；
     * 2. SurfaceFlinger / ROM 已直接输出逻辑方向尺寸（例如旋转后 surface buffer 已交换），
     *    不能再二次旋转；
     * 3. 固定自然缓冲但内容被系统按比例 letterbox/pillarbox（常见于旋转标志未生效或 surface
     *    与逻辑宽高比不一致）：内容保持正向，只裁出中间/顶部的逻辑比例内容带，再映射到逻辑尺寸。
     */
    data class FrameTransform(
        val sourceWidth: Int,
        val sourceHeight: Int,
        val cropLeft: Int,
        val cropTop: Int,
        val cropWidth: Int,
        val cropHeight: Int,
        val rotateClockwiseDegrees: Int,
        val outputWidth: Int,
        val outputHeight: Int,
        val letterboxed: Boolean,
    ) {
        val cropFull: Boolean
            get() = cropLeft == 0 && cropTop == 0 && cropWidth == sourceWidth && cropHeight == sourceHeight
    }

    /** 非黑内容在缓冲中的包围盒（坐标含端点）。 */
    data class ContentBounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = (right - left + 1).coerceAtLeast(0)
        val height: Int get() = (bottom - top + 1).coerceAtLeast(0)
    }

    fun normalizeRotation(rotation: Int): Int = when (rotation) {
        Surface.ROTATION_90, Surface.ROTATION_180, Surface.ROTATION_270 -> rotation
        else -> Surface.ROTATION_0
    }

    /** 将 ActivityInfo.screenOrientation 归类为横屏/竖屏/未知（传感器与未指定方向交给运行时判断）。 */
    fun classifyScreenOrientation(screenOrientation: Int): OrientationHint = when (screenOrientation) {
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
        ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
        -> OrientationHint.LANDSCAPE
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
        -> OrientationHint.PORTRAIT
        else -> OrientationHint.UNKNOWN
    }

    /** 按目标方向预判把虚拟屏自然尺寸调整为横屏/竖屏（宽高交换）。 */
    fun orientedPhysicalSize(
        physicalWidth: Int,
        physicalHeight: Int,
        hint: OrientationHint,
    ): Pair<Int, Int> {
        if (physicalWidth <= 0 || physicalHeight <= 0) return physicalWidth to physicalHeight
        return when (hint) {
            OrientationHint.LANDSCAPE ->
                if (physicalWidth >= physicalHeight) physicalWidth to physicalHeight else physicalHeight to physicalWidth
            OrientationHint.PORTRAIT ->
                if (physicalWidth <= physicalHeight) physicalWidth to physicalHeight else physicalHeight to physicalWidth
            OrientationHint.UNKNOWN -> physicalWidth to physicalHeight
        }
    }

    fun matchesOrientationHint(width: Int, height: Int, hint: OrientationHint): Boolean {
        if (width <= 0 || height <= 0) return false
        return when (hint) {
            OrientationHint.LANDSCAPE -> width >= height
            OrientationHint.PORTRAIT -> width <= height
            OrientationHint.UNKNOWN -> true
        }
    }

    /**
     * 复用已有虚拟屏前判断：明确方向的目标应用与当前建屏自然尺寸不匹配时，
     * 必须在启动前重建为匹配的自然方向，而不是等系统异步旋转。
     */
    fun needsOrientationRebuild(
        physicalWidth: Int,
        physicalHeight: Int,
        targetOrientationHint: OrientationHint,
    ): Boolean {
        if (physicalWidth <= 0 || physicalHeight <= 0) return false
        if (targetOrientationHint == OrientationHint.UNKNOWN) return false
        return !matchesOrientationHint(physicalWidth, physicalHeight, targetOrientationHint)
    }

    /** 选择能产生目标方向逻辑尺寸的 Display rotation，同时尽量保留已有的 180/270 方向。 */
    private fun rotationForOrientation(
        physicalWidth: Int,
        physicalHeight: Int,
        currentRotation: Int,
        targetOrientationHint: OrientationHint,
    ): Int {
        val normalized = normalizeRotation(currentRotation)
        val desiredSwapped = when (targetOrientationHint) {
            OrientationHint.LANDSCAPE -> physicalWidth < physicalHeight
            OrientationHint.PORTRAIT -> physicalWidth > physicalHeight
            OrientationHint.UNKNOWN -> false
        }
        return if (desiredSwapped) {
            if (normalized == Surface.ROTATION_90 || normalized == Surface.ROTATION_270) normalized else Surface.ROTATION_90
        } else {
            if (normalized == Surface.ROTATION_0 || normalized == Surface.ROTATION_180) normalized else Surface.ROTATION_0
        }
    }

    fun swapsDimensions(rotation: Int): Boolean {
        val normalized = normalizeRotation(rotation)
        return normalized == Surface.ROTATION_90 || normalized == Surface.ROTATION_270
    }

    fun logicalWidth(physicalWidth: Int, physicalHeight: Int, rotation: Int): Int =
        if (swapsDimensions(rotation)) physicalHeight else physicalWidth

    fun logicalHeight(physicalWidth: Int, physicalHeight: Int, rotation: Int): Int =
        if (swapsDimensions(rotation)) physicalWidth else physicalHeight

    /** 将 ImageReader 自然方向缓冲恢复为逻辑正向位图时，需要顺时针旋转的角度。 */
    fun clockwiseDegreesToLogical(rotation: Int): Int = when (normalizeRotation(rotation)) {
        Surface.ROTATION_90 -> 270
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 90
        else -> 0
    }

    /** 对外（observe_screen / 诊断）展示的旋转角度（0/90/180/270）。 */
    fun rotationDegrees(rotation: Int): Int = when (normalizeRotation(rotation)) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    /**
     * 解析虚拟屏当前逻辑几何：
     * - DisplayInfo / getRealSize 上报的逻辑宽高优先（它们来自 WindowManager 的当前旋转结果）；
     * - 当上报逻辑尺寸与 rotation 不一致时：上报已交换但 rotation 仍为 0（部分 ROM 监听/缓存
     *   不同步）则推断为 90° 旋转；rotation 已为 90/270 但上报仍是自然尺寸时以 rotation 推导为准；
     * - 都不可用时按物理自然尺寸 + rotation 推导。
     */
    fun resolveDisplayGeometry(
        physicalWidth: Int,
        physicalHeight: Int,
        displayRotation: Int,
        reportedLogicalWidth: Int? = null,
        reportedLogicalHeight: Int? = null,
        displayFlags: Int = 0,
        targetOrientationHint: OrientationHint = OrientationHint.UNKNOWN,
    ): DisplayGeometry {
        val physicalW = physicalWidth.coerceAtLeast(1)
        val physicalH = physicalHeight.coerceAtLeast(1)
        val rotation = normalizeRotation(displayRotation)
        val derivedWidth = logicalWidth(physicalW, physicalH, rotation)
        val derivedHeight = logicalHeight(physicalW, physicalH, rotation)
        val rotatesWithContent =
            (displayFlags and CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT) != 0
        val rawW = reportedLogicalWidth?.takeIf { it > 0 }
        val rawH = reportedLogicalHeight?.takeIf { it > 0 }
        val resolved = if (rawW == null || rawH == null) {
            DisplayGeometry(derivedWidth, derivedHeight, rotation, rotatesWithContent)
        } else {
            val rawSwapped = isSwappedOrientation(rawW, rawH, physicalW, physicalH)
            val rotationSwapped = swapsDimensions(rotation)
            when {
                rawSwapped == rotationSwapped -> DisplayGeometry(rawW, rawH, rotation, rotatesWithContent)
                rawSwapped -> {
                    // 上报逻辑宽高已经交换，但 rotation 字段滞后（常见为仍返回 0）。
                    DisplayGeometry(rawW, rawH, Surface.ROTATION_90, rotatesWithContent)
                }
                else -> DisplayGeometry(derivedWidth, derivedHeight, rotation, rotatesWithContent)
            }
        }
        // 明确横屏/竖屏应用但系统未旋转/上报逻辑方向与目标不符（含 rotation 滞后或建屏自然方向
        // 被系统反向旋转）：按目标方向强制逻辑画幅与 rotation，随后由帧变换按 letterbox/自然缓冲
        // 或已旋转内容归一化，避免二次交换回竖屏。
        if (targetOrientationHint != OrientationHint.UNKNOWN &&
            !matchesOrientationHint(resolved.logicalWidth, resolved.logicalHeight, targetOrientationHint)
        ) {
            val (forcedWidth, forcedHeight) = orientedPhysicalSize(physicalW, physicalH, targetOrientationHint)
            return resolved.copy(
                logicalWidth = forcedWidth,
                logicalHeight = forcedHeight,
                rotation = rotationForOrientation(physicalW, physicalH, resolved.rotation, targetOrientationHint),
                forcedByHint = true,
            )
        }
        return resolved
    }

    /**
     * 计算原始缓冲到逻辑正向帧的变换（纯几何，不读取像素）。
     *
     * @param rotatesWithContent 虚拟屏 Display 是否真正带 FLAG_ROTATES_WITH_CONTENT。
     *   该标志存在时系统把逻辑内容旋转画入自然缓冲；缺失时系统按固定自然方向做 letterbox。
     * @param letterboxTopOverride 仅 letterbox 场景可用；由内容带检测给出更精确的顶部偏移。
     * @param targetOrientationHint 目标应用方向提示；仅用于明确 forced 场景的可读性与兜底。
     * @param geometryForcedByHint 逻辑画幅是由目标方向提示强制推导（系统未真正旋转）时为 true：
     *   此时不能按 rotation 值假定内容已经旋转画入自然缓冲，应走 letterbox 内容带归一化。
     */
    fun resolveFrameTransform(
        bufferWidth: Int,
        bufferHeight: Int,
        physicalWidth: Int,
        physicalHeight: Int,
        logicalWidth: Int,
        logicalHeight: Int,
        displayRotation: Int,
        rotatesWithContent: Boolean = true,
        letterboxTopOverride: Int? = null,
        targetOrientationHint: OrientationHint = OrientationHint.UNKNOWN,
        geometryForcedByHint: Boolean = false,
    ): FrameTransform {
        val bw = bufferWidth.coerceAtLeast(1)
        val bh = bufferHeight.coerceAtLeast(1)
        val pw = physicalWidth.coerceAtLeast(1)
        val ph = physicalHeight.coerceAtLeast(1)
        val lw = logicalWidth.coerceAtLeast(1)
        val lh = logicalHeight.coerceAtLeast(1)
        val rotation = normalizeRotation(displayRotation)
        val logicalOrientationSwapped = isSwappedOrientation(lw, lh, pw, ph)
        val bufferMatchesPhysical = bw == pw && bh == ph
        val bufferMatchesLogical = bw == lw && bh == lh
        val bufferMatchesLogicalOrientation = orientationMatches(bw, bh, lw, lh)
        val allowRotation = rotatesWithContent && !geometryForcedByHint

        fun fullTransform(degrees: Int): FrameTransform = FrameTransform(
            sourceWidth = bw,
            sourceHeight = bh,
            cropLeft = 0,
            cropTop = 0,
            cropWidth = bw,
            cropHeight = bh,
            rotateClockwiseDegrees = degrees,
            outputWidth = lw,
            outputHeight = lh,
            letterboxed = false,
        )

        fun letterboxTransform(): FrameTransform {
            val scale = min(bw.toFloat() / lw.toFloat(), bh.toFloat() / lh.toFloat())
            val contentWidth = (lw * scale).roundToInt().coerceIn(1, bw)
            val contentHeight = (lh * scale).roundToInt().coerceIn(1, bh)
            val centeredLeft = (bw - contentWidth) / 2
            val centeredTop = (bh - contentHeight) / 2
            val left = centeredLeft
            val top = (letterboxTopOverride ?: centeredTop).coerceIn(0, (bh - contentHeight).coerceAtLeast(0))
            return FrameTransform(
                sourceWidth = bw,
                sourceHeight = bh,
                cropLeft = left,
                cropTop = top,
                cropWidth = contentWidth,
                cropHeight = contentHeight,
                rotateClockwiseDegrees = 0,
                outputWidth = lw,
                outputHeight = lh,
                letterboxed = true,
            )
        }

        // 1. 缓冲保持建屏自然尺寸（标准 ImageReader 路径）。
        if (bufferMatchesPhysical) {
            if (logicalOrientationSwapped) {
                return if (allowRotation && (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270)) {
                    fullTransform(clockwiseDegreesToLogical(rotation))
                } else {
                    // 标志缺失/系统未旋转内容/目标方向提示强制：自然缓冲内是正向 letterbox 内容带。
                    letterboxTransform()
                }
            }
            if (rotation == Surface.ROTATION_180 && allowRotation) {
                return fullTransform(180)
            }
            return fullTransform(0)
        }

        // 2. 缓冲尺寸已经等于逻辑尺寸（ROM 已旋转/重分配 surface buffer）。
        if (bufferMatchesLogical) {
            return when {
                rotation == Surface.ROTATION_180 && allowRotation && bw == pw && bh == ph ->
                    fullTransform(180)
                else -> fullTransform(0)
            }
        }

        // 3. 缓冲比例方向已与逻辑一致（可能已被系统缩放/裁剪为逻辑方向）。
        if (bufferMatchesLogicalOrientation) {
            val degrees = if (rotation == Surface.ROTATION_180 && allowRotation) 180 else 0
            return fullTransform(degrees)
        }

        // 4. 缓冲方向与逻辑方向不同：自然缓冲内要么是旋转后的内容，要么是正向 letterbox 内容。
        if (logicalOrientationSwapped) {
            return if (allowRotation && (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270)) {
                fullTransform(clockwiseDegreesToLogical(rotation))
            } else {
                letterboxTransform()
            }
        }
        val degrees = when {
            allowRotation && rotation == Surface.ROTATION_180 -> 180
            allowRotation && (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) ->
                clockwiseDegreesToLogical(rotation)
            else -> 0
        }
        return fullTransform(degrees)
    }

    /**
     * 真实强制兜底：端口/横屏目标但 DisplayInfo 始终竖屏（rotation=0），且缓冲为竖屏
     * 内容带时，按物理宽高比判断内容带方向。这里用物理长短边比约束内容带比例，
     * 避免把竖屏应用的横向 Banner 误判成横屏画面。
     */
    fun detectStrongContentBandOrientation(
        source: Bitmap,
        physicalWidth: Int,
        physicalHeight: Int,
    ): OrientationHint? {
        val bounds = detectContentBounds(source) ?: return null
        val sourceW = source.width
        val sourceH = source.height
        if (sourceW <= 0 || sourceH <= 0) return null
        val contentWidth = bounds.width
        val contentHeight = bounds.height
        if (contentWidth <= 0 || contentHeight <= 0) return null
        val expectedRatio = max(physicalWidth, physicalHeight).toFloat() /
            min(physicalWidth, physicalHeight).coerceAtLeast(1).toFloat()
        val minRatio = expectedRatio * 0.65f
        val maxRatio = expectedRatio * 1.35f
        return if (sourceW <= sourceH) {
            if (contentWidth >= sourceW * 0.85f &&
                contentHeight <= sourceH * 0.78f &&
                contentWidth > contentHeight * 1.2f
            ) {
                val ratio = contentWidth.toFloat() / contentHeight.toFloat()
                if (ratio in minRatio..maxRatio) OrientationHint.LANDSCAPE else null
            } else {
                null
            }
        } else {
            if (contentHeight >= sourceH * 0.85f &&
                contentWidth <= sourceW * 0.78f &&
                contentHeight > contentWidth * 1.2f
            ) {
                val ratio = contentHeight.toFloat() / contentWidth.toFloat()
                if (ratio in minRatio..maxRatio) OrientationHint.PORTRAIT else null
            } else {
                null
            }
        }
    }

    private fun isSwappedOrientation(
        width: Int,
        height: Int,
        physicalWidth: Int,
        physicalHeight: Int,
    ): Boolean {
        if (width <= 0 || height <= 0) return false
        if (physicalWidth == physicalHeight) {
            return width == physicalHeight && height == physicalWidth && width != height
        }
        return (width > height) != (physicalWidth > physicalHeight)
    }

    fun orientationMatches(width: Int, height: Int, otherWidth: Int, otherHeight: Int): Boolean =
        (width > height) == (otherWidth > otherHeight) ||
            (width == height && otherWidth == otherHeight)

    /**
     * 返回新的逻辑正向 ARGB_8888 位图，不修改也不回收 [source]。
     * 0° 时返回深拷贝，保证调用方可独立回收。
     */
    fun rotateLogicalUpright(source: Bitmap, displayRotation: Int): Bitmap =
        rotateBitmapDegrees(source, clockwiseDegreesToLogical(displayRotation))

    fun rotateBitmapDegrees(source: Bitmap, clockwiseDegrees: Int): Bitmap {
        val normalized = ((clockwiseDegrees % 360) + 360) % 360
        if (normalized == 0) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        return if (rotated === source) source.copy(Bitmap.Config.ARGB_8888, false) else rotated
    }

    /**
     * 将原始帧按 [transform] 裁剪/旋转并缩放到逻辑尺寸（或按长边上限输出预览）。
     * 返回位图归调用方所有，不会复用/回收 [source]。
     */
    fun transformFrameBitmap(
        source: Bitmap,
        transform: FrameTransform,
        maxLongSide: Int? = null,
    ): Bitmap {
        var working: Bitmap = if (transform.cropFull) {
            source
        } else {
            Bitmap.createBitmap(
                source,
                transform.cropLeft.coerceIn(0, (source.width - 1).coerceAtLeast(0)),
                transform.cropTop.coerceIn(0, (source.height - 1).coerceAtLeast(0)),
                transform.cropWidth.coerceIn(1, source.width - transform.cropLeft.coerceAtLeast(0)),
                transform.cropHeight.coerceIn(1, source.height - transform.cropTop.coerceAtLeast(0)),
            )
        }
        try {
            if (transform.rotateClockwiseDegrees != 0) {
                val rotated = rotateBitmapDegrees(working, transform.rotateClockwiseDegrees)
                if (working !== source && working !== rotated && !working.isRecycled) {
                    working.recycle()
                }
                working = rotated
            }
            val outputWidth = transform.outputWidth.coerceAtLeast(1)
            val outputHeight = transform.outputHeight.coerceAtLeast(1)
            val targetWidth: Int
            val targetHeight: Int
            if (maxLongSide != null && maxLongSide > 0) {
                val longest = max(outputWidth, outputHeight)
                val ratio = if (longest > maxLongSide) maxLongSide.toFloat() / longest.toFloat() else 1f
                targetWidth = (outputWidth * ratio).roundToInt().coerceAtLeast(1)
                targetHeight = (outputHeight * ratio).roundToInt().coerceAtLeast(1)
            } else {
                targetWidth = outputWidth
                targetHeight = outputHeight
            }
            if (working.width == targetWidth && working.height == targetHeight) {
                return if (working === source) {
                    source.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    working
                }
            }
            val scaled = Bitmap.createScaledBitmap(working, targetWidth, targetHeight, true)
            if (working !== source && working !== scaled && !working.isRecycled) {
                working.recycle()
            }
            return scaled
        } catch (throwable: Throwable) {
            if (working !== source && !working.isRecycled) working.recycle()
            throw throwable
        }
    }

    /**
     * UI 预览专用：常规旋转路径先缩放自然缓冲再旋转，避免每帧做全尺寸旋转；
     * letterbox 或已逻辑方向路径先裁剪/旋转再缩放。
     */
    fun transformPreviewBitmap(
        source: Bitmap,
        transform: FrameTransform,
        maxLongSide: Int,
    ): Bitmap {
        val outputWidth = transform.outputWidth.coerceAtLeast(1)
        val outputHeight = transform.outputHeight.coerceAtLeast(1)
        val longest = max(outputWidth, outputHeight)
        val ratio = if (longest > maxLongSide) maxLongSide.toFloat() / longest.toFloat() else 1f
        val targetLogicalWidth = (outputWidth * ratio).roundToInt().coerceAtLeast(1)
        val targetLogicalHeight = (outputHeight * ratio).roundToInt().coerceAtLeast(1)
        val degrees = ((transform.rotateClockwiseDegrees % 360) + 360) % 360
        if (transform.cropFull && (degrees == 90 || degrees == 270)) {
            val targetPhysicalWidth = targetLogicalHeight
            val targetPhysicalHeight = targetLogicalWidth
            val scaled = if (source.width == targetPhysicalWidth && source.height == targetPhysicalHeight) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                Bitmap.createScaledBitmap(source, targetPhysicalWidth, targetPhysicalHeight, true)
            }
            val rotated = runCatching { rotateBitmapDegrees(scaled, degrees) }.getOrElse { throwable ->
                if (!scaled.isRecycled) scaled.recycle()
                throw throwable
            }
            if (rotated !== scaled && !scaled.isRecycled) scaled.recycle()
            return rotated
        }
        return transformFrameBitmap(source, transform, maxLongSide)
    }

    /** 采样检测非黑内容包围盒；全黑/空图返回 null。 */
    fun detectContentBounds(source: Bitmap): ContentBounds? {
        if (source.width <= 0 || source.height <= 0) return null
        val stepX = (source.width / 32).coerceAtLeast(1)
        val stepY = (source.height / 64).coerceAtLeast(1)
        var minX = Int.MAX_VALUE
        var maxX = -1
        var minY = Int.MAX_VALUE
        var maxY = -1
        var y = 0
        while (y < source.height) {
            var x = 0
            while (x < source.width) {
                val pixel = source.getPixel(x, y)
                if ((pixel and 0x00FFFFFF) != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += stepX
            }
            y += stepY
        }
        if (maxX < minX || maxY < minY) return null
        return ContentBounds(
            left = minX,
            top = minY,
            right = (maxX + stepX - 1).coerceAtMost(source.width - 1),
            bottom = (maxY + stepY - 1).coerceAtMost(source.height - 1),
        )
    }

    fun hasVisibleContent(source: Bitmap): Boolean = detectContentBounds(source) != null

    /**
     * 检测 letterbox 缓冲中正向内容带的顶部偏移：
     * 标准 LogicalDisplay 会把内容居中，但部分 ROM 可能顶对齐；仅在非纯黑内容存在时用于选择
     * 顶部/居中/底部裁剪位置，全部为黑时回退居中。
     */
    fun detectLetterboxTop(source: Bitmap, transform: FrameTransform): Int? {
        if (!transform.letterboxed || transform.cropHeight <= 0) return null
        val centeredTop = (source.height - transform.cropHeight) / 2
        val bottomTop = (source.height - transform.cropHeight).coerceAtLeast(0)
        val bounds = detectContentBounds(source) ?: return centeredTop
        val firstRow = bounds.top
        val lastRow = bounds.bottom
        val tolerance = (transform.cropHeight * 0.2f).roundToInt().coerceAtLeast(4)
        return when {
            firstRow < centeredTop - tolerance && lastRow <= transform.cropHeight + tolerance -> 0
            lastRow > centeredTop + transform.cropHeight + tolerance && firstRow >= bottomTop - tolerance -> bottomTop
            else -> centeredTop
        }
    }
}
