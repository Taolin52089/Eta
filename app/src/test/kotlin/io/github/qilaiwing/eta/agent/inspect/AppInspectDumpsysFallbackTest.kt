package io.github.qilaiwing.eta.agent.inspect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectDumpsysFallbackTest {
    @Test
    fun parsesForegroundPackagePerDisplay() {
        val dumpsys = """
            Display #0 (init=1080x2400):
              mCurrentFocus=Window{1a2b3c4 u0 com.android.launcher/com.android.launcher.Launcher}
            Display #3 (init=1080x2400):
              mCurrentFocus=Window{5d6e7f8 u0 com.coolapk.market/com.coolapk.market.view.main.MainActivity}
        """.trimIndent()

        assertEquals("com.android.launcher", AppInspectDumpsysFallback.parseForegroundPackage(dumpsys, 0))
        assertEquals("com.coolapk.market", AppInspectDumpsysFallback.parseForegroundPackage(dumpsys, 3))
        assertNull(AppInspectDumpsysFallback.parseForegroundPackage(dumpsys, 9))
    }

    @Test
    fun parsesTopViewHierarchyAndFiltersGoneAndQuery() {
        val dumpsysTop = """
            ACTIVITY com.coolapk.market/.view.main.MainActivity 9a8b7c6 pid=12345
              View Hierarchy:
                DecorView@123{a1b2c3d V.E...... R....... 0,0-1080,2400}
                  RecyclerView{1122334 VFED..... ........ 0,120-1080,2200 app:id/recycler_view}
                  TextView{5566778 V.ED..C.. ........ 40,200-500,280 app:id/title}
                  View{99aabb0 G.E...... ........ 0,0-0,0 app:id/hidden_stub}
            Looper (main, tid 2):
        """.trimIndent()

        val all = AppInspectDumpsysFallback.parseTopViewHierarchy(dumpsysTop, maxNodes = 50)
        assertTrue(all.getBoolean("ok"))
        assertEquals("dumpsys_fallback", all.getString("backend"))
        assertEquals("com.coolapk.market", all.getString("package_name"))
        assertEquals(3, all.getInt("node_count"))
        assertFalse(all.getBoolean("truncated"))

        val filtered = AppInspectDumpsysFallback.parseTopViewHierarchy(dumpsysTop, maxNodes = 1, query = "recycler")
        assertEquals(1, filtered.getInt("node_count"))
        assertEquals("app:id/recycler_view", filtered.getJSONArray("nodes").getJSONObject(0).getString("id"))
    }

    @Test
    fun detectsFlagSecureWindowsAndFailsClosedWhenUnknown() {
        val secure = """
            Window #0 Window{2f3a1b0 u0 com.example.app/com.example.app.MainActivity}:
              mDisplayId=0
              package=com.example.app
              mAttrs=WM.LayoutParams{(0,0)(fillxfill) sim=#20 ty=BASE_APPLICATION wfl=#81810100 fl=#81812100 pfl=0x2000000 fmt=-3}
        """.trimIndent()
        assertEquals(
            AppInspectDumpsysFallback.SecureWindowScan.SECURE,
            AppInspectDumpsysFallback.detectSecureWindow(secure, "com.example.app"),
        )

        val plain = """
            Window #0 Window{2f3a1b0 u0 com.example.app/com.example.app.MainActivity}:
              mDisplayId=0
              package=com.example.app
              mAttrs=WM.LayoutParams{(0,0)(fillxfill) sim=#20 ty=BASE_APPLICATION wfl=#81812100 fl=#81810100 pfl=0x2000000 fmt=-3}
        """.trimIndent()
        // wfl/pfl containing 0x2000 must not be mistaken for LayoutParams.fl.
        assertEquals(
            AppInspectDumpsysFallback.SecureWindowScan.NONE,
            AppInspectDumpsysFallback.detectSecureWindow(plain, "com.example.app"),
        )

        val otherPackageSecure = """
            Window #0 Window{2f3a1b0 u0 com.example.app/com.example.app.MainActivity}:
              package=com.example.app
              mAttrs=WM.LayoutParams{fl=0x81810100}
            Window #1 Window{3a4b5c6 u0 com.other.app/com.other.app.MainActivity}:
              package=com.other.app
              mAttrs=WM.LayoutParams{fl=0x81812100}
        """.trimIndent()
        assertEquals(
            AppInspectDumpsysFallback.SecureWindowScan.NONE,
            AppInspectDumpsysFallback.detectSecureWindow(otherPackageSecure, "com.example.app"),
        )
        assertEquals(
            AppInspectDumpsysFallback.SecureWindowScan.SECURE,
            AppInspectDumpsysFallback.detectSecureWindow(otherPackageSecure, "com.other.app"),
        )
        // 目标包无窗口 / 空输出：无法判定，必须 fail-closed。
        assertEquals(
            AppInspectDumpsysFallback.SecureWindowScan.UNKNOWN,
            AppInspectDumpsysFallback.detectSecureWindow(otherPackageSecure, "com.missing.app"),
        )
        assertEquals(
            AppInspectDumpsysFallback.SecureWindowScan.UNKNOWN,
            AppInspectDumpsysFallback.detectSecureWindow("", "com.example.app"),
        )
    }

    @Test
    fun packageNameValidationRejectsMalformedInput() {
        assertTrue(AppInspectDumpsysFallback.isValidPackageName("com.example.app"))
        assertFalse(AppInspectDumpsysFallback.isValidPackageName("com"))
        assertFalse(AppInspectDumpsysFallback.isValidPackageName("com.example;rm -rf /"))
    }
}
