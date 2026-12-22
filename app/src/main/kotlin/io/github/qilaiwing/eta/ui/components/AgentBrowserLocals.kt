package io.github.qilaiwing.eta.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.qilaiwing.eta.agent.browser.AgentBrowserSession

internal val LocalAgentBrowserSession = staticCompositionLocalOf<AgentBrowserSession?> { null }
