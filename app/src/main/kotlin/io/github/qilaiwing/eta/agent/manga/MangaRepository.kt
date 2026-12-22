package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import io.github.qilaiwing.eta.ui.components.chat.DimensionCardStateStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal interface MangaDataSource {
    suspend fun search(
        query: String,
        order: MangaSearchOrder = MangaSearchOrder.LATEST,
        page: Int = 1,
        scope: MangaSearchScope = MangaSearchScope.ALL,
    ): MangaSearchPage

    suspend fun browse(
        category: MangaBrowseCategory = MangaBrowseCategory.ALL,
        timeRange: MangaTimeRange = MangaTimeRange.ALL,
        order: MangaSearchOrder = MangaSearchOrder.POPULAR,
        page: Int = 1,
    ): MangaSearchPage

    suspend fun fetchAlbum(albumId: String): MangaAlbumDetail

    suspend fun fetchChapter(chapterId: String, albumIdHint: String = ""): MangaChapterDetail

    suspend fun testConnectivity(): MangaConnectivityResult

    fun currentAccount(): MangaAccount? = null

    val batchPager: MangaBatchPager? get() = null

    suspend fun fetchFavorites(
        page: Int = 1,
        folderId: String = "0",
        order: MangaFavoriteOrder = MangaFavoriteOrder.FAVORITED,
    ): MangaFavoritesPage = throw MangaException(
        MangaErrorCode.AUTH_REQUIRED,
        "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号",
    )

    suspend fun setFavorite(
        albumId: String,
        desiredAdded: Boolean,
    ): MangaFavoriteMutationResult = throw MangaException(
        MangaErrorCode.AUTH_REQUIRED,
        "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号",
    )

    suspend fun createFavoriteFolder(folderName: String): MangaFolderMutationResult = throw MangaException(
        MangaErrorCode.AUTH_REQUIRED,
        "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号",
    )

    suspend fun moveFavoriteToFolder(
        albumId: String,
        folderId: String,
    ): MangaFolderMutationResult = throw MangaException(
        MangaErrorCode.AUTH_REQUIRED,
        "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号",
    )

    suspend fun deleteFavoriteFolder(folderId: String): MangaFolderMutationResult = throw MangaException(
        MangaErrorCode.AUTH_REQUIRED,
        "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号",
    )

    suspend fun dailyCheckin(): MangaCheckinResult = throw MangaException(
        MangaErrorCode.AUTH_REQUIRED,
        "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号",
    )
}

