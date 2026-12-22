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
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.qilaiwing.eta.data.repository.AppearanceSettingsRepository
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import kotlinx.coroutines.launch

/**
 * 禁漫阅读器独立设置 Activity（不修改上游 AppRoute 导航表）。
 */
class MangaSettingsActivity : ComponentActivity() {
    private var previousFlagSecure: Boolean = false
    private var secureInputActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            val initialAppearance = AppearanceSettingsRepository.settings()
            setContent {
                val appearance by AppearanceSettingsRepository.settingsFlow()
                    .collectAsStateWithLifecycle(initialValue = initialAppearance)
                AgentAppTheme(
                    appearance = appearance,
                    provideGlassHost = true,
                    onResolvedDarkModeChange = { isDark ->
                        val style = if (isDark) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                            )
                        }
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    },
                ) {
                    MangaSettingsScreen(
                        context = this@MangaSettingsActivity,
                        onBack = ::finish,
                        onSecureInputActiveChange = ::updateSecureFlag,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        restoreSecureFlag()
        super.onDestroy()
    }

    private fun updateSecureFlag(active: Boolean) {
        if (active) {
            if (!secureInputActive) {
                previousFlagSecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                secureInputActive = true
            }
        } else {
            restoreSecureFlag()
        }
    }

    private fun restoreSecureFlag() {
        if (secureInputActive) {
            if (!previousFlagSecure) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            secureInputActive = false
        }
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, MangaSettingsActivity::class.java).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

        fun launch(context: Context) {
            context.startActivity(createIntent(context))
        }
    }
}
