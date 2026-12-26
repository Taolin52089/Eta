package io.github.qilaiwing.eta.ui.navigation

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.itos.coui.navigation3.CouiBackPreset
import com.itos.coui.navigation3.PredictiveBackNavDisplay
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class AgentNavigation3DisplayTest {

    @Test
    fun appRouteUsesAndroidXNavigation3NavKey() {
        assertTrue(NavKey::class.java.isAssignableFrom(AppRoute::class.java))
        assertTrue(NavKey::class.java.isAssignableFrom(AppRoute.Home::class.java))
    }

    @Test
    fun predictiveBackNavDisplayEntersRestoresAndHandlesSystemBack() {
        withHost { activity, mount, pumpFrames ->
            var backStack: NavBackStack<AppRoute>? = null
            mount {
                AgentAppTheme(appearance = AppearanceSettings()) {
                    val stack = rememberAppBackStack(AppRoute.Home)
                    backStack = stack
                    val provider = entryProvider<AppRoute> {
                        entry<AppRoute.Home> { RouteLabel("route-home") }
                        entry<AppRoute.Settings> { RouteLabel("route-settings") }
                        entry<AppRoute.AppearanceSettings> { RouteLabel("route-appearance") }
                    }
                    PredictiveBackNavDisplay(
                        modifier = Modifier.fillMaxSize(),
                        entries = stack.map(provider),
                        preset = CouiBackPreset.AOSP,
                        backHandlerEnabled = true,
                        usePredictiveTransition = { _, _ -> true },
                        backgroundColor = EtaTheme.colors.surface,
                        contentColor = EtaTheme.colors.onSurface,
                        onBack = { stack.removeLastOrNull() },
                    )
                }
            }
            pumpFrames(12)

            val stack = requireNotNull(backStack)
            val systemBack = DirectNavigationEventInput().also { activity.navigationEventDispatcher.addInput(it) }
            assertEquals("route-home", visibleRouteLabel(activity))
            assertEquals(listOf(AppRoute.Home), stack.toList())

            stack.add(AppRoute.Settings)
            pumpFrames(32)
            assertEquals(listOf(AppRoute.Home, AppRoute.Settings), stack.toList())
            assertEquals("route-settings", visibleRouteLabel(activity))

            stack.add(AppRoute.AppearanceSettings)
            pumpFrames(32)
            assertEquals("route-appearance", visibleRouteLabel(activity))

            systemBack.pressBack()
            pumpFrames(32)
            assertEquals(listOf(AppRoute.Home, AppRoute.Settings), stack.toList())
            assertEquals("route-settings", visibleRouteLabel(activity))

            systemBack.pressBack()
            pumpFrames(32)
            assertEquals(listOf(AppRoute.Home), stack.toList())
            assertEquals("route-home", visibleRouteLabel(activity))
            activity.navigationEventDispatcher.removeInput(systemBack)
        }
    }

    @Test
    fun predictivePreviewDisabledStillPopsWithNormalBackTransition() {
        withHost { activity, mount, pumpFrames ->
            var backStack: NavBackStack<AppRoute>? = null
            mount {
                AgentAppTheme(appearance = AppearanceSettings()) {
                    val stack = rememberAppBackStack(AppRoute.Home, AppRoute.Settings)
                    backStack = stack
                    val provider = entryProvider<AppRoute> {
                        entry<AppRoute.Home> { RouteLabel("route-home") }
                        entry<AppRoute.Settings> { RouteLabel("route-settings") }
                    }
                    PredictiveBackNavDisplay(
                        modifier = Modifier.fillMaxSize(),
                        entries = stack.map(provider),
                        preset = CouiBackPreset.CHATGPT,
                        backHandlerEnabled = true,
                        usePredictiveTransition = { _, _ -> false },
                        backgroundColor = EtaTheme.colors.surface,
                        contentColor = EtaTheme.colors.onSurface,
                        onBack = { stack.removeLastOrNull() },
                    )
                }
            }
            pumpFrames(32)
            val stack = requireNotNull(backStack)
            val systemBack = DirectNavigationEventInput().also { activity.navigationEventDispatcher.addInput(it) }
            assertEquals("route-settings", visibleRouteLabel(activity))

            systemBack.pressBack()
            pumpFrames(32)
            assertEquals(listOf(AppRoute.Home), stack.toList())
            assertEquals("route-home", visibleRouteLabel(activity))
            activity.navigationEventDispatcher.removeInput(systemBack)
        }
    }

    private fun withHost(
        block: (ComponentActivity, (@androidx.compose.runtime.Composable () -> Unit) -> Unit, (Int) -> Unit) -> Unit,
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)
        var frameTimeNanos = 16_000_000L
        val looper = shadowOf(Looper.getMainLooper())
        try {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            val pumpFrames: (Int) -> Unit = { count ->
                repeat(count) {
                    Snapshot.sendApplyNotifications()
                    looper.idle()
                    ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
                    frameTimeNanos += 16_000_000L
                    frameClock.sendFrame(frameTimeNanos)
                    measureAndLayout(activity)
                    looper.idle()
                }
            }
            val mount: (@androidx.compose.runtime.Composable () -> Unit) -> Unit = { content ->
                val composeView = ComposeView(activity).apply {
                    setParentCompositionContext(recomposer)
                    setContent(content)
                }
                activity.setContentView(composeView)
            }
            block(activity, mount, pumpFrames)
        } finally {
            recomposer.cancel()
            scope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    private fun DirectNavigationEventInput.pressBack() {
        backStarted(NavigationEvent(swipeEdge = NavigationEvent.EDGE_NONE, progress = 0f, touchX = 0f, touchY = 0f, frameTimeMillis = 0L))
        backCompleted()
    }

    @androidx.compose.runtime.Composable
    private fun RouteLabel(text: String) {
        Box(Modifier.fillMaxSize()) {
            BasicText(
                text = text,
                style = EtaTheme.textStyles.body1.copy(color = EtaTheme.colors.onSurface),
            )
        }
    }

    private fun measureAndLayout(activity: ComponentActivity) {
        val decor = activity.window.decorView
        forceLayoutTree(decor)
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, 1080, 2400)
    }

    private fun forceLayoutTree(view: View) {
        view.forceLayout()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
        }
    }

    private fun visibleRouteLabel(activity: ComponentActivity): String? =
        collectTexts(activity.window.decorView).lastOrNull { it in RouteLabels }

    private fun collectTexts(root: View): List<String> {
        val result = mutableListOf<String>()
        fun visit(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootNode = owner.javaClass
                            .getMethod("getRootSemanticsNode")
                            .invoke(owner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result += node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    }
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(root)
        return result
    }

    private companion object {
        val RouteLabels = setOf("route-home", "route-settings", "route-appearance")
    }
}
