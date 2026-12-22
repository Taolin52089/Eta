package io.github.qilaiwing.eta

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppProcessPolicyTest {
    @Test
    fun `仅主进程初始化完整 Runtime 依赖`() {
        assertTrue(AppProcessPolicy.shouldInitializeFullRuntime("io.github.qilaiwing.eta", "io.github.qilaiwing.eta"))
        assertFalse(AppProcessPolicy.shouldInitializeFullRuntime("io.github.qilaiwing.eta:voice", "io.github.qilaiwing.eta"))
        assertFalse(AppProcessPolicy.shouldInitializeFullRuntime("io.github.qilaiwing.eta:voice_session", "io.github.qilaiwing.eta"))
    }
}
