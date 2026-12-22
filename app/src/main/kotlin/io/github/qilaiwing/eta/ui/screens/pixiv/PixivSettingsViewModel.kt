package io.github.qilaiwing.eta.ui.screens.pixiv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import io.github.qilaiwing.eta.agent.pixiv.PixivPkceSession

/**
 * 仅驻留内存的 Pixiv 设置页状态：配置变化重建时仍保留在途 PKCE codeVerifier，
 * 绝不落盘或写入日志。
 */
internal class PixivSettingsViewModel : ViewModel() {
    var pendingPkceSession by mutableStateOf<PixivPkceSession?>(null)
        private set
    var exchangingCode by mutableStateOf(false)
        private set

    fun beginPkceLogin(session: PixivPkceSession) {
        pendingPkceSession = session
        exchangingCode = false
    }

    fun markExchanging(exchanging: Boolean) {
        exchangingCode = exchanging
    }

    fun clearPendingPkce() {
        pendingPkceSession = null
        exchangingCode = false
    }
}
