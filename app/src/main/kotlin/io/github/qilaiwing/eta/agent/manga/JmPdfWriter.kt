package io.github.qilaiwing.eta.agent.manga

import java.io.Closeable
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * 零第三方依赖的轻量级 PDF 1.4 流式写入器：
 * - 直接将已反混淆后的 JPEG 字节流通过 `/Filter /DCTDecode` 无膨胀直嵌为独立页面；
 * - 流式逐页写出，峰值内存仅占当前单页 JPEG 字节；
 * - 精准维护对象字节偏移表，输出符合 PDF 1.4 规范的 `xref`、`trailer`、`startxref`、`%%EOF`。
 */
internal class JmPdfWriter(
    private val output: OutputStream,
) : Closeable {

    data class JpegHeader(
        val width: Int,
        val height: Int,
        val components: Int,
        val isProgressive: Boolean = false,
    )

    private val offsets = HashMap<Int, Long>()
    private val pageObjectIds = ArrayList<Int>()
    private var bytesWritten: Long = 0L
    private var nextObjId: Int = 3 // 1 = Catalog, 2 = Pages
    private var finished: Boolean = false

    init {
        writeAscii("%PDF-1.4\n")
        // 标准二进制标识注释（4 个 > 0x7F 字节），确保传输层识别为二进制 PDF
        writeBytes(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
    }

    val pageCount: Int
        get() = pageObjectIds.size

    val writtenBytes: Long
        get() = bytesWritten

    /**
     * 追加一页 JPEG 图像到 PDF 流中。
     *
     * @param jpegBytes 合法 JPEG 字节（以 `FF D8` 开头）
     * @param pixelWidth 图像像素宽度（若 <= 0 自动从 JPEG SOF 头解析）
     * @param pixelHeight 图像像素高度（若 <= 0 自动从 JPEG SOF 头解析）
     */
    fun addJpegPage(
        jpegBytes: ByteArray,
        pixelWidth: Int = 0,
        pixelHeight: Int = 0,
    ) {
        check(!finished) { "PDF 已经完成写入，不能继续添加页面" }
        require(isJpegBytes(jpegBytes)) { "仅支持嵌入有效 JPEG 字节流（需以 FF D8 开头）" }

        val header = parseJpegHeader(jpegBytes)
        val imgWidth = if (pixelWidth > 0) pixelWidth else (header?.width ?: 0)
        val imgHeight = if (pixelHeight > 0) pixelHeight else (header?.height ?: 0)
        require(imgWidth > 0 && imgHeight > 0) { "无法确定 JPEG 图像尺寸（width=$imgWidth, height=$imgHeight）" }

        val colorSpace = when (header?.components) {
            1 -> "/DeviceGray"
            4 -> "/DeviceCMYK"
            else -> "/DeviceRGB"
        }

        val (pageWidthPt, pageHeightPt) = computePageSizePt(imgWidth, imgHeight)
        val wStr = formatPdfNumber(pageWidthPt)
        val hStr = formatPdfNumber(pageHeightPt)

        val imageObjId = nextObjId++
        val contentObjId = nextObjId++
        val pageObjId = nextObjId++

        // 1. Image XObject（直嵌 JPEG 原始压缩流，零二次膨胀）
        beginObject(imageObjId)
        writeAscii(
            "<< /Type /XObject /Subtype /Image " +
                "/Width $imgWidth /Height $imgHeight " +
                "/ColorSpace $colorSpace /BitsPerComponent 8 " +
                "/Filter /DCTDecode /Length ${jpegBytes.size} >>\nstream\n",
        )
        writeBytes(jpegBytes)
        writeAscii("\nendstream\nendobj\n")

        // 2. Page Content Stream
        val contentStreamBytes = "q\n$wStr 0 0 $hStr 0 0 cm\n/Im0 Do\nQ\n"
            .toByteArray(StandardCharsets.US_ASCII)
        beginObject(contentObjId)
        writeAscii("<< /Length ${contentStreamBytes.size} >>\nstream\n")
        writeBytes(contentStreamBytes)
        writeAscii("endstream\nendobj\n")

        // 3. Page Object
        beginObject(pageObjId)
        writeAscii(
            "<< /Type /Page /Parent 2 0 R " +
                "/MediaBox [0 0 $wStr $hStr] " +
                "/Resources << /XObject << /Im0 $imageObjId 0 R >> >> " +
                "/Contents $contentObjId 0 R >>\nendobj\n",
        )

        pageObjectIds.add(pageObjId)
    }

    /**
     * 写出 Pages、Catalog、精确字节偏移的 `xref` 交叉引用表、`trailer`、`startxref` 与 `%%EOF`。
     */
    fun finish(): Long {
        if (finished) return bytesWritten
        require(pageObjectIds.isNotEmpty()) { "PDF 至少需要包含 1 页内容" }

        // Object 2: Pages
        beginObject(PAGES_OBJ_ID)
        val kids = pageObjectIds.joinToString(" ") { "$it 0 R" }
        writeAscii("<< /Type /Pages /Kids [$kids] /Count ${pageObjectIds.size} >>\nendobj\n")

        // Object 1: Catalog
        beginObject(CATALOG_OBJ_ID)
        writeAscii("<< /Type /Catalog /Pages $PAGES_OBJ_ID 0 R >>\nendobj\n")

        val totalObjects = nextObjId // 对象编号 0 .. nextObjId-1
        val xrefOffset = bytesWritten
        writeAscii("xref\n")
        writeAscii("0 $totalObjects\n")
        writeAscii("0000000000 65535 f \n")
        for (objId in 1 until totalObjects) {
            val offset = offsets[objId]
                ?: error("PDF 对象 $objId 偏移量缺失")
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offset))
        }

        writeAscii(
            "trailer\n<< /Size $totalObjects /Root $CATALOG_OBJ_ID 0 R >>\n" +
                "startxref\n$xrefOffset\n%%EOF\n",
        )
        output.flush()
        finished = true
        return bytesWritten
    }

    override fun close() {
        if (!finished && pageObjectIds.isNotEmpty()) {
            finish()
        } else {
            runCatching { output.flush() }
        }
    }

    private fun beginObject(objId: Int) {
        offsets[objId] = bytesWritten
        writeAscii("$objId 0 obj\n")
    }

    private fun writeAscii(text: String) {
        val data = text.toByteArray(StandardCharsets.US_ASCII)
        output.write(data)
        bytesWritten += data.size
    }

    private fun writeBytes(data: ByteArray) {
        output.write(data)
        bytesWritten += data.size
    }

    companion object {
        private const val CATALOG_OBJ_ID = 1
        private const val PAGES_OBJ_ID = 2

        /** 统一 A4 宽度（pt），阅读器翻页时横向观感一致，竖向按原图比例自然展开。 */
        private const val TARGET_PAGE_WIDTH_PT = 595.0
        private const val MIN_PAGE_PT = 72.0
        private const val MAX_PAGE_PT = 14_400.0 // PDF 1.4 规范页面尺寸上限（200 英寸）

        fun isJpegBytes(bytes: ByteArray): Boolean =
            bytes.size >= 4 &&
                (bytes[0].toInt() and 0xFF) == 0xFF &&
                (bytes[1].toInt() and 0xFF) == 0xD8

        /**
         * 纯 JVM 解析 JPEG SOF 标记，提取像素宽高与色彩通道数。
         */
        fun parseJpegHeader(bytes: ByteArray): JpegHeader? {
            if (!isJpegBytes(bytes)) return null
            var i = 2
            while (i + 3 < bytes.size) {
                while (i < bytes.size && (bytes[i].toInt() and 0xFF) != 0xFF) {
                    i++
                }
                while (i < bytes.size && (bytes[i].toInt() and 0xFF) == 0xFF) {
                    i++
                }
                if (i >= bytes.size) break
                val marker = bytes[i].toInt() and 0xFF
                i++
                // 独立标记（无长度字段）
                if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || marker in 0xD0..0xD7) {
                    continue
                }
                if (marker == 0xDA) {
                    // SOS 之后是图像扫描数据，未遇到 SOF 则终止
                    break
                }
                if (i + 1 >= bytes.size) break
                val segLen = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                if (segLen < 2 || i + segLen > bytes.size) break

                val isSof = (marker in 0xC0..0xC3) ||
                    (marker in 0xC5..0xC7) ||
                    (marker in 0xC9..0xCB) ||
                    (marker in 0xCD..0xCF)
                if (isSof && segLen >= 8 && i + 7 < bytes.size) {
                    val height = ((bytes[i + 3].toInt() and 0xFF) shl 8) or (bytes[i + 4].toInt() and 0xFF)
                    val width = ((bytes[i + 5].toInt() and 0xFF) shl 8) or (bytes[i + 6].toInt() and 0xFF)
                    val components = bytes[i + 7].toInt() and 0xFF
                    if (width > 0 && height > 0) {
                        val isProgressive = marker == 0xC2 || marker == 0xC6 || marker == 0xCA || marker == 0xCE
                        return JpegHeader(
                            width = width,
                            height = height,
                            components = components,
                            isProgressive = isProgressive,
                        )
                    }
                    return null
                }
                i += segLen
            }
            return null
        }

        internal fun computePageSizePt(pixelWidth: Int, pixelHeight: Int): Pair<Double, Double> {
            val aspect = pixelHeight.toDouble() / pixelWidth.coerceAtLeast(1).toDouble()
            var w = TARGET_PAGE_WIDTH_PT
            var h = w * aspect
            if (h > MAX_PAGE_PT) {
                val scale = MAX_PAGE_PT / h
                h = MAX_PAGE_PT
                w = (w * scale).coerceAtLeast(MIN_PAGE_PT)
            } else if (h < MIN_PAGE_PT) {
                h = MIN_PAGE_PT
            }
            return w to h
        }

        private fun formatPdfNumber(value: Double): String {
            val formatted = String.format(Locale.US, "%.2f", value)
            return formatted.trimEnd('0').trimEnd('.')
        }
    }
}
