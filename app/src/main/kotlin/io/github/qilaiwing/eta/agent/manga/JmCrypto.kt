package io.github.qilaiwing.eta.agent.manga

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * JM 移动端 API 签名与 AES-256-ECB 响应加解密工具。
 *
 * Phase 0 实测（2026-12-02）：
 * - `/setting`、`/search`、`/album`、`/chapter`、`/chapter_view_template` 均使用 `APP_TOKEN_SECRET = "185Hcomic3PAPP7R"`；
 * - 响应 `data` 密文使用 `AES/ECB/NoPadding` + PKCS#7 填充，密钥为 `md5(ts + secret)` 的 32 字节 UTF-8 ASCII Hex；
 * - 实测最新服务端加密 `data` 使用 `185Hcomic3PAPP7R`，同时保留 `18comicAPPContent` 作为回退秘钥以兼容老节点。
 */
internal object JmCrypto {
    const val APP_TOKEN_SECRET = "185Hcomic3PAPP7R"
    const val APP_TOKEN_SECRET_2 = "185HcomicPAPP7R"
    const val APP_DATA_SECRET = "185Hcomic3PAPP7R"
    const val LEGACY_DATA_SECRET = "18comicAPPContent"
    const val APP_VERSION = "2.1.14"

    val DEFAULT_DATA_SECRETS: List<String> = listOf(APP_DATA_SECRET, LEGACY_DATA_SECRET)

    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    fun buildHeaders(
        timestampSec: Long,
        version: String = APP_VERSION,
        secret: String = APP_TOKEN_SECRET,
    ): Map<String, String> = mapOf(
        "token" to md5Hex("$timestampSec$secret"),
        "tokenparam" to "$timestampSec,$version",
        "Accept" to "application/json, text/plain, */*",
    )

    /**
     * 使用单个指定秘钥解密 JM AES-256-ECB 密文，并执行严格 PKCS#7 校验与去填充。
     */
    fun decryptData(
        base64Data: String,
        timestampSec: Long,
        dataSecret: String = APP_DATA_SECRET,
    ): String {
        val encrypted = decodeBase64Flexible(base64Data)
        if (encrypted.isEmpty() || encrypted.size % 16 != 0) {
            throw MangaException(
                MangaErrorCode.DECRYPT_ERROR,
                "密文长度非法（${encrypted.size} 字节）",
            )
        }
        val keyBytes = md5Hex("$timestampSec$dataSecret").toByteArray(StandardCharsets.UTF_8)
        val raw = try {
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"))
            cipher.doFinal(encrypted)
        } catch (e: Exception) {
            throw MangaException(MangaErrorCode.DECRYPT_ERROR, "AES 解密失败: ${e.message}", e)
        }
        val unpadded = stripPkcs7Strict(raw)
        return trimToJsonEnvelope(String(unpadded, StandardCharsets.UTF_8))
    }

    /**
     * 自动按候选秘钥顺序解密并校验 JSON 结构（兼容当前服务端与旧节点）。
     */
    fun decryptJsonData(
        base64Data: String,
        timestampSec: Long,
        candidateSecrets: List<String> = DEFAULT_DATA_SECRETS,
    ): String {
        val encrypted = decodeBase64Flexible(base64Data)
        if (encrypted.isEmpty() || encrypted.size % 16 != 0) {
            throw MangaException(
                MangaErrorCode.DECRYPT_ERROR,
                "密文长度非法（${encrypted.size} 字节）",
            )
        }
        var lastError: Throwable? = null
        for (secret in candidateSecrets) {
            try {
                val keyBytes = md5Hex("$timestampSec$secret").toByteArray(StandardCharsets.UTF_8)
                val cipher = Cipher.getInstance("AES/ECB/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"))
                val raw = cipher.doFinal(encrypted)
                val unpadded = stripPkcs7Strict(raw)
                val candidate = trimToJsonEnvelope(String(unpadded, StandardCharsets.UTF_8))
                if (looksLikeJsonEnvelope(candidate)) {
                    return candidate
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw MangaException(
            MangaErrorCode.DECRYPT_ERROR,
            "无法解密服务端响应数据",
            lastError,
        )
    }

    internal fun encryptData(
        plainText: String,
        timestampSec: Long,
        dataSecret: String = APP_DATA_SECRET,
    ): String {
        val plainBytes = plainText.toByteArray(StandardCharsets.UTF_8)
        val padLen = 16 - (plainBytes.size % 16)
        val padded = ByteArray(plainBytes.size + padLen)
        System.arraycopy(plainBytes, 0, padded, 0, plainBytes.size)
        for (i in plainBytes.size until padded.size) {
            padded[i] = padLen.toByte()
        }
        val keyBytes = md5Hex("$timestampSec$dataSecret").toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"))
        val encrypted = cipher.doFinal(padded)
        return Base64.getEncoder().encodeToString(encrypted)
    }

    internal fun stripPkcs7Strict(raw: ByteArray): ByteArray {
        if (raw.isEmpty()) {
            throw MangaException(MangaErrorCode.DECRYPT_ERROR, "解密输出为空")
        }
        val padLen = raw[raw.size - 1].toInt() and 0xFF
        if (padLen < 1 || padLen > 16 || padLen > raw.size) {
            throw MangaException(MangaErrorCode.DECRYPT_ERROR, "PKCS#7 填充长度非法: $padLen")
        }
        for (i in raw.size - padLen until raw.size) {
            if ((raw[i].toInt() and 0xFF) != padLen) {
                throw MangaException(MangaErrorCode.DECRYPT_ERROR, "PKCS#7 填充字节校验失败")
            }
        }
        return raw.copyOf(raw.size - padLen)
    }

    private fun decodeBase64Flexible(raw: String): ByteArray {
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (cleaned.isEmpty()) {
            throw MangaException(MangaErrorCode.DECRYPT_ERROR, "Base64 密文为空")
        }
        return try {
            Base64.getDecoder().decode(cleaned)
        } catch (e: IllegalArgumentException) {
            throw MangaException(MangaErrorCode.DECRYPT_ERROR, "Base64 解码失败: ${e.message}", e)
        }
    }

    /**
     * 容忍偶发 BOM 或解码后首尾非 JSON 杂字符，裁剪出最外层 `{...}` 或 `[...]`。
     */
    internal fun trimToJsonEnvelope(text: String): String {
        val trimmed = text.trim().trimStart('\uFEFF')
        if (trimmed.isEmpty()) return trimmed
        val firstObj = trimmed.indexOf('{')
        val firstArr = trimmed.indexOf('[')
        val start = when {
            firstObj == -1 && firstArr == -1 -> return trimmed
            firstObj == -1 -> firstArr
            firstArr == -1 -> firstObj
            else -> minOf(firstObj, firstArr)
        }
        val closing = if (trimmed[start] == '{') '}' else ']'
        val end = trimmed.lastIndexOf(closing)
        return if (end > start) trimmed.substring(start, end + 1) else trimmed
    }

    private fun looksLikeJsonEnvelope(text: String): Boolean {
        if (text.length < 2) return false
        val isObj = text.startsWith('{') && text.endsWith('}')
        val isArr = text.startsWith('[') && text.endsWith(']')
        if (!isObj && !isArr) return false
        // 快速过滤解码错误导致的大量控制字符
        val sampleLen = minOf(text.length, 256)
        for (i in 0 until sampleLen) {
            val code = text[i].code
            if (code < 0x20 && code != '\n'.code && code != '\r'.code && code != '\t'.code) {
                return false
            }
        }
        return true
    }
}
