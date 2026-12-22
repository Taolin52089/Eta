package io.github.qilaiwing.eta.agent.pixiv

import org.junit.Assert.assertEquals
import org.junit.Test

class PixivKeyStoreCompatibilityTest {
    @Test
    fun existingKeystoreAliasRemainsStable() {
        assertEquals("eta_pixiv_account_v1", AndroidKeyStorePixivCipher.KEYSTORE_ALIAS)
    }
}
