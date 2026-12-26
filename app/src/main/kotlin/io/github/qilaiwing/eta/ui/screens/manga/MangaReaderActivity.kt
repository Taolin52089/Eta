package io.github.qilaiwing.eta.ui.screens.manga

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.qilaiwing.eta.agent.manga.MangaAlbumDetail
import io.github.qilaiwing.eta.agent.manga.MangaChapterBrief
import io.github.qilaiwing.eta.data.repository.AppearanceSettingsRepository
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * 原生独立全屏漫画阅读器 Activity：
 * - `enableEdgeToEdge` + 沉浸式隐藏系统栏（边缘滑动临时呼出）；
 * - 阅读期间保持常亮 `FLAG_KEEP_SCREEN_ON`；
 * - Manifest 声明 `configChanges` 旋转不重建；
 * - 进程回收重建时（`savedInstanceState != null`）丢弃旧 intent 章节/页码，优先从 `MangaProgressStore` 恢复最新断点；
 * - `onStop` 异步非阻塞落盘进度，避免主线程 ANR。
 */
class MangaReaderActivity : ComponentActivity() {
    private val viewModel: MangaReaderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val albumId = intent.getStringExtra(EXTRA_ALBUM_ID).orEmpty().trim()
        if (albumId.isEmpty()) {
            finish()
            return
        }
        val restored = savedInstanceState != null
        val albumTitle = intent.getStringExtra(EXTRA_ALBUM_TITLE).orEmpty()
        val chapterId = intent.getStringExtra(EXTRA_CHAPTER_ID).orEmpty()
        val chapterSort = intent.getIntExtra(EXTRA_CHAPTER_SORT, 1)
        val pageIndex = intent.getIntExtra(EXTRA_PAGE_INDEX, -1)
        val expectedChapterCount = intent.getIntExtra(EXTRA_CHAPTER_COUNT, 0)
        val chapters = intent.getStringExtra(EXTRA_CHAPTERS_JSON)?.let { raw ->
            runCatching { json.decodeFromString<List<MangaChapterBrief>>(raw) }.getOrNull()
        }.orEmpty()
        val albumDetail = intent.getStringExtra(EXTRA_ALBUM_DETAIL_JSON)?.let { raw ->
            runCatching { json.decodeFromString<MangaAlbumDetail>(raw) }.getOrNull()
        }

        viewModel.initialize(
            albumId = albumId,
            albumTitle = albumTitle,
            initialChapterId = if (restored) "" else chapterId,
            initialChapterSort = chapterSort,
            initialPageIndex = if (restored) -1 else pageIndex,
            initialChapters = chapters,
            expectedChapterCount = expectedChapterCount,
            initialAlbumDetail = albumDetail,
        )

