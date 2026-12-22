package io.github.qilaiwing.eta.agent.pixiv

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.agent.common.crypto.AndroidKeyStoreAesGcmCipher
import io.github.qilaiwing.eta.agent.common.crypto.KeystoreFailureClassifier
import io.github.qilaiwing.eta.agent.common.crypto.SecretCipher
import io.github.qilaiwing.eta.agent.common.crypto.VaultEnvelope
import io.github.qilaiwing.eta.agent.common.crypto.VaultLoadFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 公开给 UI 与状态层的 Pixiv 账号元数据模型。
 *
 * 安全红线：严禁包含任何 `refresh_token` / `access_token` / 密码字段。
 */
@Immutable
@Serializable
internal data class PixivAccount(
    val userId: String = "",
    val name: String = "",
    val account: String = "",
    val isPremium: Boolean = false,
    val expired: Boolean = false,
    val updatedAt: Long = 0L,
)

@Serializable
private data class PixivAccountVault(
    val userId: String = "",
    val name: String = "",
    val account: String = "",
    val isPremium: Boolean = false,
    val expired: Boolean = false,
    val updatedAt: Long = 0L,
    val refreshToken: String = "",
) {
    fun toPublicAccount(): PixivAccount = PixivAccount(
        userId = userId,
        name = name,
        account = account,
        isPremium = isPremium,
        expired = expired,
        updatedAt = updatedAt,
    )

    companion object {
        fun from(account: PixivAccount, refreshToken: String): PixivAccountVault = PixivAccountVault(
            userId = account.userId,
            name = account.name,
            account = account.account,
            isPremium = account.isPremium,
            expired = account.expired,
            updatedAt = account.updatedAt,
            refreshToken = refreshToken,
        )
    }
}

internal typealias PixivSecretCipher = SecretCipher

internal class AndroidKeyStorePixivCipher(
    alias: String = KEYSTORE_ALIAS,
) : SecretCipher by AndroidKeyStoreAesGcmCipher(alias = alias) {

    companion object {
        const val KEYSTORE_ALIAS = "eta_pixiv_account_v1"
    }
}

internal data class PixivTokenSnapshot(
    val epoch: Long,
    val account: PixivAccount?,
    val refreshToken: String?,
    val accessToken: String?,
    val accessTokenExpiresAtMs: Long,
)

internal typealias PixivVaultLoadFailure = VaultLoadFailure

/**
 * 独立加密存储 Pixiv 账号信息与 `refresh_token`（`eta_pixiv_secrets`）：
 * - `refresh_token` 仅以 AndroidKeyStore AES-256-GCM 加密后落盘；
 * - `access_token` 仅存内存，退出登录或过期立即清空；
 * - 受锁单调 [sessionEpoch] 原子保护，杜绝在途 token 刷新复活已登出/已切换会话；
 * - 密文损坏或密钥失效时异步 `apply()` 清理，安全回落至未登录态不阻塞主线程。
 */
