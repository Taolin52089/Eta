package io.github.qilaiwing.eta.agent.manga

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JmPdfWriterTest {

    private fun buildSyntheticJpeg(
        width: Int,
        height: Int,
        components: Int = 3,
        payloadSize: Int = 64,
        sofMarker: Int = 0xC0,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // SOI
        out.write(0xFF)
        out.write(0xD8)
        // APP0 (JFIF)
        out.write(byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00))
        // SOF: length = 8 + 3 * components
        val sofLen = 8 + 3 * components
        out.write(0xFF)
        out.write(sofMarker)
        out.write((sofLen shr 8) and 0xFF)
        out.write(sofLen and 0xFF)
        out.write(8) // 8-bit precision
        out.write((height shr 8) and 0xFF)
        out.write(height and 0xFF)
        out.write((width shr 8) and 0xFF)
        out.write(width and 0xFF)
        out.write(components)
        for (c in 1..components) {
            out.write(c)
            out.write(0x11)
            out.write(0x00)
        }
        // SOS + dummy scan data + EOI
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00))
        repeat(payloadSize) { idx -> out.write((idx * 31 + 7) and 0x7F) }
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
    }

    @Test
    fun parseJpegHeaderExtractsDimensionsAndColorComponents() {
        val rgb = buildSyntheticJpeg(width = 1200, height = 1800, components = 3)
        val header = JmPdfWriter.parseJpegHeader(rgb)
        assertNotNull(header)
        assertEquals(1200, header!!.width)
        assertEquals(1800, header.height)
        assertEquals(3, header.components)

        val gray = buildSyntheticJpeg(width = 800, height = 600, components = 1)
        val grayHeader = JmPdfWriter.parseJpegHeader(gray)
        assertNotNull(grayHeader)
        assertEquals(800, grayHeader!!.width)
        assertEquals(600, grayHeader.height)
        assertEquals(1, grayHeader.components)
        assertFalse(grayHeader.isProgressive)

        val progressive = buildSyntheticJpeg(width = 1080, height = 1920, components = 3, sofMarker = 0xC2)
        val progHeader = JmPdfWriter.parseJpegHeader(progressive)
        assertNotNull(progHeader)
        assertEquals(1080, progHeader!!.width)
        assertEquals(1920, progHeader.height)
        assertEquals(3, progHeader.components)
        assertTrue(progHeader.isProgressive)

        val cmyk = buildSyntheticJpeg(width = 640, height = 480, components = 4, sofMarker = 0xC0)
        val cmykHeader = JmPdfWriter.parseJpegHeader(cmyk)
        assertNotNull(cmykHeader)
        assertEquals(4, cmykHeader!!.components)
        assertFalse(cmykHeader.isProgressive)
    }

    @Test
    fun multiPagePdfHasValidHeaderXrefOffsetsAndZeroBloatDctDecode() {
        val page1 = buildSyntheticJpeg(width = 1000, height = 1500, components = 3, payloadSize = 512)
        val page2 = buildSyntheticJpeg(width = 1280, height = 960, components = 1, payloadSize = 640)
        val page3 = buildSyntheticJpeg(width = 800, height = 2400, components = 3, payloadSize = 768)

        val baos = ByteArrayOutputStream()
        val totalWritten = JmPdfWriter(baos).use { writer ->
            writer.addJpegPage(page1)
            writer.addJpegPage(page2)
            writer.addJpegPage(page3)
            assertEquals(3, writer.pageCount)
            writer.finish()
        }

        val pdfBytes = baos.toByteArray()
        assertEquals(pdfBytes.size.toLong(), totalWritten)

        // 零膨胀校验：3 页总 JPEG 不到 3KB，PDF 结构开销应极小（< JPEG 总和 + 4KB）
        val rawJpegSum = page1.size + page2.size + page3.size
        assertTrue(pdfBytes.size < rawJpegSum + 4096)

        val pdfText = String(pdfBytes, StandardCharsets.ISO_8859_1)
        assertTrue(pdfText.startsWith("%PDF-1.4\n"))
        assertTrue(pdfText.endsWith("%%EOF\n"))
        assertTrue(pdfText.contains("/Filter /DCTDecode"))
        assertTrue(pdfText.contains("/ColorSpace /DeviceRGB"))
        assertTrue(pdfText.contains("/ColorSpace /DeviceGray"))
        assertTrue(pdfText.contains("/Type /Pages /Kids [5 0 R 8 0 R 11 0 R] /Count 3"))

        // 验证 startxref 精准指向 xref 关键字，且每个对象偏移均精确指向 "<id> 0 obj"
        val startXrefMatch = Regex("""startxref\n(\d+)\n%%EOF\n""").find(pdfText)
        assertNotNull(startXrefMatch)
        val xrefOffset = startXrefMatch!!.groupValues[1].toInt()
        assertEquals("xref\n", pdfText.substring(xrefOffset, xrefOffset + 5))

        val xrefSection = pdfText.substring(xrefOffset)
        val lines = xrefSection.lines()
        assertEquals("xref", lines[0])
        assertEquals("0 12", lines[1]) // 0 + 1(Catalog) + 2(Pages) + 3*3(Pages) = 12
        assertEquals("0000000000 65535 f ", lines[2])
        assertEquals(20, (lines[2] + "\n").toByteArray(StandardCharsets.US_ASCII).size)
        for (objId in 1..11) {
            val entry = lines[2 + objId]
            // PDF 1.4 规范：每条 xref 记录含尾随换行必须精确 20 字节
            assertEquals(20, (entry + "\n").toByteArray(StandardCharsets.US_ASCII).size)
            assertTrue(entry.matches(Regex("""\d{10} 00000 n """)))
            val offset = entry.substring(0, 10).toInt()
            val expectedPrefix = "$objId 0 obj\n"
            assertEquals(expectedPrefix, pdfText.substring(offset, offset + expectedPrefix.length))
        }
    }

    @Test
    fun rejectsNonJpegAndEmptyPdf() {
        assertFalse(JmPdfWriter.isJpegBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))

        val writer = JmPdfWriter(ByteArrayOutputStream())
        assertThrows(IllegalArgumentException::class.java) {
            writer.addJpegPage(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A))
        }
        assertThrows(IllegalArgumentException::class.java) {
            writer.finish()
        }
    }
}
