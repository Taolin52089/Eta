package io.github.qilaiwing.eta.ui.screens.pixiv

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
 * 独立 Pixiv 模块设置页（从「设置 → Eta 扩展舱 → Pixiv」或聊天未登录引导卡进入）。
 *
 * 唯一允许 Pixiv 登录/登出的页面，登录弹窗激活时自动加挂 `FLAG_SECURE` 防止截屏/录屏泄露。
 */
class PixivSettingsActivity : ComponentActivity() {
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
                    PixivSettingsScreen(
                        context = this@PixivSettingsActivity,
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
        if (active == secureInputActive) return
        if (active) {
            previousFlagSecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureInputActive = true
        } else {
            restoreSecureFlag()
        }
    }

    private fun restoreSecureFlag() {
        if (!secureInputActive) return
        if (!previousFlagSecure) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        secureInputActive = false
    }

    companion object {
        fun newIntent(context: Context): Intent =
            Intent(context, PixivSettingsActivity::class.java)

        fun launch(context: Context) {
            val intent = newIntent(context).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }
}
