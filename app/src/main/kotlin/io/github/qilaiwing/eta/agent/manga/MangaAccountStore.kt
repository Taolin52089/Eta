package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import io.github.qilaiwing.eta.agent.common.crypto.AndroidKeyStoreAesGcmCipher
import io.github.qilaiwing.eta.agent.common.crypto.KeystoreFailureClassifier
import io.github.qilaiwing.eta.agent.common.crypto.SecretCipher
import io.github.qilaiwing.eta.agent.common.crypto.VaultEnvelope
import io.github.qilaiwing.eta.agent.common.crypto.VaultLoadFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl

internal data class MangaSessionSnapshot(
    val account: MangaAccount,
    val avsCookie: String,
    val apiOrigin: String,
    val companionCookies: List<MangaStoredCookie>,
    val epoch: Long,
    val lastValidatedAt: Long = 0L,
)

internal typealias MangaVaultLoadFailure = VaultLoadFailure

internal typealias MangaSecretCipher = SecretCipher

internal class AndroidKeyStoreSecretCipher(
    alias: String = KEYSTORE_ALIAS,
) : SecretCipher by AndroidKeyStoreAesGcmCipher(alias = alias) {

    companion object {
        const val KEYSTORE_ALIAS = "eta_manga_account_v1"
    }
}

/**
 * 独立加密存储禁漫账号信息、会话 `AVS` Cookie、登录来源域与同源伴随 Cookie（`eta_manga_secrets`）。
 *
 * - 生产环境通过 AndroidKeyStore AES-256-GCM 加密落盘，写入前对 `apiOrigin` 与伴随 Cookie 执行可信域与体积白名单校验；
 * - 构造函数支持注入 [MangaSecretCipher] 与 [isTrustedApiUrl] 以便纯 JVM / Robolectric 单元测试；
 * - 内置受锁保护的单调会话代际 [sessionEpoch]，杜绝在途 `refreshAccount` 复活已登出/切换的会话；
 * - 区分瞬态 Keystore 异常（保留磁盘加密密文并支持后续 [retryReloadFromDisk] 恢复）与永久损坏/密钥失效（异步清空回落未登录态），绝不崩溃。
 */
