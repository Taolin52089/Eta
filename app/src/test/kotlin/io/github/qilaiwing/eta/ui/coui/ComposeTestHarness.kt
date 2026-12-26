package io.github.qilaiwing.eta.ui.coui

import android.app.Dialog
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Robolectric + Compose 测试基座：挂载真实 Activity/ComposeView，跨所有窗口（Activity/Dialog/Popup）收集语义节点。 */
internal class ComposeTestHarness : AutoCloseable {
    val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
    val activity: ComponentActivity = controller.get()
    val frameClock = BroadcastFrameClock()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
    val recomposer = Recomposer(scope.coroutineContext)
    private var mounted = false

    fun setContent(content: @Composable () -> Unit) {
        if (!mounted) {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            mounted = true
        }
        val composeView = ComposeView(activity).apply {
            setParentCompositionContext(recomposer)
            setContent(content)
        }
        activity.setContentView(composeView)
    }

    fun pump(frames: Int = 4, settleMs: Long = 0) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(frames) {
            Snapshot.sendApplyNotifications()
            looper.idle()
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            measureAndLayoutActivity()
            looper.idle()
        }
        if (settleMs > 0) {
            ShadowLooper.idleMainLooper(settleMs, TimeUnit.MILLISECONDS)
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                looper.idle()
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                measureAndLayoutActivity()
                looper.idle()
            }
        }
    }

    /** 推进足够时间让 COUI 浮层退场动画结束并释放窗口。 */
    fun settle() {
        repeat(4) {
            ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
            pump(frames = 2)
        }
    }

    private fun measureAndLayoutActivity() {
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

    val allNodes: List<SemanticsNode>
        get() {
            val result = mutableListOf<SemanticsNode>()
            fun visitView(view: View) {
                if (view is AbstractComposeView) {
                    val child = view.getChildAt(0)
                    if (child != null) {
                        runCatching {
                            val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                            val mergedRoot = owner.javaClass
                                .getMethod("getRootSemanticsNode")
                                .invoke(owner) as SemanticsNode
                            fun collect(node: SemanticsNode) {
                                result += node
                                node.children.forEach(::collect)
                            }
                            collect(mergedRoot)
                        }
                    }
                }
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) visitView(view.getChildAt(index))
                }
            }
            rootViews().forEach(::visitView)
            return result
        }

    fun rootViews(): List<View> {
        val wmg = Class.forName("android.view.WindowManagerGlobal")
            .getMethod("getInstance")
            .invoke(null)
        @Suppress("UNCHECKED_CAST")
        val views = wmg.javaClass.getDeclaredField("mViews").apply { isAccessible = true }
            .get(wmg) as List<*>
        return views.filterIsInstance<View>()
    }

    val allTexts: List<String>
        get() = allNodes.flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }

    fun clickableNodeWithText(text: String): SemanticsNode? =
        allNodes.firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
        }

    fun nodeWithText(text: String): SemanticsNode? =
        allNodes.firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
        }

    fun clickByText(text: String) {
        val node = clickableNodeWithText(text)
            ?: error("Expected clickable node with text '$text'. Available: $allTexts")
        val invoked = node.config[SemanticsActions.OnClick].action?.invoke()
        assertEquals("OnClick should be invoked for '$text'", true, invoked)
    }

    fun onClick(node: SemanticsNode): Boolean =
        node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() ?: false

    fun latestDialog(): Dialog? = ShadowDialog.getLatestDialog()

    fun shownDialogs(): List<Dialog> = ShadowDialog.getShownDialogs()

    fun pressBackInDialog(dialog: Dialog) {
        val window: Window = requireNotNull(dialog.window) { "Dialog has no window" }
        // Compose Dialog 使用 ComponentDialog（自身实现 OnBackPressedDispatcherOwner），
        // Robolectric 的 ShadowDialog 返回的正是该 Dialog 实例。
        val owner = (dialog as? OnBackPressedDispatcherOwner)
            ?: findBackDispatcherOwner(window.decorView)
            ?: error("Dialog window has no OnBackPressedDispatcherOwner")
        owner.onBackPressedDispatcher.onBackPressed()
    }

    /** 向独立 Popup 窗口派发系统返回键（PopupLayout 通过 dispatchKeyEvent 处理 BACK 的按下/抬起）。 */
    fun pressBackOnPopup(): Boolean {
        val activityDecor = activity.window.decorView
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
        var handled = false
        rootViews().filter { it !== activityDecor }.forEach { root ->
            val isDialogRoot = root is ViewGroup && (0 until root.childCount).any {
                root.getChildAt(it) is androidx.compose.ui.window.DialogWindowProvider
            }
            if (isDialogRoot) return@forEach
            val downHandled = root.dispatchKeyEvent(down)
            val upHandled = root.dispatchKeyEvent(up)
            handled = handled || downHandled || upHandled
        }
        return handled
    }

    private fun findBackDispatcherOwner(view: View): OnBackPressedDispatcherOwner? {
        if (view is OnBackPressedDispatcherOwner) return view
        // 优先走系统 ViewTree 标记（部分 AndroidX 版本为 internal 扩展，通过反射读取）
        runCatching {
            val cls = Class.forName("androidx.activity.ViewTreeOnBackPressedDispatcherOwner")
            val getter = cls.getMethod("getViewTreeOnBackPressedDispatcherOwner", View::class.java)
            val found = getter.invoke(null, view) as? OnBackPressedDispatcherOwner
            if (found != null) return found
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findBackDispatcherOwner(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    override fun close() {
        runCatching { recomposer.cancel() }
        scope.cancel()
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        runCatching { controller.pause().stop().destroy() }
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
    }
}
