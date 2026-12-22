package io.github.qilaiwing.eta.agent.common.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.KeyStore
import java.security.ProviderException
import java.util.Base64
import java.util.concurrent.TimeoutException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.SerializationException

/**
 * 对称加解密抽象，供账号加密 Vault 等敏感本地存储复用。
 * 默认 [deleteKey] 为空实现，兼容仅提供加解密的测试替身。
 */
internal interface SecretCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
    fun deleteKey() {}
}

/**
 * 通用 AndroidKeyStore AES-256-GCM 加解密组件。
 *
 * 密文格式保持为 `iv(12字节) + ciphertext + tag(16字节)`，别名与 transformation 可由调用方注入，
 * 以兼容既有落盘数据。
 */
internal class AndroidKeyStoreAesGcmCipher(
    private val alias: String,
    private val transformation: String = DEFAULT_TRANSFORMATION,
) : SecretCipher {

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plaintext)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size > GCM_IV_LENGTH_BYTES) { "Encrypted payload too short" }
        val cipher = Cipher.getInstance(transformation)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, ciphertext, 0, GCM_IV_LENGTH_BYTES),
        )
        return cipher.doFinal(ciphertext, GCM_IV_LENGTH_BYTES, ciphertext.size - GCM_IV_LENGTH_BYTES)
    }

    @Synchronized
    override fun deleteKey() {
        runCatching {
            val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (store.containsAlias(alias)) {
                store.deleteEntry(alias)
            }
        }
    }

    @Synchronized
    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    companion object {
        const val DEFAULT_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

internal enum class VaultLoadFailure {
    NONE,
    TRANSIENT_KEYSTORE_ERROR,
    PERMANENT_CORRUPTION,
}

/**
 * 统一区分瞬态 Keystore 异常与永久密文/密钥损坏。
 */
internal object KeystoreFailureClassifier {
    fun isTransient(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            when (cur) {
                is KeyPermanentlyInvalidatedException,
                is AEADBadTagException,
                is BadPaddingException,
                is IllegalArgumentException,
                is SerializationException -> return false
            }
            val msg = cur.message.orEmpty()
            if (msg.contains("invalidated", ignoreCase = true) ||
                msg.contains("corrupt", ignoreCase = true) ||
                msg.contains("bad tag", ignoreCase = true)
            ) {
                return false
            }
            if (cur is ProviderException || cur is IOException || cur is TimeoutException) {
                return true
            }
            cur = cur.cause
        }
        // 未明确命中永久损坏/密钥失效特征时按瞬态处理并保留密文，避免 Keystore 暂时不可用误删登录态
        return true
    }
}

/**
 * 账号 Vault 的统一 Base64 envelope：标准 Base64 包裹 cipher 输出的原始字节。
 */
internal object VaultEnvelope {
    fun seal(plaintext: ByteArray, cipher: SecretCipher): String {
        val encrypted = cipher.encrypt(plaintext)
        return Base64.getEncoder().encodeToString(encrypted)
    }

    fun open(encoded: String, cipher: SecretCipher): ByteArray {
        val rawBytes = Base64.getDecoder().decode(encoded)
        return cipher.decrypt(rawBytes)
    }
}
