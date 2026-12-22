package io.github.qilaiwing.eta.ui.screens.pixiv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.qilaiwing.eta.data.repository.AppearanceSettingsRepository
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import kotlinx.coroutines.launch

/**
 * Pixiv 全屏沉浸式多页插画画廊 Activity（`exported="false"`）。
 */
class PixivViewerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val illustId = intent.getStringExtra(EXTRA_ILLUST_ID).orEmpty().trim()
        val initialPage = intent.getIntExtra(EXTRA_INITIAL_PAGE, 0).coerceAtLeast(0)

        if (illustId.isEmpty()) {
            finish()
            return
        }

        lifecycleScope.launch {
            val initialAppearance = AppearanceSettingsRepository.settings()
            setContent {
                val appearance by AppearanceSettingsRepository.settingsFlow()
                    .collectAsStateWithLifecycle(initialValue = initialAppearance)
                AgentAppTheme(
                    appearance = appearance,
                    provideGlassHost = true,
                ) {
                    PixivViewerScreen(
                        context = this@PixivViewerActivity,
                        initialIllustId = illustId,
                        initialPageIndex = initialPage,
                        onClose = ::finish,
                        onSecureContentChange = ::setSecureFlag,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        setSecureFlag(false)
        super.onDestroy()
    }

    private fun setSecureFlag(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        const val EXTRA_ILLUST_ID = "extra_pixiv_illust_id"
        const val EXTRA_INITIAL_PAGE = "extra_pixiv_initial_page"

        fun newIntent(
            context: Context,
            illustId: String,
            initialPageIndex: Int = 0,
        ): Intent = Intent(context, PixivViewerActivity::class.java).apply {
            putExtra(EXTRA_ILLUST_ID, illustId.trim())
            putExtra(EXTRA_INITIAL_PAGE, initialPageIndex.coerceAtLeast(0))
        }

        fun launch(
            context: Context,
            illustId: String,
            initialPageIndex: Int = 0,
        ) {
            val intent = newIntent(context, illustId, initialPageIndex).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }
}
