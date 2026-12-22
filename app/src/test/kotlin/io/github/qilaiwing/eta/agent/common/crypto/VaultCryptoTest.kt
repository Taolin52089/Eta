package io.github.qilaiwing.eta.agent.common.crypto

import android.app.Application
import android.security.keystore.KeyPermanentlyInvalidatedException
import java.io.IOException
import java.security.ProviderException
import java.util.Base64
import java.util.concurrent.TimeoutException
import javax.crypto.AEADBadTagException
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class VaultCryptoTest {

    private class XorCipher(private val mask: Byte = 0x5A) : SecretCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray =
            ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor mask.toInt()).toByte() }

        override fun decrypt(ciphertext: ByteArray): ByteArray =
            ByteArray(ciphertext.size) { i -> (ciphertext[i].toInt() xor mask.toInt()).toByte() }
    }

    @Test
    fun envelopeUsesStandardBase64OfCipherBytesAndRoundTrips() {
        val cipher = XorCipher()
        val plaintext = """{"fixture":"safe"}""".toByteArray(Charsets.UTF_8)
        val expected = Base64.getEncoder().encodeToString(cipher.encrypt(plaintext))

        val sealed = VaultEnvelope.seal(plaintext, cipher)
        assertEquals(expected, sealed)
        assertArrayEquals(plaintext, VaultEnvelope.open(sealed, cipher))
    }

    @Test
    fun envelopeRejectsMalformedBase64InsteadOfReturningPlaintext() {
        val result = runCatching {
            VaultEnvelope.open("!!!not-base64!!!", XorCipher())
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun classifierDistinguishesPermanentCorruptionFromTransientKeystoreFailures() {
        assertFalse(KeystoreFailureClassifier.isTransient(KeyPermanentlyInvalidatedException()))
        assertFalse(KeystoreFailureClassifier.isTransient(AEADBadTagException("bad tag")))
        assertFalse(KeystoreFailureClassifier.isTransient(IllegalArgumentException("corrupt payload")))
        assertFalse(KeystoreFailureClassifier.isTransient(SerializationException("decode failed")))
        assertFalse(KeystoreFailureClassifier.isTransient(IllegalStateException("key invalidated")))
        assertFalse(
            KeystoreFailureClassifier.isTransient(
                IllegalStateException("wrapper", AEADBadTagException("bad tag")),
            ),
        )

        assertTrue(KeystoreFailureClassifier.isTransient(ProviderException("keystore temporarily unavailable")))
        assertTrue(KeystoreFailureClassifier.isTransient(IOException("io unavailable")))
        assertTrue(KeystoreFailureClassifier.isTransient(TimeoutException("keystore timeout")))
        assertTrue(KeystoreFailureClassifier.isTransient(IllegalStateException("unknown temporary failure")))
        assertTrue(
            KeystoreFailureClassifier.isTransient(
                IllegalStateException("wrapper", ProviderException("busy")),
            ),
        )
    }
}
