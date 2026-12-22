package io.github.qilaiwing.eta.agent.pixiv

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PixivPkceAndAccountStoreTest {

    private class XorTestCipher(private val keyByte: Byte = 0x5A) : PixivSecretCipher {
        var decryptException: (() -> Throwable)? = null

        override fun encrypt(plaintext: ByteArray): ByteArray =
            ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor keyByte.toInt()).toByte() }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            decryptException?.let { throw it() }
            return ByteArray(ciphertext.size) { i -> (ciphertext[i].toInt() xor keyByte.toInt()).toByte() }
        }
    }

    @Test
    fun pkceChallengeMatchesSha256AndExtractsOfficialCallbacks() {
        val session = PixivPkce.createSession()
        assertTrue(session.codeVerifier.length >= 43)
        val expectedDigest = MessageDigest.getInstance("SHA-256")
            .digest(session.codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        val expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(expectedDigest)
        assertEquals(expectedChallenge, session.codeChallenge)
        assertTrue(session.loginUrl.contains("code_challenge=${session.codeChallenge}"))
        assertTrue(session.loginUrl.contains("code_challenge_method=S256"))

        assertEquals(
            "auth_code_123",
            PixivPkce.extractAuthCode("pixiv://account/login?code=auth_code_123&via=login"),
        )
        assertEquals(
            "auth_code_456",
            PixivPkce.extractAuthCode("https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback?code=auth_code_456"),
        )
        assertNull(PixivPkce.extractAuthCode("https://evil.example.com/callback?code=stolen"))
        assertTrue(PixivPkce.isAllowedLoginNavigationUrl("https://accounts.pixiv.net/login"))
        assertFalse(PixivPkce.isAllowedLoginNavigationUrl("https://evil.example.com/phish"))
    }

    @Test
    fun accountStoreEncryptsRefreshTokenKeepsAccessTokenInMemoryAndPreventsZombieEpoch() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("test_pixiv_secrets_1", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val cipher = XorTestCipher()

        val store = PixivAccountStore(prefs = prefs, cipher = cipher, clockMs = { 1_000_000L })
        val saved = store.saveSession(
            account = PixivAccount(userId = "42", name = "Arona", account = "arona_ba", isPremium = true),
            refreshToken = "SECRET_REFRESH_TOKEN_XYZ",
            accessToken = "SECRET_ACCESS_TOKEN_ABC",
            accessTokenExpiresAtMs = 4_600_000L,
        )

        // 公开 PixivAccount 序列化绝不含任何 token
        val publicJson = Json.encodeToString(saved)
        assertFalse(publicJson.contains("SECRET_REFRESH_TOKEN_XYZ"))
        assertFalse(publicJson.contains("SECRET_ACCESS_TOKEN_ABC"))

        // 落盘密文绝不含明文 refresh_token 或 access_token
        val rawStored = prefs.getString(PixivAccountStore.KEY_ACCOUNT_VAULT, "").orEmpty()
        assertTrue(rawStored.isNotBlank())
        assertFalse(rawStored.contains("SECRET_REFRESH_TOKEN_XYZ"))
        assertFalse(rawStored.contains("SECRET_ACCESS_TOKEN_ABC"))

        // 模拟应用重启：refresh_token 可解密恢复，access_token 仅放内存因此重启后为空
        val reopened = PixivAccountStore(prefs = prefs, cipher = cipher, clockMs = { 2_000_000L })
        assertEquals("42", reopened.currentAccount()?.userId)
        assertEquals("SECRET_REFRESH_TOKEN_XYZ", reopened.currentRefreshToken())
        assertNull(reopened.currentAccessToken())

        // 模拟在途刷新与登出竞态：先记录 epoch，再 clear()，再尝试 saveSessionIfEpoch 必须被拒绝
        val epochBeforeLogout = reopened.currentEpoch()
        reopened.clear()
        val resurrected = reopened.saveSessionIfEpoch(
            expectedEpoch = epochBeforeLogout,
            account = PixivAccount(userId = "42", name = "Arona"),
            refreshToken = "NEW_REFRESH",
            accessToken = "NEW_ACCESS",
            accessTokenExpiresAtMs = 5_000_000L,
        )
        assertFalse("在途刷新绝不能复活已退出会话", resurrected)
        assertNull(reopened.currentAccount())
        assertNull(reopened.currentRefreshToken())
    }

    @Test
    fun corruptedCiphertextFallsBackSafelyToLoggedOut() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("test_pixiv_secrets_corrupt", Context.MODE_PRIVATE)
        prefs.edit().putString(PixivAccountStore.KEY_ACCOUNT_VAULT, "!!!not-valid-base64!!!").commit()

        val failingCipher = object : PixivSecretCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
            override fun decrypt(ciphertext: ByteArray): ByteArray {
                throw IllegalStateException("Key invalidated")
            }
        }
        val store = PixivAccountStore(prefs = prefs, cipher = failingCipher)
        assertNull(store.currentAccount())
        assertNull(store.currentRefreshToken())
        assertFalse(prefs.contains(PixivAccountStore.KEY_ACCOUNT_VAULT))
    }

    @Test
    fun transientKeystoreFailurePreservesVaultAndRecoversOnRetry() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("test_pixiv_secrets_transient", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val cipher = XorTestCipher()
        var nowMs = 1_000_000L
        val store = PixivAccountStore(prefs = prefs, cipher = cipher, clockMs = { nowMs })
        store.saveSession(
            account = PixivAccount(userId = "42", name = "Arona", account = "arona_ba"),
            refreshToken = "fake_refresh_transient_1",
            accessToken = "fake_access_transient_1",
            accessTokenExpiresAtMs = nowMs + 3_600_000L,
        )

        // 模拟 Android Keystore 暂时不可用（非密文损坏/密钥失效）
        cipher.decryptException = { java.security.KeyStoreException("Keystore temporarily unavailable") }
        val reopened = PixivAccountStore(prefs = prefs, cipher = cipher, clockMs = { nowMs })
        assertNull(reopened.currentAccount())
        assertNull(reopened.currentRefreshToken())
        assertEquals(PixivVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR, reopened.lastLoadFailure)
        assertNotNull(
            "瞬态 Keystore 异常必须保留密文等待恢复",
            prefs.getString(PixivAccountStore.KEY_ACCOUNT_VAULT, null),
        )

        // Keystore 恢复后无需重新登录，可直接从保留密文恢复
        cipher.decryptException = null
        assertTrue(reopened.retryReloadFromDisk())
        assertEquals(PixivVaultLoadFailure.NONE, reopened.lastLoadFailure)
        assertEquals("42", reopened.currentAccount()?.userId)
        assertEquals("fake_refresh_transient_1", reopened.currentRefreshToken())
        assertNull(reopened.currentAccessToken())
    }

    @Test
    fun clearAccessTokenIfEpochClearsOnlyMatchingTokenAndKeepsRefreshToken() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("test_pixiv_secrets_clear_access", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = PixivAccountStore(prefs = prefs, cipher = XorTestCipher(), clockMs = { 10_000L })
        store.saveSession(
            account = PixivAccount(userId = "42", name = "Arona"),
            refreshToken = "refresh_fixture_1",
            accessToken = "access_fixture_1",
            accessTokenExpiresAtMs = 10_000L + 60_000L,
        )
        val epoch = store.currentEpoch()
        assertFalse(
            "不匹配的 access_token 不应被清除",
            store.clearAccessTokenIfEpoch(epoch, expectedAccessToken = "other_access"),
        )
        assertEquals("access_fixture_1", store.currentAccessToken())
        assertFalse(
            "过期 epoch 不应清除新会话 access_token",
            store.clearAccessTokenIfEpoch(epoch - 1, expectedAccessToken = "access_fixture_1"),
        )
        assertTrue(store.clearAccessTokenIfEpoch(epoch, expectedAccessToken = "access_fixture_1"))
        assertNull(store.currentAccessToken())
        assertEquals("refresh_fixture_1", store.currentRefreshToken())
        assertFalse(store.currentAccount()!!.expired)
    }

    @Test
    fun rotatedRefreshTokenPersistsAcrossStoreRestart() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("test_pixiv_secrets_rotation", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val cipher = XorTestCipher()
        val store = PixivAccountStore(prefs = prefs, cipher = cipher, clockMs = { 1_000_000L })
        store.saveSession(
            account = PixivAccount(userId = "42", name = "Arona", account = "arona_ba"),
            refreshToken = "fake_refresh_rotation_1",
            accessToken = "fake_access_rotation_1",
            accessTokenExpiresAtMs = 4_600_000L,
        )
        val epoch = store.currentEpoch()
        assertTrue(
            store.saveSessionIfEpoch(
                expectedEpoch = epoch,
                account = PixivAccount(userId = "42", name = "Arona", account = "arona_ba"),
                refreshToken = "fake_refresh_rotation_2",
                accessToken = "fake_access_rotation_2",
                accessTokenExpiresAtMs = 4_600_000L,
            ),
        )

        val reopened = PixivAccountStore(prefs = prefs, cipher = cipher, clockMs = { 1_100_000L })
        assertEquals("42", reopened.currentAccount()?.userId)
        assertEquals("fake_refresh_rotation_2", reopened.currentRefreshToken())
        assertNull(reopened.currentAccessToken())
    }

    @Test
    fun markExpiredWipesRefreshAndAccessTokens() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("test_pixiv_secrets_expired", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = PixivAccountStore(prefs = prefs, cipher = XorTestCipher(), clockMs = { 10_000L })
        store.saveSession(
            account = PixivAccount(userId = "99", name = "Plana"),
            refreshToken = "REFRESH_99",
            accessToken = "ACCESS_99",
            accessTokenExpiresAtMs = 99_999L,
        )
        val epoch = store.currentEpoch()
        store.markExpiredIfEpoch(epoch)

        val acc = store.currentAccount()
        assertNotNull(acc)
        assertTrue(acc!!.expired)
        assertNull(store.currentRefreshToken())
        assertNull(store.currentAccessToken())
    }

    @Test
    fun clearCommitFailureDeletesCipherKeyAndThrows() {
        val app = RuntimeEnvironment.getApplication()
        val delegate = app.getSharedPreferences("test_pixiv_commit_fail", Context.MODE_PRIVATE)
        delegate.edit().clear().commit()
        var failCommits = false
        val commitAttempts = AtomicInteger(0)
        val wrappingPrefs = object : SharedPreferences by delegate {
            override fun edit(): SharedPreferences.Editor {
                val baseEditor = delegate.edit()
                return object : SharedPreferences.Editor by baseEditor {
                    override fun remove(key: String?): SharedPreferences.Editor {
                        baseEditor.remove(key)
                        return this
                    }

                    override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                        baseEditor.putString(key, value)
                        return this
                    }

                    override fun clear(): SharedPreferences.Editor {
                        baseEditor.clear()
                        return this
                    }

                    override fun commit(): Boolean {
                        commitAttempts.incrementAndGet()
                        return if (failCommits) false else baseEditor.commit()
                    }
                }
            }
        }
        val keyDeletedCount = AtomicInteger(0)
        val cipher = object : PixivSecretCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
            override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
            override fun deleteKey() {
                keyDeletedCount.incrementAndGet()
            }
        }
        val store = PixivAccountStore(prefs = wrappingPrefs, cipher = cipher, clockMs = { 50_000L })
        store.saveSession(
            account = PixivAccount(userId = "77", name = "Arona"),
            refreshToken = "REFRESH_77",
            accessToken = "ACCESS_77",
            accessTokenExpiresAtMs = 999_999L,
        )

        failCommits = true
        commitAttempts.set(0)
        val err = runCatching { store.clear() }.exceptionOrNull()
        assertNotNull("clear() 两次 commit 失败后必须抛出异常", err)
        assertEquals("commit 失败应重试一次共 2 次", 2, commitAttempts.get())
        assertEquals("持久化清理失败时必须调用 deleteKey 销毁密文可读性", 1, keyDeletedCount.get())
        assertNull(store.currentAccount())
        assertNull(store.currentRefreshToken())
    }
}
