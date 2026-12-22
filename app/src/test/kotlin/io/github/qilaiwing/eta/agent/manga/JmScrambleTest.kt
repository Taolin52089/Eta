package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class JmScrambleTest {

    @Test
    fun getNumMatchesPhase0EmpiricalGroundTruth() {
        val scrambleId = 220980
        // 低于 scrambleId 不切片
        assertEquals(0, JmScramble.getNum(scrambleId, 220979, "00001.webp"))
        // 220980..268849 固定 10 块
        assertEquals(10, JmScramble.getNum(scrambleId, 220980, "00001.webp"))
        assertEquals(10, JmScramble.getNum(scrambleId, 268849, "00001.webp"))

        // Phase 0 实测真值（album=1494553）：必须去扩展名后再算 MD5
        assertEquals(2, JmScramble.getNum(scrambleId, 1494553, "00001.webp"))
        assertEquals(12, JmScramble.getNum(scrambleId, 1494553, "00002.webp"))
        assertEquals(12, JmScramble.getNum(scrambleId, 1494553, "00003.webp"))

        // 确认传无扩展名和带扩展名结果一致，而错误不去扩展名会算错
        assertEquals(
            JmScramble.getNum(scrambleId, 1494553, "00002"),
            JmScramble.getNum(scrambleId, 1494553, "00002.webp"),
        )
        val wrongHashLastCode = JmCrypto.md5Hex("149455300002.webp").last().code
        val wrongNum = (wrongHashLastCode % 8) * 2 + 2
        assertNotEquals(wrongNum, JmScramble.getNum(scrambleId, 1494553, "00002.webp"))
    }

    @Test
    fun planSlicesAssignsRemainderToTopOutputSliceAndCoversFullHeight() {
        // 实测样本尺寸：height=1853, num=12 -> baseH=154, over=5
        val slices = JmScramble.planSlices(height = 1853, num = 12)
        assertEquals(12, slices.size)
        // 第一输出块吸收余数：height=159, dstTop=0, srcTop=1853-159=1694
        assertEquals(JmScramble.SliceSegment(srcTop = 1694, dstTop = 0, height = 159), slices[0])
        // 第二输出块紧贴其后：height=154, dstTop=159, srcTop=1694-154=1540
        assertEquals(JmScramble.SliceSegment(srcTop = 1540, dstTop = 159, height = 154), slices[1])
        // 最后输出块来源于原图顶部 srcTop=0
        assertEquals(JmScramble.SliceSegment(srcTop = 0, dstTop = 1853 - 154, height = 154), slices.last())

        // 校验目标区间与源区间完整覆盖 [0, 1853) 且不重不漏
        val dstCovered = BooleanArray(1853)
        val srcCovered = BooleanArray(1853)
        for (s in slices) {
            for (dy in 0 until s.height) {
                assertFalse(dstCovered[s.dstTop + dy])
                assertFalse(srcCovered[s.srcTop + dy])
                dstCovered[s.dstTop + dy] = true
                srcCovered[s.srcTop + dy] = true
            }
        }
        assertTrue(dstCovered.all { it })
        assertTrue(srcCovered.all { it })
    }

    @Test
    fun recombineRestoresScrambledBitmapPixelPerfectlyWithRemainder() {
        val width = 8
        val height = 107 // 107 % 12 == 11，检验非整除余数情况
        val num = 12

        // 构造每行颜色唯一编码的原图
        val original = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            val color = Color.argb(255, (y * 2) % 256, (y * 5) % 256, (y * 7 + 13) % 256)
            for (x in 0 until width) {
                original.setPixel(x, y, color)
            }
        }

        // 用 planSlices 的逆映射把原图混淆成服务端下发的切片图
        val slices = JmScramble.planSlices(height, num)
        val scrambled = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (slice in slices) {
            for (dy in 0 until slice.height) {
                val origY = slice.dstTop + dy
                val scrambledY = slice.srcTop + dy
                for (x in 0 until width) {
                    scrambled.setPixel(x, scrambledY, original.getPixel(x, origY))
                }
            }
        }

        // 反混淆应逐像素完全还原原图
        val restored = JmScramble.recombine(scrambled, num = num, isGif = false)
        for (y in 0 until height) {
            assertEquals("Row $y mismatch", original.getPixel(0, y), restored.getPixel(0, y))
        }

        // GIF 透传不切片
        val gifPassThrough = JmScramble.recombine(scrambled, num = num, isGif = true)
        assertTrue(gifPassThrough === scrambled)
    }

    @Test
    fun magicHeaderDetectionFiltersHtmlAndRecognizesValidImages() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray()
        val gif = "GIF89a000000".toByteArray()
        val html = "<!DOCTYPE html><html>blocked</html>".toByteArray()

        assertEquals("image/jpeg", JmScramble.detectImageMime(jpeg))
        assertEquals("image/png", JmScramble.detectImageMime(png))
        assertEquals("image/webp", JmScramble.detectImageMime(webp))
        assertEquals("image/gif", JmScramble.detectImageMime(gif))
        assertTrue(JmScramble.isGifBytes(gif))
        assertNull(JmScramble.detectImageMime(html))
    }
}
