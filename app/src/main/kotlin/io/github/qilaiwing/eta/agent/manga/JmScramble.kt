package io.github.qilaiwing.eta.agent.manga

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect

/**
 * JM 切片图反混淆引擎。
 *
 * Phase 0 实测 MAD 量化真值（2026-12-02，album=1494553，scramble_id=220980）：
 * 1. `filename` 参与 MD5 前**必须去除扩展名**（如 `"00002.webp"` -> `"00002"`）；
 *    实测 `00002.webp` (1280x1853, 余5)：去扩展名 `num=12` 原图接缝 MAD 71.16 -> 重组后 12.81，
 *    而带扩展名 `num=2` 重组后 MAD 48.64（完全错位）。
 * 2. 切块余数 `height % num` 归**第一输出块（顶部 `dstTop = 0`，来源原图底部 `srcTop = height - baseH - over`）**；
 *    实测 `00002.webp` 余数归顶 MAD=12.81 vs 余数归底 MAD=70.98。
 */
internal object JmScramble {
    const val DEFAULT_SCRAMBLE_ID = 220980
    private const val THRESHOLD_OLD = 268850
    private const val THRESHOLD_NEW = 421926

    /** 普通漫画页像素数上限（8MP）：在此阈值内一律原尺寸重组再按需缩放，确保零接缝错位且压低瞬时内存峰值。 */
    const val FULL_RES_RECOMBINE_MAX_PIXELS = 8_000_000L

    data class SliceSegment(
        val srcTop: Int,
        val dstTop: Int,
        val height: Int,
    )

    fun stripExtension(filename: String): String {
        val cleanName = filename.substringAfterLast('/').substringAfterLast('\\').trim()
        val dot = cleanName.lastIndexOf('.')
        return if (dot > 0) cleanName.substring(0, dot) else cleanName
    }

    /**
     * 计算切片数量 `num`：
     * - `aid < scrambleId` 返回 `0`（不切片）
     * - `aid < 268850` 返回 `10`
     * - `aid < 421926` 取 `x = 10`；否则 `x = 8`
     * - `md5("${aid}${stripExtension(filename)}")` 末位字符 ASCII 码对 `x` 取模，`mod * 2 + 2`
     */
    fun getNum(
        scrambleId: Int,
        aid: Int,
        filename: String,
    ): Int {
        if (aid <= 0) return 0
        val effectiveScrambleId = if (scrambleId > 0) scrambleId else DEFAULT_SCRAMBLE_ID
        if (aid < effectiveScrambleId) return 0
        if (aid < THRESHOLD_OLD) return 10
        val baseName = stripExtension(filename)
        if (baseName.isEmpty()) return 0
        val x = if (aid < THRESHOLD_NEW) 10 else 8
        val hash = JmCrypto.md5Hex("$aid$baseName")
        val lastCode = hash[hash.length - 1].code
        return (lastCode % x) * 2 + 2
    }

    /**
     * 纯函数计算切块映射计划：从原图底部向上依次切块，逆序贴到目标图顶部。
     * 余数 `height % num` 归第一输出块（`dstTop = 0`，来源原图底部 `srcTop = height - (baseH + over)`）。
     */
    fun planSlices(height: Int, num: Int): List<SliceSegment> {
        if (height <= 0 || num <= 1) {
            return if (height > 0) listOf(SliceSegment(0, 0, height)) else emptyList()
        }
        val effectiveNum = num.coerceAtMost(height)
        val baseH = height / effectiveNum
        val over = height % effectiveNum
        val slices = ArrayList<SliceSegment>(effectiveNum)
        var dstTop = 0
        for (i in 0 until effectiveNum) {
            val sliceH = baseH + if (i == 0) over else 0
            val srcTop = if (i == 0) {
                height - sliceH
            } else {
                height - over - baseH * (i + 1)
            }
            slices.add(SliceSegment(srcTop = srcTop, dstTop = dstTop, height = sliceH))
            dstTop += sliceH
        }
        return slices
    }

