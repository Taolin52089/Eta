package io.github.qilaiwing.eta.agent.manga

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaKeyStoreCompatibilityTest {
    @Test
    fun existingKeystoreAliasRemainsStable() {
        assertEquals("eta_manga_account_v1", AndroidKeyStoreSecretCipher.KEYSTORE_ALIAS)
    }
}
