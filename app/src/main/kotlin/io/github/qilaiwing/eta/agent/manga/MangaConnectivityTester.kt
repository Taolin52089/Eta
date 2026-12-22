package io.github.qilaiwing.eta.agent.manga

import android.content.Context

internal object MangaConnectivityTester {
    suspend fun testAndRecord(context: Context): MangaConnectivityResult {
        val result = MangaRuntime.get(context).testConnectivity()
        val now = System.currentTimeMillis()
        MangaConfigStore.update(context) { current ->
            current.copy(
                lastTestOk = result.ok,
                lastTestLatencyMs = result.latencyMs,
                lastTestMessage = if (result.ok) {
                    "${result.apiDomain} (v${result.serverVersion})"
                } else {
                    result.errorMessage.orEmpty()
                },
                lastTestTimestamp = now,
            )
        }
        return result
    }
}
