package io.github.qilaiwing.eta.ui.coui

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject

private const val SYSTEM_PALETTE_SETTING = "theme_customization_overlay_packages"
private const val SYSTEM_PALETTE_KEY = "android.theme.customization.system_palette"

/** 读取系统动态配色设置（与 Miuix / Android 12+ Monet 相同来源）。 */
fun readEtaSystemPaletteSetting(resolver: ContentResolver): String? = runCatching {
    Settings.Secure.getString(resolver, SYSTEM_PALETTE_SETTING)
}.getOrNull()

/** 解析系统动态主色；优先覆盖包中的 system_palette，其次 system_accent1_500，失败回退默认紫。 */
fun resolveEtaSystemSeedColor(context: Context, setting: String?): Color {
    if (!setting.isNullOrBlank()) {
        runCatching {
            val json = JSONObject(setting)
            val seedHex = json.optString(SYSTEM_PALETTE_KEY, "")
            if (seedHex.isNotBlank()) {
                val text = if (seedHex.startsWith("#")) seedHex else "#$seedHex"
                return Color(android.graphics.Color.parseColor(text))
            }
        }
    }
    return runCatching {
        Color(context.resources.getColor(android.R.color.system_accent1_500, context.theme))
    }.getOrDefault(Color(EtaPaletteEngine.DEFAULT_SYSTEM_SEED_ARGB))
}

/**
 * 组合内解析系统动态主色，并监听系统配色覆盖变化。
 * 仅在 Monet 开启且强调色为 SYSTEM 时需要；其它情况调用方不会使用其值。
 */
@Composable
fun rememberEtaSystemSeedColor(dark: Boolean): Color {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var setting by remember(resolver) { mutableStateOf(readEtaSystemPaletteSetting(resolver)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                setting = readEtaSystemPaletteSetting(resolver)
            }
        }
        runCatching {
            resolver.registerContentObserver(Settings.Secure.getUriFor(SYSTEM_PALETTE_SETTING), false, observer)
        }
        setting = readEtaSystemPaletteSetting(resolver)
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
    val configuration = LocalConfiguration.current
    return remember(context, configuration, setting, dark) {
        resolveEtaSystemSeedColor(context, setting)
    }
}