        lifecycleScope.launch {
            val initialAppearance = AppearanceSettingsRepository.settings()
            setContent {
                val appearance by AppearanceSettingsRepository.settingsFlow()
                    .collectAsStateWithLifecycle(initialValue = initialAppearance)
                // 独立沉浸式阅读器：根部同一份 AppearanceSettings 驱动 COUI 主题、Eta locals 与密度缩放，
                // 阅读器本身为深色自定义画布，不安装玻璃窗口源，浮层/控件使用纯色表面降级。
                AgentAppTheme(appearance = appearance) {
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(state.barsVisible) {
                        applySystemBarsVisibility(visible = state.barsVisible)
                    }
                    MangaReaderScreen(
                        state = state,
                        onBack = ::finish,
                        onToggleBars = viewModel::toggleBars,
                        onCycleReadingMode = viewModel::cycleReadingMode,
                        onReloadCurrentPage = viewModel::reloadCurrentPage,
                        onRetryChapter = viewModel::retryChapter,
                        onOpenSettings = { MangaSettingsActivity.launch(this@MangaReaderActivity) },
                        onPageFocused = viewModel::onPageFocused,
                        onJumpToPage = viewModel::jumpToPage,
                        onEnsurePageLoaded = viewModel::ensurePageLoaded,
                        onPrevChapter = viewModel::goPrevChapter,
                        onNextChapter = viewModel::goNextChapter,
                        onOpenChapterDrawer = { viewModel.setChapterDrawerVisible(true) },
                        onCloseChapterDrawer = { viewModel.setChapterDrawerVisible(false) },
                        onSelectChapter = viewModel::switchToChapter,
                        onOpenWorkInfo = { viewModel.setWorkInfoSheetVisible(true) },
                        onCloseWorkInfo = { viewModel.setWorkInfoSheetVisible(false) },
                        onRetryWorkInfo = viewModel::retryWorkInfo,
                    )
                }
            }
        }
    }

    override fun onStop() {
        viewModel.flushProgressAsync()
        super.onStop()
    }

    private fun applySystemBarsVisibility(visible: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        private const val EXTRA_ALBUM_ID = "io.github.qilaiwing.eta.extra.MANGA_ALBUM_ID"
        private const val EXTRA_ALBUM_TITLE = "io.github.qilaiwing.eta.extra.MANGA_ALBUM_TITLE"
        private const val EXTRA_CHAPTER_ID = "io.github.qilaiwing.eta.extra.MANGA_CHAPTER_ID"
        private const val EXTRA_CHAPTER_SORT = "io.github.qilaiwing.eta.extra.MANGA_CHAPTER_SORT"
        private const val EXTRA_PAGE_INDEX = "io.github.qilaiwing.eta.extra.MANGA_PAGE_INDEX"
        private const val EXTRA_CHAPTERS_JSON = "io.github.qilaiwing.eta.extra.MANGA_CHAPTERS_JSON"
        private const val EXTRA_CHAPTER_COUNT = "io.github.qilaiwing.eta.extra.MANGA_CHAPTER_COUNT"
        private const val EXTRA_ALBUM_DETAIL_JSON = "io.github.qilaiwing.eta.extra.MANGA_ALBUM_DETAIL_JSON"
        private const val MAX_ALBUM_DETAIL_EXTRA_CHARS = 48_000

        private val json = Json { ignoreUnknownKeys = true }

        internal fun createIntent(
            context: Context,
            albumId: String,
            albumTitle: String = "",
            chapterId: String = "",
            chapterSort: Int = 1,
            pageIndex: Int = -1,
            chapters: List<MangaChapterBrief> = emptyList(),
            expectedChapterCount: Int = chapters.size,
            albumDetail: MangaAlbumDetail? = null,
        ): Intent = Intent(context, MangaReaderActivity::class.java).apply {
            putExtra(EXTRA_ALBUM_ID, albumId)
            putExtra(EXTRA_ALBUM_TITLE, albumTitle)
            putExtra(EXTRA_CHAPTER_ID, chapterId)
            putExtra(EXTRA_CHAPTER_SORT, chapterSort)
            putExtra(EXTRA_PAGE_INDEX, pageIndex)
            putExtra(EXTRA_CHAPTER_COUNT, expectedChapterCount)
            if (chapters.isNotEmpty() && chapters.size <= 300) {
                putExtra(EXTRA_CHAPTERS_JSON, json.encodeToString(chapters))
            }
            if (albumDetail != null) {
                val lite = if (albumDetail.chapters.size > 300) {
                    albumDetail.copy(chapters = emptyList())
                } else {
                    albumDetail
                }
                val encoded = runCatching { json.encodeToString(lite) }.getOrNull()
                if (encoded != null && encoded.length <= MAX_ALBUM_DETAIL_EXTRA_CHARS) {
                    putExtra(EXTRA_ALBUM_DETAIL_JSON, encoded)
                }
            }
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        internal fun launch(
            context: Context,
            albumId: String,
            albumTitle: String = "",
            chapterId: String = "",
            chapterSort: Int = 1,
            pageIndex: Int = -1,
            chapters: List<MangaChapterBrief> = emptyList(),
            expectedChapterCount: Int = chapters.size,
            albumDetail: MangaAlbumDetail? = null,
        ) {
            context.startActivity(
                createIntent(
                    context = context,
                    albumId = albumId,
                    albumTitle = albumTitle,
                    chapterId = chapterId,
                    chapterSort = chapterSort,
                    pageIndex = pageIndex,
                    chapters = chapters,
                    expectedChapterCount = expectedChapterCount,
                    albumDetail = albumDetail,
                ),
            )
        }
    }
}
