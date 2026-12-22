package io.github.qilaiwing.eta.agent.manga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JmCryptoTest {

    @Test
    fun buildHeadersMatchesMd5Specification() {
        val ts = 1764652800L
        val headers = JmCrypto.buildHeaders(ts, version = "2.1.14", secret = JmCrypto.APP_TOKEN_SECRET)
        assertEquals(JmCrypto.md5Hex("$ts${JmCrypto.APP_TOKEN_SECRET}"), headers["token"])
        assertEquals("$ts,2.1.14", headers["tokenparam"])
    }

    @Test
    fun encryptAndDecryptRoundTripWithPrimarySecret() {
        val ts = 1764652900L
        val plain = """{"id":"1494553","name":"测试漫画","images":["00001.webp","00002.webp"]}"""
        val encrypted = JmCrypto.encryptData(plain, ts, JmCrypto.APP_DATA_SECRET)

        val direct = JmCrypto.decryptData(encrypted, ts, JmCrypto.APP_DATA_SECRET)
        val auto = JmCrypto.decryptJsonData(encrypted, ts)

        assertEquals(plain, direct)
        assertEquals(plain, auto)
    }

    @Test
    fun decryptJsonDataFallsBackToLegacySecret() {
        val ts = 1764652999L
        val plain = """{"img_host":"https://cdn-msp.jmdanjonproxy.xyz","version":"1.8.2"}"""
        val encryptedWithLegacy = JmCrypto.encryptData(plain, ts, JmCrypto.LEGACY_DATA_SECRET)

        val decrypted = JmCrypto.decryptJsonData(encryptedWithLegacy, ts)
        assertEquals(plain, decrypted)
    }

    @Test
    fun strictPkcs7RejectsCorruptedPadding() {
        // 合法 16 字节块：末尾 4 字节应全是 0x04
        val valid = ByteArray(16) { if (it >= 12) 4 else 'A'.code.toByte() }
        assertEquals(12, JmCrypto.stripPkcs7Strict(valid).size)

        // 破坏其中一个填充字节
        val badPadByte = valid.copyOf().apply { this[13] = 3 }
        val err1 = assertThrows(MangaException::class.java) {
            JmCrypto.stripPkcs7Strict(badPadByte)
        }
        assertEquals(MangaErrorCode.DECRYPT_ERROR, err1.code)

        // padLen = 0 或 > 16 非法
        val zeroPad = ByteArray(16) { 0 }
        val err2 = assertThrows(MangaException::class.java) {
            JmCrypto.stripPkcs7Strict(zeroPad)
        }
        assertEquals(MangaErrorCode.DECRYPT_ERROR, err2.code)
    }

    @Test
    fun decryptRejectsInvalidBase64AndUnalignedLength() {
        val err1 = assertThrows(MangaException::class.java) {
            JmCrypto.decryptJsonData("not-valid-base64!!!", 1700000000L)
        }
        assertEquals(MangaErrorCode.DECRYPT_ERROR, err1.code)

        // 合法 Base64 但仅 5 字节（非 16 的倍数）
        val err2 = assertThrows(MangaException::class.java) {
            JmCrypto.decryptJsonData("aGVsbG8=", 1700000000L)
        }
        assertEquals(MangaErrorCode.DECRYPT_ERROR, err2.code)
    }

    @Test
    fun trimToJsonEnvelopeHandlesBomAndNoise() {
        val messy = "\uFEFF  noise {\"ok\":true,\"a\":[1,2]} trailing  "
        assertEquals("""{"ok":true,"a":[1,2]}""", JmCrypto.trimToJsonEnvelope(messy))
        assertTrue(JmCrypto.md5Hex("abc") == "900150983cd24fb0d6963f7d28e17f72")
    }
}