internal class PixivAccountStore(
    private val prefs: SharedPreferences,
    private val cipher: PixivSecretCipher = AndroidKeyStorePixivCipher(),
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var loaded = false

    private var cachedRefreshToken: String? = null
    private var cachedAccessToken: String? = null
    private var cachedAccessTokenExpiresAtMs: Long = 0L
    private var sessionEpoch: Long = 0L
    private var lastTransientFailureAtMs: Long = 0L

    private val _loadFailureFlow = MutableStateFlow(PixivVaultLoadFailure.NONE)
    val loadFailureFlow: StateFlow<PixivVaultLoadFailure>
        get() {
            ensureLoaded()
            return _loadFailureFlow.asStateFlow()
        }

    val lastLoadFailure: PixivVaultLoadFailure
        get() {
            ensureLoaded()
            return _loadFailureFlow.value
        }

    private val _accountFlow = MutableStateFlow<PixivAccount?>(null)
    val accountFlow: StateFlow<PixivAccount?>
        get() {
            ensureLoaded()
            return _accountFlow.asStateFlow()
        }

    fun currentEpoch(): Long = synchronized(lock) {
        ensureLoadedLocked()
        sessionEpoch
    }

    fun currentAccount(): PixivAccount? {
        ensureLoaded()
        return _accountFlow.value
    }

    fun currentRefreshToken(): String? = synchronized(lock) {
        ensureLoadedLocked()
        val acc = _accountFlow.value
        if (acc == null || acc.expired) return null
        cachedRefreshToken?.takeIf { it.isNotBlank() }
    }

    fun currentAccessToken(): String? = synchronized(lock) {
        ensureLoadedLocked()
        val acc = _accountFlow.value
        if (acc == null || acc.expired) return null
        cachedAccessToken?.takeIf { it.isNotBlank() }
    }

    fun snapshotForAuth(): PixivTokenSnapshot = synchronized(lock) {
        ensureLoadedLocked()
        val acc = _accountFlow.value
        val active = acc != null && !acc.expired
        PixivTokenSnapshot(
            epoch = sessionEpoch,
            account = acc,
            refreshToken = if (active) cachedRefreshToken?.takeIf { it.isNotBlank() } else null,
            accessToken = if (active) cachedAccessToken?.takeIf { it.isNotBlank() } else null,
            accessTokenExpiresAtMs = if (active) cachedAccessTokenExpiresAtMs else 0L,
        )
    }

    fun saveSession(
        account: PixivAccount,
        refreshToken: String,
        accessToken: String? = null,
        accessTokenExpiresAtMs: Long = 0L,
    ): PixivAccount {
        val cleanRefresh = refreshToken.trim()
        require(cleanRefresh.isNotEmpty()) { "Refresh token cannot be blank" }
        val normalized = normalizeAccount(account)
        val vault = PixivAccountVault.from(normalized, cleanRefresh)
        synchronized(lock) {
            ensureLoadedLocked()
            persistVaultLocked(vault)
            cachedRefreshToken = cleanRefresh
            cachedAccessToken = accessToken?.trim()?.takeIf { it.isNotEmpty() }
            cachedAccessTokenExpiresAtMs = if (cachedAccessToken != null) accessTokenExpiresAtMs else 0L
            _loadFailureFlow.value = PixivVaultLoadFailure.NONE
            _accountFlow.value = normalized
            sessionEpoch += 1L
            loaded = true
        }
        return normalized
    }

    /**
     * 若冷启动遭遇瞬态 Keystore 异常而保留了密文，可在 Keystore 就绪后重试解密恢复。
     */
    fun retryReloadFromDisk(): Boolean = synchronized(lock) {
        if (_loadFailureFlow.value != PixivVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR) {
            return _accountFlow.value != null
        }
        loaded = false
        ensureLoadedLocked()
        _accountFlow.value != null
    }

    /**
     * 仅当当前会话代际仍等于 [expectedEpoch] 时原子落盘新会话并更新内存 `access_token`。
     * 若期间发生退出登录、过期或重新登录，立即拒绝写回并返回 `false`。
     */
    fun saveSessionIfEpoch(
        expectedEpoch: Long,
        account: PixivAccount,
        refreshToken: String,
        accessToken: String? = null,
        accessTokenExpiresAtMs: Long = 0L,
    ): Boolean {
        val cleanRefresh = refreshToken.trim()
        if (cleanRefresh.isEmpty()) return false
        synchronized(lock) {
            ensureLoadedLocked()
            if (sessionEpoch != expectedEpoch) return false
            val normalized = normalizeAccount(mergeAccountIdentity(_accountFlow.value, account))
            val vault = PixivAccountVault.from(normalized, cleanRefresh)
            persistVaultLocked(vault)
            cachedRefreshToken = cleanRefresh
            cachedAccessToken = accessToken?.trim()?.takeIf { it.isNotEmpty() }
            cachedAccessTokenExpiresAtMs = if (cachedAccessToken != null) accessTokenExpiresAtMs else 0L
            _loadFailureFlow.value = PixivVaultLoadFailure.NONE
            _accountFlow.value = normalized
            sessionEpoch += 1L
            loaded = true
            return true
        }
    }

    private fun mergeAccountIdentity(previous: PixivAccount?, next: PixivAccount): PixivAccount {
        if (previous == null) return next
        if (next.userId.isBlank() && next.name.isBlank() && next.account.isBlank()) return previous
        return next.copy(
            userId = next.userId.ifBlank { previous.userId },
            name = next.name.ifBlank { previous.name },
            account = next.account.ifBlank { previous.account },
        )
    }

    /**
     * 仅当会话代际仍匹配且 access_token 仍为期望值时清除内存 access_token（不落盘、不清 refresh_token、
     * 不递增 sessionEpoch），用于二次 401 后避免继续复用坏 token。
     */
    fun clearAccessTokenIfEpoch(
        expectedEpoch: Long,
        expectedAccessToken: String? = null,
    ): Boolean {
        synchronized(lock) {
            ensureLoadedLocked()
            if (sessionEpoch != expectedEpoch) return false
            val existing = _accountFlow.value ?: return false
            if (existing.expired) return false
            if (expectedAccessToken != null && cachedAccessToken != expectedAccessToken) return false
            if (cachedAccessToken == null && cachedAccessTokenExpiresAtMs == 0L) return true
            cachedAccessToken = null
            cachedAccessTokenExpiresAtMs = 0L
            return true
        }
    }

    fun markExpiredIfEpoch(expectedEpoch: Long) {
        synchronized(lock) {
            ensureLoadedLocked()
            if (sessionEpoch != expectedEpoch) return
            markExpiredLocked()
        }
    }

    fun markExpired() {
        synchronized(lock) {
            ensureLoadedLocked()
            markExpiredLocked()
        }
    }

    fun clear() {
        synchronized(lock) {
            cachedRefreshToken = null
            cachedAccessToken = null
            cachedAccessTokenExpiresAtMs = 0L
            _loadFailureFlow.value = PixivVaultLoadFailure.NONE
            _accountFlow.value = null
            sessionEpoch += 1L
            loaded = true

            val committed = removeVaultWithRetryLocked()
            if (!committed) {
                runCatching { cipher.deleteKey() }
                throw IllegalStateException("退出 Pixiv 失败：无法清理本地持久化会话，已销毁加密密钥。")
            }
        }
    }

    private fun markExpiredLocked() {
        val existing = _accountFlow.value ?: return
        val expiredAccount = existing.copy(
            expired = true,
            updatedAt = clockMs(),
        )
        // 会话过期时立即抹除本地已保存的 refresh_token，仅保留脱敏展示信息提示重新登录
        val vault = PixivAccountVault.from(expiredAccount, refreshToken = "")
        val persisted = runCatching { persistVaultLocked(vault) }.isSuccess
        if (!persisted) {
            val removed = removeVaultWithRetryLocked()
            if (!removed) {
                runCatching { cipher.deleteKey() }
            }
        }
        cachedRefreshToken = null
        cachedAccessToken = null
        cachedAccessTokenExpiresAtMs = 0L
        _loadFailureFlow.value = PixivVaultLoadFailure.NONE
        _accountFlow.value = expiredAccount
        sessionEpoch += 1L
        loaded = true
    }

    private fun removeVaultWithRetryLocked(): Boolean {
        if (prefs.edit().remove(KEY_ACCOUNT_VAULT).commit()) {
            return true
        }
        return prefs.edit().remove(KEY_ACCOUNT_VAULT).commit()
    }

    private fun normalizeAccount(account: PixivAccount): PixivAccount = account.copy(
        userId = account.userId.trim(),
        name = account.name.trim(),
        account = account.account.trim(),
        expired = false,
        updatedAt = if (account.updatedAt > 0L) account.updatedAt else clockMs(),
    )

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            ensureLoadedLocked()
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) {
            if (_loadFailureFlow.value == PixivVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR &&
                clockMs() - lastTransientFailureAtMs >= TRANSIENT_RETRY_COOLDOWN_MS
            ) {
                loaded = false
                _loadFailureFlow.value = PixivVaultLoadFailure.NONE
            } else {
                return
            }
        }
        val encoded = prefs.getString(KEY_ACCOUNT_VAULT, null)
        if (encoded.isNullOrBlank()) {
            cachedRefreshToken = null
            cachedAccessToken = null
            cachedAccessTokenExpiresAtMs = 0L
            _loadFailureFlow.value = PixivVaultLoadFailure.NONE
            _accountFlow.value = null
            loaded = true
            return
        }
        val decodeResult = runCatching {
            val decrypted = VaultEnvelope.open(encoded, cipher)
            json.decodeFromString<PixivAccountVault>(decrypted.toString(Charsets.UTF_8))
        }
        val failure = decodeResult.exceptionOrNull()
        if (failure != null) {
            val transient = KeystoreFailureClassifier.isTransient(failure)
            logSafeVaultWarning(
                reason = if (transient) "transient_keystore_failure" else "permanent_vault_corrupted",
                errorType = failure.javaClass.simpleName,
            )
            cachedRefreshToken = null
            cachedAccessToken = null
            cachedAccessTokenExpiresAtMs = 0L
            _accountFlow.value = null
            if (transient) {
                // 瞬态 Keystore 异常：保留加密密文，等待后续自动或手动重试恢复
                _loadFailureFlow.value = PixivVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR
                lastTransientFailureAtMs = clockMs()
            } else {
                prefs.edit().remove(KEY_ACCOUNT_VAULT).apply()
                _loadFailureFlow.value = PixivVaultLoadFailure.PERMANENT_CORRUPTION
            }
            loaded = true
            return
        }

        val vault = decodeResult.getOrNull()
        if (vault == null || (vault.userId.isBlank() && vault.name.isBlank() && vault.account.isBlank())) {
            // 密文损坏或密钥失效：异步 apply() 清理，不阻塞主线程，安全回落至未登录态
            prefs.edit().remove(KEY_ACCOUNT_VAULT).apply()
            cachedRefreshToken = null
            cachedAccessToken = null
            cachedAccessTokenExpiresAtMs = 0L
            _loadFailureFlow.value = PixivVaultLoadFailure.PERMANENT_CORRUPTION
            _accountFlow.value = null
        } else {
            val validRefresh = vault.refreshToken.trim().takeIf { !vault.expired && it.isNotEmpty() }
            val publicAccount = if (!vault.expired && validRefresh == null) {
                vault.toPublicAccount().copy(expired = true)
            } else {
                vault.toPublicAccount()
            }
            cachedRefreshToken = validRefresh
            cachedAccessToken = null
            cachedAccessTokenExpiresAtMs = 0L
            _loadFailureFlow.value = PixivVaultLoadFailure.NONE
            _accountFlow.value = publicAccount
        }
        loaded = true
    }

    private fun logSafeVaultWarning(reason: String, errorType: String) {
        runCatching {
            Log.w(TAG, "Pixiv account vault load failed ($reason, type=$errorType)")
        }
    }

    private fun persistVaultLocked(vault: PixivAccountVault) {
        val plainBytes = json.encodeToString(vault).toByteArray(Charsets.UTF_8)
        val encoded = VaultEnvelope.seal(plainBytes, cipher)
        check(prefs.edit().putString(KEY_ACCOUNT_VAULT, encoded).commit()) {
            "保存 Pixiv 登录会话失败"
        }
    }

    companion object {
        private const val TAG = "PixivAccountStore"
        private const val TRANSIENT_RETRY_COOLDOWN_MS = 2_000L
        const val PREFS_NAME = "eta_pixiv_secrets"
        const val KEY_ACCOUNT_VAULT = "account_vault_v1"

        private val singletonLock = Any()

        @Volatile
        private var defaultInstance: PixivAccountStore? = null

        fun default(context: Context): PixivAccountStore {
            defaultInstance?.let { return it }
            return synchronized(singletonLock) {
                defaultInstance?.let { return it }
                val appContext = context.applicationContext
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                PixivAccountStore(prefs = prefs).also { defaultInstance = it }
            }
        }

        internal fun resetDefaultForTesting(context: Context? = null) {
            synchronized(singletonLock) {
                defaultInstance?.clear()
                context?.applicationContext
                    ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    ?.edit()
                    ?.clear()
                    ?.commit()
                defaultInstance = null
            }
        }
    }
}