internal class MangaAccountStore(
    private val prefs: SharedPreferences,
    private val cipher: MangaSecretCipher = AndroidKeyStoreSecretCipher(),
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val isTrustedApiUrl: (HttpUrl) -> Boolean = JmCookieJar::isDefaultTrustedApiUrl,
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedAvs: String? = null

    @Volatile
    private var cachedApiOrigin: String = ""

    @Volatile
    private var cachedCompanionCookies: List<MangaStoredCookie> = emptyList()

    @Volatile
    private var cachedLastValidatedAt: Long = 0L

    private val _loadFailureFlow = MutableStateFlow(MangaVaultLoadFailure.NONE)
    val loadFailureFlow: StateFlow<MangaVaultLoadFailure>
        get() {
            ensureLoaded()
            return _loadFailureFlow.asStateFlow()
        }

    private var sessionEpoch: Long = 0L

    private val _accountFlow = MutableStateFlow<MangaAccount?>(null)
    val accountFlow: StateFlow<MangaAccount?>
        get() {
            ensureLoaded()
            return _accountFlow.asStateFlow()
        }

    val lastLoadFailure: MangaVaultLoadFailure
        get() {
            ensureLoaded()
            return _loadFailureFlow.value
        }

    fun currentEpoch(): Long = synchronized(lock) {
        ensureLoadedLocked()
        sessionEpoch
    }

    fun currentAccount(): MangaAccount? {
        ensureLoaded()
        return _accountFlow.value
    }

    fun currentAvsCookie(): String? {
        ensureLoaded()
        synchronized(lock) {
            val acc = _accountFlow.value
            if (acc == null || acc.expired) return null
            return cachedAvs?.takeIf { it.isNotBlank() }
        }
    }

    fun currentApiOrigin(): String {
        ensureLoaded()
        synchronized(lock) {
            if (_accountFlow.value?.expired == true) return ""
            return cachedApiOrigin
        }
    }

    fun currentCompanionCookies(): List<MangaStoredCookie> {
        ensureLoaded()
        synchronized(lock) {
            val acc = _accountFlow.value
            if (acc == null || acc.expired) return emptyList()
            return cachedCompanionCookies
        }
    }

    /**
     * 单锁原子读取当前有效会话快照（账号、AVS、登录来源域、伴随 Cookie 与 epoch）。
     * 若未登录、已过期或 AVS 缺失则返回 `null`。
     */
    fun currentSession(): MangaSessionSnapshot? = synchronized(lock) {
        ensureLoadedLocked()
        val acc = _accountFlow.value ?: return null
        if (acc.expired) return null
        val avs = cachedAvs?.takeIf { it.isNotBlank() } ?: return null
        MangaSessionSnapshot(
            account = acc,
            avsCookie = avs,
            apiOrigin = cachedApiOrigin,
            companionCookies = cachedCompanionCookies,
            epoch = sessionEpoch,
            lastValidatedAt = cachedLastValidatedAt,
        )
    }

    /**
     * 读取 Vault 内已持久化的会话快照（包含处于过期标记状态的会话）。
     *
     * 仅供受控会话校验 / 静默恢复使用：过期会话的 AVS 与伴随 Cookie 仍在加密 Vault 中保留，
     * 普通业务请求仍走 [currentSession]（过期时返回 null），绝不直接发送疑似失效会话。
     */
    fun storedSessionSnapshot(): MangaSessionSnapshot? = synchronized(lock) {
        ensureLoadedLocked()
        val acc = _accountFlow.value ?: return null
        val avs = cachedAvs?.takeIf { it.isNotBlank() } ?: return null
        MangaSessionSnapshot(
            account = acc,
            avsCookie = avs,
            apiOrigin = cachedApiOrigin,
            companionCookies = cachedCompanionCookies,
            epoch = sessionEpoch,
            lastValidatedAt = cachedLastValidatedAt,
        )
    }

    /**
     * 若上次冷启动遭遇瞬态 Keystore 错误而保留了密文，可在 Keystore 就绪后重试解密恢复。
     */
    fun retryReloadFromDisk(): Boolean = synchronized(lock) {
        if (_loadFailureFlow.value != MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR) {
            return _accountFlow.value != null
        }
        loaded = false
        ensureLoadedLocked()
        _accountFlow.value != null
    }

    fun saveSession(
        account: MangaAccount,
        avsCookie: String,
        apiOrigin: String = "",
        companionCookies: List<MangaStoredCookie> = emptyList(),
    ): MangaAccount {
        val cleanAvs = avsCookie.trim()
        require(cleanAvs.isNotEmpty()) { "AVS cookie cannot be blank" }
        val cleanOrigin = sanitizeOrigin(apiOrigin)
        val cleanCompanions = sanitizeCompanions(companionCookies, cleanOrigin)
        val normalized = normalizeAccount(account)
        val validatedAt = clockMs()
        val vault = MangaAccountVault.from(
            account = normalized,
            avsCookie = cleanAvs,
            apiOrigin = cleanOrigin,
            companionCookies = cleanCompanions,
            lastValidatedAt = validatedAt,
        )
        synchronized(lock) {
            ensureLoadedLocked()
            persistVaultLocked(vault)
            cachedAvs = cleanAvs
            cachedApiOrigin = cleanOrigin
            cachedCompanionCookies = cleanCompanions
            cachedLastValidatedAt = validatedAt
            _loadFailureFlow.value = MangaVaultLoadFailure.NONE
            _accountFlow.value = normalized
            sessionEpoch += 1L
            loaded = true
        }
        return normalized
    }

    /**
     * 仅当当前会话代际仍等于 [expectedEpoch] 时原子落盘刷新后的资料与 AVS（不递增 sessionEpoch，
     * 避免影响同会话下其他并发在途请求）。若期间发生登出、过期或重新登录，返回 `false`。
     */
    fun saveSessionIfEpoch(
        expectedEpoch: Long,
        account: MangaAccount,
        avsCookie: String,
        apiOrigin: String? = null,
        companionCookies: List<MangaStoredCookie>? = null,
    ): Boolean {
        val cleanAvs = avsCookie.trim()
        if (cleanAvs.isEmpty()) return false
        synchronized(lock) {
            ensureLoadedLocked()
            if (sessionEpoch != expectedEpoch) return false
            val resolvedOrigin = if (apiOrigin != null) {
                sanitizeOrigin(apiOrigin).ifEmpty { cachedApiOrigin }
            } else {
                cachedApiOrigin
            }
            val resolvedCompanions = if (companionCookies != null) {
                sanitizeCompanions(companionCookies, resolvedOrigin)
            } else {
                sanitizeCompanions(cachedCompanionCookies, resolvedOrigin)
            }
            val normalized = normalizeAccount(account)
            val validatedAt = clockMs()
            val vault = MangaAccountVault.from(
                account = normalized,
                avsCookie = cleanAvs,
                apiOrigin = resolvedOrigin,
                companionCookies = resolvedCompanions,
                lastValidatedAt = validatedAt,
            )
            persistVaultLocked(vault)
            cachedAvs = cleanAvs
            cachedApiOrigin = resolvedOrigin
            cachedCompanionCookies = resolvedCompanions
            cachedLastValidatedAt = validatedAt
            _loadFailureFlow.value = MangaVaultLoadFailure.NONE
            _accountFlow.value = normalized
            loaded = true
            return true
        }
    }

    /**
     * 在当前会话代际匹配 [expectedEpoch] 时原地轮换 AVS（及可选 apiOrigin / 伴随 Cookie）。
     * 严格不递增 [sessionEpoch]，避免并发在途请求被误判为会话切换。
     */
    fun updateAvsIfEpoch(
        expectedEpoch: Long,
        newAvs: String,
        apiOrigin: String? = null,
        companionCookies: List<MangaStoredCookie>? = null,
    ): Boolean {
        val cleanAvs = newAvs.trim()
        if (cleanAvs.isEmpty()) return false
        synchronized(lock) {
            ensureLoadedLocked()
            if (sessionEpoch != expectedEpoch) return false
            val existing = _accountFlow.value ?: return false
            if (existing.expired) return false
            val resolvedOrigin = if (apiOrigin != null) {
                sanitizeOrigin(apiOrigin).ifEmpty { cachedApiOrigin }
            } else {
                cachedApiOrigin
            }
            val resolvedCompanions = if (companionCookies != null) {
                sanitizeCompanions(companionCookies, resolvedOrigin)
            } else {
                sanitizeCompanions(cachedCompanionCookies, resolvedOrigin)
            }
            val validatedAt = clockMs()
            val updatedAccount = existing.copy(updatedAt = validatedAt)
            val vault = MangaAccountVault.from(
                account = updatedAccount,
                avsCookie = cleanAvs,
                apiOrigin = resolvedOrigin,
                companionCookies = resolvedCompanions,
                lastValidatedAt = validatedAt,
            )
            persistVaultLocked(vault)
            cachedAvs = cleanAvs
            cachedApiOrigin = resolvedOrigin
            cachedCompanionCookies = resolvedCompanions
            cachedLastValidatedAt = validatedAt
            _accountFlow.value = updatedAccount
            loaded = true
            return true
        }
    }

    /**
     * 仅当当前会话代际仍等于 [expectedEpoch] 且尚未过期时标记“会话已过期（待重新登录或再次验证）”，
     * 并递增 [sessionEpoch]。
     *
     * 安全与可恢复性设计：
     * - 过期标记只翻转公开状态 `expired=true`，业务侧 [currentSession] 立即返回 null；
     * - 加密 Vault 内保留 AVS、`apiOrigin` 与同源伴随 Cookie（AES-256-GCM），只有显式退出 [clear]
     *   才会删除凭据，便于服务端状态恢复或跨节点验证后静默恢复会话；
     * - 落盘失败绝不删除既有加密文件，避免写盘瞬时故障导致掉登录。
     */
    fun markExpiredIfEpoch(expectedEpoch: Long): Boolean {
        synchronized(lock) {
            ensureLoadedLocked()
            if (sessionEpoch != expectedEpoch) return false
            val existing = _accountFlow.value ?: return false
            if (existing.expired) return false
            val now = clockMs()
            val expiredAccount = existing.copy(
                expired = true,
                updatedAt = now,
            )
            val vault = MangaAccountVault.from(
                account = expiredAccount,
                avsCookie = cachedAvs.orEmpty(),
                apiOrigin = cachedApiOrigin,
                companionCookies = cachedCompanionCookies,
                lastValidatedAt = cachedLastValidatedAt,
            )
            runCatching { persistVaultLocked(vault) }
                .onFailure { failure ->
                    logSafeVaultWarning(
                        reason = "persist_expired_flag_failed_kept_existing_vault",
                        errorType = failure.javaClass.simpleName,
                    )
                }
            _accountFlow.value = expiredAccount
            sessionEpoch += 1L
            loaded = true
            return true
        }
    }

    fun markExpired() {
        synchronized(lock) {
            ensureLoadedLocked()
            markExpiredIfEpoch(sessionEpoch)
        }
    }

    fun clear() {
        synchronized(lock) {
            prefs.edit().remove(KEY_ACCOUNT_VAULT).commit()
            cachedAvs = null
            cachedApiOrigin = ""
            cachedCompanionCookies = emptyList()
            cachedLastValidatedAt = 0L
            _loadFailureFlow.value = MangaVaultLoadFailure.NONE
            _accountFlow.value = null
            sessionEpoch += 1L
            loaded = true
        }
    }

    private fun sanitizeOrigin(rawOrigin: String?): String =
        JmCookieJar.normalizeTrustedOrigin(rawOrigin, isTrustedApiUrl)

    private fun sanitizeCompanions(
        cookies: List<MangaStoredCookie>,
        sanitizedOrigin: String,
    ): List<MangaStoredCookie> = JmCookieJar.sanitizeCompanionCookies(
        cookies = cookies,
        isTrustedUrl = isTrustedApiUrl,
        origin = sanitizedOrigin.takeIf { it.isNotEmpty() },
        nowMs = clockMs(),
    )

    private fun normalizeAccount(account: MangaAccount): MangaAccount = account.copy(
        uid = account.uid.trim(),
        username = account.username.trim(),
        levelName = account.levelName.trim(),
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
        if (loaded) return
        val encoded = prefs.getString(KEY_ACCOUNT_VAULT, null)
        if (encoded.isNullOrBlank()) {
            cachedAvs = null
            cachedApiOrigin = ""
            cachedCompanionCookies = emptyList()
            cachedLastValidatedAt = 0L
            _loadFailureFlow.value = MangaVaultLoadFailure.NONE
            _accountFlow.value = null
            loaded = true
            return
        }
        val decodeResult = runCatching {
            val decrypted = VaultEnvelope.open(encoded, cipher)
            json.decodeFromString<MangaAccountVault>(decrypted.toString(Charsets.UTF_8))
        }
        val failure = decodeResult.exceptionOrNull()
        if (failure != null) {
            val transient = KeystoreFailureClassifier.isTransient(failure)
            logSafeVaultWarning(
                reason = if (transient) "transient_keystore_failure" else "permanent_vault_corrupted",
                errorType = failure.javaClass.simpleName,
            )
            cachedAvs = null
            cachedApiOrigin = ""
            cachedCompanionCookies = emptyList()
            cachedLastValidatedAt = 0L
            _accountFlow.value = null
            if (transient) {
                // 瞬态 Keystore 异常：保留加密密文等待后续恢复，不立即删库
                _loadFailureFlow.value = MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR
            } else {
                // 密文损坏或密钥永久失效：异步清空并回落至未登录态
                prefs.edit().remove(KEY_ACCOUNT_VAULT).apply()
                _loadFailureFlow.value = MangaVaultLoadFailure.PERMANENT_CORRUPTION
            }
            loaded = true
            return
        }

        val vault = decodeResult.getOrNull()
        if (vault == null || (vault.uid.isBlank() && vault.username.isBlank())) {
            logSafeVaultWarning(reason = "empty_account_identity", errorType = "InvalidVault")
            prefs.edit().remove(KEY_ACCOUNT_VAULT).apply()
            cachedAvs = null
            cachedApiOrigin = ""
            cachedCompanionCookies = emptyList()
            cachedLastValidatedAt = 0L
            _loadFailureFlow.value = MangaVaultLoadFailure.PERMANENT_CORRUPTION
            _accountFlow.value = null
        } else {
            val storedAvs = vault.avsCookie.trim().takeIf { it.isNotEmpty() }
            val isExpired = vault.expired || storedAvs == null
            val publicAccount = vault.toPublicAccount().copy(expired = isExpired)
            val cleanOrigin = if (storedAvs != null) sanitizeOrigin(vault.apiOrigin) else ""
            cachedAvs = storedAvs
            cachedApiOrigin = cleanOrigin
            cachedCompanionCookies = if (storedAvs != null) {
                sanitizeCompanions(vault.companionCookies, cleanOrigin)
            } else {
                emptyList()
            }
            cachedLastValidatedAt = vault.lastValidatedAt
            _loadFailureFlow.value = MangaVaultLoadFailure.NONE
            _accountFlow.value = publicAccount
        }
        loaded = true
    }

    private fun logSafeVaultWarning(reason: String, errorType: String) {
        runCatching {
            Log.w(TAG, "Manga account vault load failed ($reason, type=$errorType)")
        }
    }

    private fun persistVaultLocked(vault: MangaAccountVault) {
        val plainBytes = json.encodeToString(vault).toByteArray(Charsets.UTF_8)
        val encoded = VaultEnvelope.seal(plainBytes, cipher)
        check(prefs.edit().putString(KEY_ACCOUNT_VAULT, encoded).commit()) {
            "保存禁漫登录会话失败"
        }
    }

    companion object {
        private const val TAG = "MangaAccountStore"
        const val PREFS_NAME = "eta_manga_secrets"
        const val KEY_ACCOUNT_VAULT = "account_vault_v1"

        private val singletonLock = Any()

        @Volatile
        private var defaultInstance: MangaAccountStore? = null

        fun default(context: Context): MangaAccountStore {
            defaultInstance?.let { return it }
            return synchronized(singletonLock) {
                defaultInstance?.let { return it }
                val appContext = context.applicationContext
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                MangaAccountStore(
                    prefs = prefs,
                    isTrustedApiUrl = { url ->
                        val customApi = MangaConfigStore.snapshot(appContext).customApiDomain
                        JmCookieJar.isTrustedApiUrl(url, customApi)
                    },
                ).also { defaultInstance = it }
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
