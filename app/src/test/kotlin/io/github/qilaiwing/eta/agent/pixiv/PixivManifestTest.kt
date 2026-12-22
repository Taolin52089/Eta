package io.github.qilaiwing.eta.agent.pixiv

import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivSettingsActivity
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivViewerActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PixivManifestTest {

    @Before
    fun setUp() {
        PixivConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        PixivConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @Test
    fun pixivActivitiesAreRegisteredAndNotExported() {
        val app = RuntimeEnvironment.getApplication()
        val pm = app.packageManager

        val settingsComponent = ComponentName(app, PixivSettingsActivity::class.java)
        val settingsInfo = pm.getActivityInfo(settingsComponent, PackageManager.GET_META_DATA)
        assertNotNull(settingsInfo)
        assertFalse("PixivSettingsActivity 必须设置 exported=false", settingsInfo.exported)

        val viewerComponent = ComponentName(app, PixivViewerActivity::class.java)
        val viewerInfo = pm.getActivityInfo(viewerComponent, PackageManager.GET_META_DATA)
        assertNotNull(viewerInfo)
        assertFalse("PixivViewerActivity 必须设置 exported=false", viewerInfo.exported)
        assertTrue(
            "PixivViewerActivity 应自行处理 uiMode 变化以保留查看状态",
            (viewerInfo.configChanges and ActivityInfo.CONFIG_UI_MODE) != 0,
        )
        assertTrue(
            "PixivViewerActivity 应自行处理屏幕方向/尺寸变化",
            (viewerInfo.configChanges and ActivityInfo.CONFIG_ORIENTATION) != 0 &&
                (viewerInfo.configChanges and ActivityInfo.CONFIG_SCREEN_SIZE) != 0,
        )

        val viewerIntent = PixivViewerActivity.newIntent(app, illustId = "123456", initialPageIndex = 2)
        assertEquals(viewerComponent, viewerIntent.component)
        assertEquals("123456", viewerIntent.getStringExtra(PixivViewerActivity.EXTRA_ILLUST_ID))
        assertEquals(2, viewerIntent.getIntExtra(PixivViewerActivity.EXTRA_INITIAL_PAGE, 0))
    }

    @Test
    fun pixivConfigStoreUsesSafeDefaults() {
        val app = RuntimeEnvironment.getApplication()
        PixivConfigStore.resetForTesting(app)
        val cfg = PixivConfigStore.snapshot(app)
        assertFalse(cfg.enabled)
        assertTrue(cfg.hideR18)
        assertEquals(PixivImageQuality.LARGE, cfg.imageQuality)
        assertEquals(PixivBookmarkRestrict.PRIVATE, cfg.bookmarkRestrict)
        assertEquals(512, cfg.cacheLimitMb)
    }
}