internal class MangaRepository(
    private val context: Context,
    internal val client: JmClient,
    val diskCache: MangaDiskCache,
    val pageLoader: MangaPageLoader,
    val coverLoader: MangaCoverLoader,
    val accountStore: MangaAccountStore = MangaAccountStore.default(context),
    private val cookieJar: JmCookieJar? = null,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : MangaDataSource {

    private val albumMemoryCache = LruCache<String, MangaAlbumDetail>(META_CACHE_MAX_ENTRIES)
    private val chapterMemoryCache = LruCache<String, MangaChapterDetail>(META_CACHE_MAX_ENTRIES)
    private val albumCacheTimestamps = ConcurrentHashMap<String, Long>()
    private val chapterCacheTimestamps = ConcurrentHashMap<String, Long>()
    private val sessionSyncLock = Any()
    private val proactiveRefreshInFlight = AtomicBoolean(false)
    private val lastProactiveAttemptMs = AtomicLong(0L)

    override val batchPager: MangaBatchPager = MangaBatchPager(this)

    private fun syncConfig() {
        client.applyConfig(MangaConfigStore.snapshot(context))
    }

    private fun requireAuthenticatedSession(): MangaSessionSnapshot {
        val snapshot = synchronized(sessionSyncLock) {
            if (accountStore.lastLoadFailure == MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR) {
                accountStore.retryReloadFromDisk()
            }
            val session = accountStore.currentSession()
            if (session == null) {
                cookieJar?.clearAuthenticatedAvs()
                null
            } else {
                if (cookieJar != null && !cookieJar.hasAuthenticatedSession()) {
                    cookieJar.setAuthenticatedAvs(session.avsCookie)
                    if (session.companionCookies.isNotEmpty()) {
                        cookieJar.restoreCompanionCookies(
                            cookies = session.companionCookies,
                            expectedOrigin = session.apiOrigin.ifBlank { null },
                        )
                    }
                }
                if (session.apiOrigin.isNotBlank()) {
                    client.pinPreferredApiOrigin(session.apiOrigin)
                }
                session
            }
        }
        if (snapshot == null) {
            val expired = accountStore.currentAccount()?.expired == true
            val msg = if (expired) {
                "禁漫登录状态已过期，请前往「设置 → 异次元 → 禁漫阅读器」重新登录"
            } else {
                "请先前往「设置 → 异次元 → 禁漫阅读器」登录禁漫账号"
            }
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
        }
        return snapshot
    }

    private fun handleConfirmedAuthRequired(expectedEpoch: Long) {
        synchronized(sessionSyncLock) {
            if (accountStore.markExpiredIfEpoch(expectedEpoch)) {
                MangaRuntime.confirmActionStore.clear()
                cookieJar?.clear()
                client.pinPreferredApiOrigin(null)
                clearMetaCaches()
                batchPager.clear()
            }
        }
    }

    private fun validateConfirmAccount(expectedAccountUid: String, currentUid: String) {
        val expected = expectedAccountUid.trim()
        if (expected.isEmpty()) {
            throw MangaException(
                MangaErrorCode.CONFIRM_REQUIRED,
                "该确认卡片缺少账号信息，已失效，请重新发起操作。",
            )
        }
        val current = currentUid.trim()
        if (current.isEmpty() || current != expected) {
            throw MangaException(
                MangaErrorCode.CONFIRM_REQUIRED,
                "当前登录账号已变更，该确认操作已失效，请重新发起。",
            )
        }
    }

    private fun onAuthenticatedResponseObserved(
        expectedEpoch: Long,
        requestAvs: String,
        fallbackAvs: String,
        domain: String,
        rotatedAvs: String?,
    ) {
        val cleanDomain = domain.trim()
        val cleanRotated = rotatedAvs?.trim()?.takeIf { it.isNotEmpty() }
        synchronized(sessionSyncLock) {
            if (accountStore.currentEpoch() != expectedEpoch) return
            val currentSession = accountStore.currentSession() ?: return
            if (currentSession.epoch != expectedEpoch) return
            // 并发请求已基于更新 AVS 完成轮换时，丢弃旧请求携带的 AVS/伴随 Cookie 快照，避免回退覆盖
            if (currentSession.avsCookie != requestAvs) return
            val effectiveAvs = cleanRotated ?: currentSession.avsCookie.ifBlank { fallbackAvs }
            val companions = cookieJar?.exportCompanionCookies(cleanDomain.ifBlank { currentSession.apiOrigin })
                ?: currentSession.companionCookies
            val avsChanged = cleanRotated != null && cleanRotated != currentSession.avsCookie
            val originChanged = cleanDomain.isNotEmpty() && cleanDomain != currentSession.apiOrigin
            val companionsChanged = companions != currentSession.companionCookies
            if (avsChanged) {
                cookieJar?.setAuthenticatedAvs(effectiveAvs)
            }
            if (cleanDomain.isNotEmpty()) {
                client.pinPreferredApiOrigin(cleanDomain)
            }
            if (avsChanged || originChanged || companionsChanged) {
                accountStore.updateAvsIfEpoch(
                    expectedEpoch = expectedEpoch,
                    newAvs = effectiveAvs,
                    apiOrigin = cleanDomain.takeIf { it.isNotEmpty() },
                    companionCookies = companions,
                )
            }
        }
    }

    private suspend fun maybeGentleProactiveRefresh(snapshot: MangaSessionSnapshot) {
        val updatedAt = snapshot.account.updatedAt
        if (updatedAt <= 0L) return
        val now = clockMs()
        if (now - updatedAt < PROACTIVE_REFRESH_INTERVAL_MS) return
        val prevAttempt = lastProactiveAttemptMs.get()
        if (prevAttempt > 0L && now - prevAttempt < PROACTIVE_REFRESH_RETRY_COOLDOWN_MS) return
        if (!proactiveRefreshInFlight.compareAndSet(false, true)) return
        lastProactiveAttemptMs.set(now)
        try {
            refreshAccountForSnapshot(snapshot)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: MangaException) {
            // 仅在探针确认为 AUTH_REQUIRED 时中断并标过期；网络/节点抖动静默忽略，绝不干扰主请求
            if (e.code == MangaErrorCode.AUTH_REQUIRED) {
                throw e
            }
        } catch (_: Throwable) {
            // best-effort 续期，忽略临时异常
        } finally {
            proactiveRefreshInFlight.set(false)
        }
    }

    private suspend fun <T> executeWithAuthenticatedSession(
        allowProactiveRefresh: Boolean = true,
        expectedAccountUid: String? = null,
        block: suspend (
            snapshot: MangaSessionSnapshot,
            onAuthObserved: (domain: String, rotatedAvs: String?) -> Unit,
        ) -> T,
    ): T {
        syncConfig()
        val initial = requireAuthenticatedSession()
        if (expectedAccountUid != null) {
            validateConfirmAccount(expectedAccountUid, initial.account.uid)
        }
        if (allowProactiveRefresh) {
            maybeGentleProactiveRefresh(initial)
        }
        val active = requireAuthenticatedSession()
        if (expectedAccountUid != null) {
            validateConfirmAccount(expectedAccountUid, active.account.uid)
        }
        return try {
            block(active) { domain, rotatedAvs ->
                onAuthenticatedResponseObserved(
                    expectedEpoch = active.epoch,
                    requestAvs = active.avsCookie,
                    fallbackAvs = active.avsCookie,
                    domain = domain,
                    rotatedAvs = rotatedAvs,
                )
            }
        } catch (e: MangaException) {
            if (e.code == MangaErrorCode.AUTH_REQUIRED) {
                handleConfirmedAuthRequired(active.epoch)
            }
            throw e
        }
    }

    override fun currentAccount(): MangaAccount? = accountStore.currentAccount()

    suspend fun login(username: String, password: String): MangaAccount {
        syncConfig()
        val result = client.login(username, password)
        return synchronized(sessionSyncLock) {
            val prev = accountStore.currentAccount()
            val saved = accountStore.saveSession(
                account = result.account,
                avsCookie = result.avs,
                apiOrigin = result.domain,
                companionCookies = result.companionCookies,
            )
            val savedOrigin = accountStore.currentApiOrigin()
            val savedCompanions = accountStore.currentCompanionCookies()
            cookieJar?.clear()
            cookieJar?.setAuthenticatedAvs(result.avs)
            if (savedCompanions.isNotEmpty()) {
                cookieJar?.restoreCompanionCookies(
                    cookies = savedCompanions,
                    expectedOrigin = savedOrigin.ifBlank { null },
                )
            }
            client.pinPreferredApiOrigin(savedOrigin.ifBlank { null })
            // Invariant: logout() is the only path calling accountStore.clear() and already bumps epoch.
            if (prev != null && (prev.uid != saved.uid || prev.username != saved.username)) {
                MangaRuntime.confirmActionStore.clear()
                clearMetaCaches()
                batchPager.clear()
                DimensionCardStateStore.clearMangaSession()
            }
            saved
        }
    }

    suspend fun refreshAccount(markExpiredOnAuthFailure: Boolean = true): MangaAccount {
        syncConfig()
        val snapshot = requireAuthenticatedSession()
        return refreshAccountForSnapshot(
            snapshot = snapshot,
            markExpiredOnAuthFailure = markExpiredOnAuthFailure,
        )
    }

    private suspend fun refreshAccountForSnapshot(
        snapshot: MangaSessionSnapshot,
        markExpiredOnAuthFailure: Boolean = true,
    ): MangaAccount {
        val result = try {
            client.refreshAccount(
                existingAvs = snapshot.avsCookie,
                updateCookieJar = false,
            )
        } catch (e: MangaException) {
            if (e.code == MangaErrorCode.AUTH_REQUIRED && markExpiredOnAuthFailure) {
                handleConfirmedAuthRequired(snapshot.epoch)
            }
            throw e
        }
        val saved = synchronized(sessionSyncLock) {
            val current = accountStore.currentSession()
            val currentRotatedConcurrently = current != null &&
                current.epoch == snapshot.epoch &&
                current.avsCookie != snapshot.avsCookie
            val companions = cookieJar?.exportCompanionCookies(result.domain)
                ?: snapshot.companionCookies
            val avsToSave = if (currentRotatedConcurrently) current!!.avsCookie else result.avs
            val originToSave = if (currentRotatedConcurrently) current!!.apiOrigin else result.domain
            val companionsToSave = if (currentRotatedConcurrently) current!!.companionCookies else companions
            val accepted = accountStore.saveSessionIfEpoch(
                expectedEpoch = snapshot.epoch,
                account = result.account,
                avsCookie = avsToSave,
                apiOrigin = originToSave,
                companionCookies = companionsToSave,
            )
            if (!accepted) {
                // 期间已登出或切换会话：若当前无有效会话立即清 CookieJar；若已登录新会话则保留新会话 AVS 与伴随 Cookie
                val latestSession = accountStore.currentSession()
                cookieJar?.clear()
                if (latestSession != null) {
                    cookieJar?.setAuthenticatedAvs(latestSession.avsCookie)
                    if (latestSession.companionCookies.isNotEmpty()) {
                        cookieJar?.restoreCompanionCookies(
                            cookies = latestSession.companionCookies,
                            expectedOrigin = latestSession.apiOrigin.ifBlank { null },
                        )
                    }
                }
                null
            } else {
                cookieJar?.setAuthenticatedAvs(avsToSave)
                val savedOrigin = accountStore.currentApiOrigin()
                if (savedOrigin.isNotBlank()) {
                    client.pinPreferredApiOrigin(savedOrigin)
                }
                accountStore.currentAccount() ?: result.account
            }
        }
        if (saved == null) {
            throw MangaException(
                MangaErrorCode.AUTH_REQUIRED,
                "禁漫登录状态已变更，请重新登录禁漫账号",
            )
        }
        return saved
    }

    suspend fun logout() {
        DimensionCardStateStore.clearMangaSession()
        withContext(NonCancellable + Dispatchers.IO) {
            synchronized(sessionSyncLock) {
                MangaRuntime.confirmActionStore.clear()
                accountStore.clear()
                cookieJar?.clear()
                client.pinPreferredApiOrigin(null)
                clearMetaCaches()
                batchPager.clear()
            }
        }
    }

    override suspend fun fetchFavorites(
        page: Int,
        folderId: String,
        order: MangaFavoriteOrder,
    ): MangaFavoritesPage = executeWithAuthenticatedSession { _, onAuthObserved ->
        client.fetchFavorites(
            page = page,
            folderId = folderId,
            order = order,
            onAuthObserved = onAuthObserved,
        )
    }

    override suspend fun setFavorite(
        albumId: String,
        desiredAdded: Boolean,
    ): MangaFavoriteMutationResult = executeWithAuthenticatedSession { _, onAuthObserved ->
        client.setFavorite(
            albumId = albumId,
            desiredAdded = desiredAdded,
            onAuthObserved = onAuthObserved,
        )
    }

    suspend fun setFavoriteConfirmed(
        albumId: String,
        desiredAdded: Boolean,
        expectedAccountUid: String,
    ): MangaFavoriteMutationResult = executeWithAuthenticatedSession(
        expectedAccountUid = expectedAccountUid,
    ) { _, onAuthObserved ->
        client.setFavorite(
            albumId = albumId,
            desiredAdded = desiredAdded,
            onAuthObserved = onAuthObserved,
        )
    }

    override suspend fun createFavoriteFolder(folderName: String): MangaFolderMutationResult =
        executeWithAuthenticatedSession { _, onAuthObserved ->
            client.createFavoriteFolder(
                folderName = folderName,
                onAuthObserved = onAuthObserved,
            )
        }

    override suspend fun moveFavoriteToFolder(
        albumId: String,
        folderId: String,
    ): MangaFolderMutationResult = executeWithAuthenticatedSession { _, onAuthObserved ->
        client.moveFavoriteToFolder(
            albumId = albumId,
            folderId = folderId,
            onAuthObserved = onAuthObserved,
        )
    }

    override suspend fun deleteFavoriteFolder(folderId: String): MangaFolderMutationResult =
        executeWithAuthenticatedSession { _, onAuthObserved ->
            client.deleteFavoriteFolder(
                folderId = folderId,
                onAuthObserved = onAuthObserved,
            )
        }

    suspend fun deleteFavoriteFolderConfirmed(
        folderId: String,
        expectedAccountUid: String,
    ): MangaFolderMutationResult = executeWithAuthenticatedSession(
        expectedAccountUid = expectedAccountUid,
    ) { _, onAuthObserved ->
        client.deleteFavoriteFolder(
            folderId = folderId,
            onAuthObserved = onAuthObserved,
        )
    }

    override suspend fun dailyCheckin(): MangaCheckinResult =
        executeWithAuthenticatedSession { snapshot, onAuthObserved ->
            client.dailyCheckin(
                userId = snapshot.account.uid,
                onAuthObserved = onAuthObserved,
            )
        }

    override suspend fun search(
        query: String,
        order: MangaSearchOrder,
        page: Int,
        scope: MangaSearchScope,
    ): MangaSearchPage {
        syncConfig()
        return client.search(query = query, order = order, page = page, scope = scope)
    }

    override suspend fun browse(
        category: MangaBrowseCategory,
        timeRange: MangaTimeRange,
        order: MangaSearchOrder,
        page: Int,
    ): MangaSearchPage {
        syncConfig()
        return client.browse(
            category = category,
            timeRange = timeRange,
            order = order,
            page = page,
        )
    }

    suspend fun fetchPageImageBytesForExport(
        chapter: MangaChapterDetail,
        pageIndex: Int,
        writeBackToCache: Boolean = false,
    ): Pair<ByteArray, Boolean> {
        val imageName = chapter.images.getOrNull(pageIndex)
            ?: throw MangaException(MangaErrorCode.NOT_FOUND, "页码越界：$pageIndex")
        val versionTag = "s${chapter.scrambleId}_t${chapter.addTime}"
        val cached = diskCache.getPage(chapter.chapterId, pageIndex, imageName, versionTag)
        if (cached != null) {
            return cached to true
        }
        syncConfig()
        val fetched = client.fetchPageImageBytes(chapter.chapterId, imageName)
        if (writeBackToCache) {
            diskCache.putPage(chapter.chapterId, pageIndex, imageName, versionTag, fetched)
        }
        return fetched to false
    }

    fun cacheVerifiedPageBytes(
        chapter: MangaChapterDetail,
        pageIndex: Int,
        bytes: ByteArray,
    ) {
        val imageName = chapter.images.getOrNull(pageIndex) ?: return
        val versionTag = "s${chapter.scrambleId}_t${chapter.addTime}"
        diskCache.putPage(chapter.chapterId, pageIndex, imageName, versionTag, bytes)
    }

    fun evictCorruptPageBytes(
        chapter: MangaChapterDetail,
        pageIndex: Int,
    ) {
        val imageName = chapter.images.getOrNull(pageIndex) ?: return
        diskCache.removePage(chapter.chapterId, pageIndex, imageName)
    }

    override suspend fun fetchAlbum(albumId: String): MangaAlbumDetail {
        val cleanId = albumId.trim()
        getCachedAlbum(cleanId)?.let { return it }
        syncConfig()
        return client.fetchAlbum(cleanId).also { detail ->
            putCachedAlbum(cleanId, detail)
        }
    }

    suspend fun refreshAlbum(albumId: String): MangaAlbumDetail {
        val cleanId = albumId.trim()
        albumMemoryCache.remove(cleanId)
        albumCacheTimestamps.remove(cleanId)
        return fetchAlbum(cleanId)
    }

    override suspend fun fetchChapter(
        chapterId: String,
        albumIdHint: String,
    ): MangaChapterDetail {
        val cleanId = chapterId.trim()
        val cleanHint = albumIdHint.trim()
        getCachedChapter(cleanId)?.let { cached ->
            return if (cleanHint.isNotEmpty() && cached.albumId != cleanHint) {
                cached.copy(albumId = cleanHint).also { updated ->
                    putCachedChapter(cleanId, updated)
                }
            } else {
                cached
            }
        }
        syncConfig()
        return client.fetchChapter(cleanId, cleanHint).also { detail ->
            putCachedChapter(cleanId, detail)
        }
    }

    suspend fun refreshChapter(chapterId: String, albumIdHint: String = ""): MangaChapterDetail {
        val cleanId = chapterId.trim()
        chapterMemoryCache.remove(cleanId)
        chapterCacheTimestamps.remove(cleanId)
        return fetchChapter(cleanId, albumIdHint)
    }

    private fun getCachedAlbum(albumId: String): MangaAlbumDetail? {
        val cached = albumMemoryCache.get(albumId) ?: run {
            albumCacheTimestamps.remove(albumId)
            return null
        }
        val cachedAt = albumCacheTimestamps[albumId] ?: 0L
        if (clockMs() - cachedAt >= META_CACHE_TTL_MS) {
            albumMemoryCache.remove(albumId)
            albumCacheTimestamps.remove(albumId)
            return null
        }
        return cached
    }

    private fun putCachedAlbum(albumId: String, detail: MangaAlbumDetail) {
        albumMemoryCache.put(albumId, detail)
        albumCacheTimestamps[albumId] = clockMs()
        pruneCacheTimestamps(albumMemoryCache, albumCacheTimestamps)
    }

    private fun getCachedChapter(chapterId: String): MangaChapterDetail? {
        val cached = chapterMemoryCache.get(chapterId) ?: run {
            chapterCacheTimestamps.remove(chapterId)
            return null
        }
        val cachedAt = chapterCacheTimestamps[chapterId] ?: 0L
        if (clockMs() - cachedAt >= META_CACHE_TTL_MS) {
            chapterMemoryCache.remove(chapterId)
            chapterCacheTimestamps.remove(chapterId)
            return null
        }
        return cached
    }

    private fun putCachedChapter(chapterId: String, detail: MangaChapterDetail) {
        chapterMemoryCache.put(chapterId, detail)
        chapterCacheTimestamps[chapterId] = clockMs()
        pruneCacheTimestamps(chapterMemoryCache, chapterCacheTimestamps)
    }

    private fun pruneCacheTimestamps(cache: LruCache<String, *>, timestamps: ConcurrentHashMap<String, Long>) {
        if (timestamps.size > META_CACHE_MAX_ENTRIES * 2) {
            val snapshot = cache.snapshot().keys
            timestamps.keys.retainAll(snapshot)
        }
    }

    private fun clearMetaCaches() {
        albumMemoryCache.evictAll()
        chapterMemoryCache.evictAll()
        albumCacheTimestamps.clear()
        chapterCacheTimestamps.clear()
    }

    override suspend fun testConnectivity(): MangaConnectivityResult {
        syncConfig()
        return client.testConnectivity()
    }

    suspend fun loadCover(albumId: String): Bitmap? {
        syncConfig()
        return coverLoader.loadCover(albumId)
    }

    suspend fun loadPage(
        chapter: MangaChapterDetail,
        pageIndex: Int,
        maxOutputWidthPx: Int = MangaPageLoader.DEFAULT_MAX_WIDTH_PX,
        forceReload: Boolean = false,
    ): Bitmap {
        syncConfig()
        return pageLoader.loadPage(
            chapter = chapter,
            pageIndex = pageIndex,
            maxOutputWidthPx = maxOutputWidthPx,
            forceReload = forceReload,
        )
    }

    fun prefetchAround(chapter: MangaChapterDetail, centerIndex: Int) {
        syncConfig()
        pageLoader.prefetchAround(chapter, centerIndex)
    }

    fun cancelPrefetch() {
        pageLoader.cancelPrefetch()
    }

    fun usedCacheBytes(): Long = diskCache.usedBytes()

    fun retryRestoreSessionFromStore(): Boolean = synchronized(sessionSyncLock) {
        val restored = accountStore.retryReloadFromDisk()
        if (restored) {
            val session = accountStore.currentSession()
            if (session != null) {
                cookieJar?.clear()
                cookieJar?.setAuthenticatedAvs(session.avsCookie)
                if (session.companionCookies.isNotEmpty()) {
                    cookieJar?.restoreCompanionCookies(
                        cookies = session.companionCookies,
                        expectedOrigin = session.apiOrigin.ifBlank { null },
                    )
                }
                if (session.apiOrigin.isNotBlank()) {
                    client.pinPreferredApiOrigin(session.apiOrigin)
                }
            }
        }
        restored
    }

    internal fun cachedMetaCounts(): Pair<Int, Int> =
        albumMemoryCache.size() to chapterMemoryCache.size()

    fun clearAllCaches() {
        clearMetaCaches()
        pageLoader.clearMemoryCache()
        coverLoader.clearMemoryCache()
        diskCache.clearAll()
        batchPager.clear()
    }

    companion object {
        private const val META_CACHE_MAX_ENTRIES = 64
        internal const val META_CACHE_TTL_MS = 5L * 60L * 1000L
        internal const val PROACTIVE_REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val PROACTIVE_REFRESH_RETRY_COOLDOWN_MS = 5L * 60L * 1000L
    }
}