    fun isGifBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 6) return false
        val is87a = bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            bytes[4] == '7'.code.toByte() &&
            bytes[5] == 'a'.code.toByte()
        val is89a = bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            bytes[4] == '9'.code.toByte() &&
            bytes[5] == 'a'.code.toByte()
        return is87a || is89a
    }

    /**
     * 通过文件头魔数校验图片格式，过滤掉 CDN 返回的 HTML/错误文本页。
     */
    fun detectImageMime(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if ((bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        ) {
            return "image/jpeg"
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() &&
            bytes[3] == 'G'.code.toByte()
        ) {
            return "image/png"
        }
        // GIF
        if (isGifBytes(bytes)) return "image/gif"
        // WebP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return null
    }

    /**
     * 重组位图：`num <= 1` 或 GIF 直接透传；否则按 [planSlices] 精确搬运像素行到新位图。
     *
     * 按切块复用单块像素缓冲执行 `getPixels`/`setPixels`，在真机上无 Canvas 重采样损耗且峰值临时内存极小，
     * 同时对只读硬件位图兜底使用 `Canvas.drawBitmap`。
     */
    fun recombine(
        source: Bitmap,
        num: Int,
        isGif: Boolean = false,
    ): Bitmap {
        if (isGif || num <= 1 || source.height <= 1 || source.width <= 0) {
            return source
        }
        val slices = planSlices(source.height, num)
        val width = source.width
        val config = source.config?.takeIf { it != Bitmap.Config.HARDWARE } ?: Bitmap.Config.ARGB_8888
        val output = try {
            Bitmap.createBitmap(width, source.height, config)
        } catch (oom: OutOfMemoryError) {
            throw MangaException(MangaErrorCode.IMAGE_DECODE, "内存不足，无法重组漫画页", oom)
        }
        if (source.config == Bitmap.Config.HARDWARE) {
            val canvas = Canvas(output)
            val srcRect = Rect()
            val dstRect = Rect()
            for (slice in slices) {
                srcRect.set(0, slice.srcTop, width, slice.srcTop + slice.height)
                dstRect.set(0, slice.dstTop, width, slice.dstTop + slice.height)
                canvas.drawBitmap(source, srcRect, dstRect, null)
            }
            return output
        }
        val maxSliceH = slices.maxOfOrNull { it.height } ?: return output
        val buffer = try {
            IntArray(width * maxSliceH)
        } catch (oom: OutOfMemoryError) {
            output.recycle()
            throw MangaException(MangaErrorCode.IMAGE_DECODE, "内存不足，无法重组漫画页", oom)
        }
        for (slice in slices) {
            source.getPixels(buffer, 0, width, 0, slice.srcTop, width, slice.height)
            output.setPixels(buffer, 0, width, 0, slice.dstTop, width, slice.height)
        }
        return output
    }

    /**
     * 安全解码并反混淆图片字节：
     * - 普通页（`w * h <= 16MP`）严格按 `inSampleSize = 1` 解码并完成精确重组，避免缩放舍入产生接缝；
     * - 重组后若超过 [maxOutputWidthPx]，再执行一次高质量等比缩放以节省阅读器内存；
     * - 仅极端巨图（`> 16MP`）才先降采样保护；全程捕获 [OutOfMemoryError] 转为可恢复错误。
     */
    fun decodeAndRecombine(
        bytes: ByteArray,
        num: Int,
        maxOutputWidthPx: Int = 2048,
    ): Bitmap {
        if (detectImageMime(bytes) == null) {
            throw MangaException(MangaErrorCode.IMAGE_DECODE, "图片数据损坏或非有效图片格式")
        }
        val isGif = isGifBytes(bytes)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) {
            throw MangaException(MangaErrorCode.IMAGE_DECODE, "无法解析图片尺寸")
        }

        val totalPixels = rawW.toLong() * rawH.toLong()
        var sampleSize = 1
        if (totalPixels > FULL_RES_RECOMBINE_MAX_PIXELS) {
            while ((rawW / sampleSize).toLong() * (rawH / sampleSize).toLong() > FULL_RES_RECOMBINE_MAX_PIXELS) {
                sampleSize *= 2
            }
        }

        val decoded = try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: throw MangaException(MangaErrorCode.IMAGE_DECODE, "图片解码失败")
        } catch (oom: OutOfMemoryError) {
            throw MangaException(MangaErrorCode.IMAGE_DECODE, "内存不足，图片解码失败", oom)
        }

        val recombined = try {
            if (!isGif && num > 1) {
                val out = recombine(decoded, num, isGif = false)
                if (out !== decoded) decoded.recycle()
                out
            } else {
                decoded
            }
        } catch (e: MangaException) {
            if (!decoded.isRecycled) decoded.recycle()
            throw e
        }

        if (maxOutputWidthPx > 0 && recombined.width > maxOutputWidthPx) {
            val targetH = ((recombined.height.toLong() * maxOutputWidthPx) / recombined.width)
                .toInt()
                .coerceAtLeast(1)
            return try {
                val scaled = Bitmap.createScaledBitmap(recombined, maxOutputWidthPx, targetH, true)
                if (scaled !== recombined) recombined.recycle()
                scaled
            } catch (_: OutOfMemoryError) {
                // 缩放失败时退回已重组原图，不影响正常阅读
                recombined
            }
        }
        return recombined
    }
}
