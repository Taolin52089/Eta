package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.content.ComponentName
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderActivity
import io.github.qilaiwing.eta.ui.screens.manga.MangaSettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaConfigStoreTest {

    @Before
    fun setUp() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @Test
    fun defaultsAndPersistenceInStandalonePrefsWorkCorrectly() {
        val context = RuntimeEnvironment.getApplication()
        val initial = MangaConfigStore.snapshot(context)
        assertFalse(initial.enabled)
        assertEquals(MangaReadingMode.VERTICAL, initial.readingModeEnum)
        assertEquals(512, initial.maxDiskCacheMb)

        val updated = MangaConfigStore.update(context) {
            it.copy(
                enabled = true,
                customApiDomain = "https://www.cdngwc.club/",
                defaultReadingMode = MangaReadingMode.RTL.wireValue,
                maxDiskCacheMb = 1024,
            )
        }
        assertTrue(updated.enabled)
        assertEquals("https://www.cdngwc.club", updated.customApiDomain)
        assertEquals(MangaReadingMode.RTL, updated.readingModeEnum)
        assertEquals(1024, updated.maxDiskCacheMb)
        assertEquals(updated, MangaConfigStore.configFlow(context).value)
    }

    @Test
    fun originValidationRejectsHttpPathAndBadSyntax() {
        assertEquals("", MangaConfig.validateOrigin("   ").getOrThrow())
        assertEquals("https://www.cdngwc.club", MangaConfig.validateOrigin("https://www.cdngwc.club/").getOrThrow())
        assertEquals("https://cdn.example.com:8443", MangaConfig.validateOrigin("https://cdn.example.com:8443/").getOrThrow())

        assertTrue(MangaConfig.validateOrigin("http://www.cdngwc.club").isFailure)
        assertTrue(MangaConfig.validateOrigin("https://www.cdngwc.club/api").isFailure)
        assertTrue(MangaConfig.validateOrigin("https://user:pass@www.cdngwc.club").isFailure)
        assertTrue(MangaConfig.validateOrigin("not-a-url").isFailure)
    }

    @Test
    fun originValidationBlocksSpoofedPrivateDomainsAndAllowsRealLanIpv4() {
        assertTrue(MangaConfig.validateOrigin("http://10.evil.com").isFailure)
        assertTrue(MangaConfig.validateOrigin("http://192.168.evil.com").isFailure)
        assertTrue(MangaConfig.validateOrigin("http://127.0.0.1.evil.com").isFailure)
        assertTrue(MangaConfig.validateOrigin("http://172.16.evil.com").isFailure)
        assertTrue(MangaConfig.validateOrigin("http://10.999.0.1").isFailure)

        assertEquals("http://127.0.0.1:8080", MangaConfig.validateOrigin("http://127.0.0.1:8080/").getOrThrow())
        assertEquals("http://10.0.0.5", MangaConfig.validateOrigin("http://10.0.0.5").getOrThrow())
        assertEquals("http://192.168.1.2", MangaConfig.validateOrigin("http://192.168.1.2:80").getOrThrow())
        assertEquals("http://172.16.0.1", MangaConfig.validateOrigin("http://172.16.0.1").getOrThrow())
        assertTrue(MangaConfig.validateOrigin("http://172.32.0.1").isFailure)
    }

    @Test
    fun mangaActivitiesAreRegisteredAndNotExported() {
        val context = RuntimeEnvironment.getApplication()
        val readerInfo = context.packageManager.getActivityInfo(
            ComponentName(context, MangaReaderActivity::class.java),
            0,
        )
        val settingsInfo = context.packageManager.getActivityInfo(
            ComponentName(context, MangaSettingsActivity::class.java),
            0,
        )
        assertFalse(readerInfo.exported)
        assertFalse(settingsInfo.exported)
    }
}
