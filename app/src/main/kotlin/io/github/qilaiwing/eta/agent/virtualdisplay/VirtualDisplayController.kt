package io.github.qilaiwing.eta.agent.virtualdisplay

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.compose.ui.graphics.asImageBitmap
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.agent.accessibility.AgentAccessibilityService
import io.github.qilaiwing.eta.agent.device.BoundedRootCommandExecutor
import io.github.qilaiwing.eta.agent.device.DeviceToolContract
import io.github.qilaiwing.eta.agent.device.RootAccess
import io.github.qilaiwing.eta.agent.terminal.ShellProcessSupervisor
import io.github.qilaiwing.eta.core.AndroidAgentLogger
import io.github.qilaiwing.eta.core.safeLogType
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * 虚拟屏会话与生命周期中枢。
 *
 * 画面通过常驻 [ImageReader] 接收：
 * - 收起态（仅胶囊微缩取景器可见）按 ~6fps 节流更新，兼顾真实动感与低功耗；
 * - 展开态（画廊装裱视窗 / 用户手动接管）提升至 ~30fps 实时更新；
 * - Agent 调用 observe_screen(include_screenshot=true) 时直接提取最新原尺寸 Bitmap，无需等待无障碍截图冷却。
 */
internal object VirtualDisplayController {

    private val lock = Any()
    private val creationLock = Any()
    private val sessionState = VirtualDisplaySessionState()
    private val mutableSnapshots = MutableStateFlow(VirtualDisplaySnapshot.Inactive)
    val snapshots: StateFlow<VirtualDisplaySnapshot> = mutableSnapshots.asStateFlow()

    private val frameSequenceGenerator = AtomicLong(0L)
    private val touchSequenceGenerator = AtomicLong(0L)

    @Volatile
    private var highFrequencyPreview: Boolean = false

    private var displayResources: VirtualDisplaySessionResources? = null
    private var latestRawBitmap: Bitmap? = null
    private var activePhysicalWidth: Int = 0
    private var activePhysicalHeight: Int = 0
    private var activeLogicalWidth: Int = 0
    private var activeLogicalHeight: Int = 0
    private var activeDisplayRotation: Int = Surface.ROTATION_0
    private var activeRotatesWithContent: Boolean = false
    private var activeGeometryForcedByHint: Boolean = false
    private var activeOrientationHint: VirtualDisplayGeometry.OrientationHint =
        VirtualDisplayGeometry.OrientationHint.UNKNOWN
    private var activeAwaitingStableFrame: Boolean = false
    private var activeTransitionStartedAtElapsedMs: Long = 0L
    private var geometryPollerHandler: Handler? = null
    private var geometryPollerRunnable: Runnable? = null
    private var geometryPollGeneration: Long = 0L
    private var activeDisplayManager: DisplayManager? = null
    private var activeDisplayId: Int = Display.INVALID_DISPLAY
    private var activeToken: VirtualDisplaySessionState.Token? = null
    private var lastGeometryPollAtElapsedMs: Long = 0L
    private var lastFrameLogSignature: String = ""
    private var hiddenApiExempted: Boolean = false
    private var lastUiFrameAtElapsedMs: Long = 0L
    private val mutedPackages = linkedSetOf<String>()

    fun isBackendAvailable(rootAvailable: Boolean, lsposedAvailable: Boolean): Boolean =
        rootAvailable || lsposedAvailable

    fun setStageExpanded(expanded: Boolean) {
        highFrequencyPreview = expanded
    }

    fun setUserControlling(controlling: Boolean) {
        synchronized(lock) {
            val current = mutableSnapshots.value
            if (!current.active || current.userControlling == controlling) return
            mutableSnapshots.value = current.copy(userControlling = controlling)
            if (controlling) highFrequencyPreview = true
        }
    }

    fun currentDisplayId(): Int = synchronized(lock) {
        sessionState.active?.displayId ?: Display.DEFAULT_DISPLAY
    }

    /**
     * 确保受信任虚拟屏已就绪并返回其 displayId；不可用时返回 null，由调用方平滑回退至物理主屏。
     */
    fun ensureVirtualDisplay(
        context: Context,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint = VirtualDisplayGeometry.OrientationHint.UNKNOWN,
        initialAppName: String = "",
        initialPackageName: String = "",
    ): Int? {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(DisplayManager::class.java) ?: return null
        // 创建可包含 Binder 与 Root 等待；发布状态和释放不等待这把创建锁。
        synchronized(creationLock) {
            val existing = synchronized(lock) { sessionState.active }
            if (existing != null) {
                val bridge = synchronized(lock) { displayResources?.bridge }
                if ((bridge == null || bridge.isAlive) && isDisplayUsable(manager, existing.displayId)) {
                    val reusable = synchronized(lock) {
                        if (sessionState.isCurrent(existing.token)) {
                            Triple(activePhysicalWidth, activePhysicalHeight, existing.token)
                        } else {
                            null
                        }
                    }
                    if (reusable != null) {
                        val physicalWidth = reusable.first
                        val physicalHeight = reusable.second
                        val token = reusable.third
                        if (VirtualDisplayGeometry.needsOrientationRebuild(
                                physicalWidth = physicalWidth,
                                physicalHeight = physicalHeight,
                                targetOrientationHint = targetOrientationHint,
                            )
                        ) {
                            AndroidAgentLogger.info(
                                "Virtual display rebuild for target orientation: displayId=${existing.displayId} " +
                                    "oldPhysical=${physicalWidth}x$physicalHeight hint=$targetOrientationHint",
                            )
                            // 旧屏按 FLAG_DESTROY_CONTENT_ON_REMOVAL 语义同步销毁，避免异步回收与新屏创建竞态/泄漏。
                            releaseSession(appContext, rootAvailable, token, closeAsync = false)
                        } else {
                            reuseActiveDisplay(
                                appContext = appContext,
                                manager = manager,
                                displayId = existing.displayId,
                                physicalWidth = physicalWidth,
                                physicalHeight = physicalHeight,
                                token = token,
                                targetOrientationHint = targetOrientationHint,
                                initialAppName = initialAppName,
                                initialPackageName = initialPackageName,
                                rootAvailable = rootAvailable,
                            )
                            return existing.displayId
                        }
                    } else {
                        releaseSession(appContext, rootAvailable, existing.token)
                    }
                } else {
                    releaseSession(appContext, rootAvailable, existing.token)
                }
            }
            val token = synchronized(lock) { sessionState.begin() }
            val frameWorker = HandlerThread("eta-virtual-display-frame")
            var reader: ImageReader? = null
            var inProcessDisplay: VirtualDisplay? = null
            var rootBridge: RootVirtualDisplayBridge? = null
            var listener: DisplayManager.DisplayListener? = null
            var accepted = false
            try {
                val (baseWidth, baseHeight, densityDpi) = resolvePhysicalDisplayMetrics(appContext)
                val (width, height) = VirtualDisplayGeometry.orientedPhysicalSize(
                    physicalWidth = baseWidth,
                    physicalHeight = baseHeight,
                    hint = targetOrientationHint,
                )
                frameWorker.start()
                val frames = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
                reader = frames
                val handler = Handler(frameWorker.looper)
                frames.setOnImageAvailableListener(::onFrameAvailable, handler)
                if (rootAvailable()) {
                    rootBridge = RootVirtualDisplayBridge.create(
                        appContext, frames.surface, width, height, densityDpi, rootAvailable,
                    ) { process ->
                        val ownsSession = synchronized(lock) {
                            sessionState.isCurrent(token) && displayResources?.bridge?.process === process
                        }
                        if (ownsSession) releaseSession(appContext, rootAvailable, token)
                    }
                }
                val id = rootBridge?.displayId ?: run {
                    if (EtaApp.serviceInstance == null) return null
                    inProcessDisplay = tryCreateInProcessVirtualDisplay(
                        appContext, frames.surface, width, height, densityDpi,
                    )
                    inProcessDisplay?.display?.displayId ?: return null
                }
                listener = object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) = Unit
                    override fun onDisplayChanged(displayId: Int) {
                        if (displayId != id) return
                        if (!isDisplayUsable(manager, id)) {
                            releaseSession(appContext, rootAvailable, token)
                        } else {
                            updateDisplayRotation(manager, id, width, height, token)
                        }
                    }
                    override fun onDisplayRemoved(displayId: Int) {
                        if (displayId == id) releaseSession(appContext, rootAvailable, token)
                    }
                }
                manager.registerDisplayListener(listener, handler)
                if (!isDisplayUsable(manager, id)) {
                    val display = runCatching { manager.getDisplay(id) }.getOrNull()
                    val flags = display?.flags ?: 0
                    AndroidAgentLogger.warn(
                        "Virtual display rejected: displayId=$id reason=DISPLAY_NOT_USABLE " +
                            "present=${display != null} valid=${display?.isValid == true} " +
                            "flags=0x${Integer.toHexString(flags)} " +
                            "missing=${CanvasRoutingPolicy.missingDisplayFlagsDescription(flags)}",
                    )
                    return null
                }
                val geometry = resolveDisplayGeometry(manager, id, width, height, targetOrientationHint)
                val now = SystemClock.elapsedRealtime()
                synchronized(lock) {
                    if (rootBridge?.isAlive == false || !sessionState.activate(token, id)) return null
                    activePhysicalWidth = width
                    activePhysicalHeight = height
                    activeLogicalWidth = geometry.logicalWidth
                    activeLogicalHeight = geometry.logicalHeight
                    activeDisplayRotation = geometry.rotation
                    activeRotatesWithContent = geometry.rotatesWithContent
                    activeGeometryForcedByHint = geometry.forcedByHint
                    activeOrientationHint = targetOrientationHint
                    activeDisplayManager = manager
                    activeDisplayId = id
                    activeToken = token
                    lastGeometryPollAtElapsedMs = 0L
                    lastFrameLogSignature = ""
                    activeAwaitingStableFrame = true
                    activeTransitionStartedAtElapsedMs = now
                    displayResources = VirtualDisplaySessionResources(
                        frames, frameWorker, inProcessDisplay, rootBridge, manager, listener,
                    )
                    mutableSnapshots.value = VirtualDisplaySnapshot(
                        active = true,
                        displayId = id,
                        width = geometry.logicalWidth,
                        height = geometry.logicalHeight,
                        displayRotation = geometry.rotation,
                        appName = initialAppName,
                        packageName = initialPackageName,
                    )
                    accepted = true
                }
                scheduleGeometryPolling(
                    handler = handler,
                    manager = manager,
                    displayId = id,
                    physicalWidth = width,
                    physicalHeight = height,
                    token = token,
                    appContext = appContext,
                    rootAvailable = rootAvailable,
                )
                AndroidAgentLogger.info(
                    "Virtual display ready: displayId=$id logical=${geometry.logicalWidth}x${geometry.logicalHeight} " +
                        "physical=${width}x$height base=${baseWidth}x$baseHeight rotation=${geometry.rotation} " +
                        "rotatesWithContent=${geometry.rotatesWithContent} hint=$targetOrientationHint " +
                        "forcedByHint=${geometry.forcedByHint}",
                )
                return id
            } catch (exception: Exception) {
                AndroidAgentLogger.warn("Virtual display creation failed: type=${exception.safeLogType()}")
                return null
            } finally {
                if (!accepted) {
                    synchronized(lock) { sessionState.invalidate(token) }
                    VirtualDisplaySessionResources(
                        reader, frameWorker, inProcessDisplay, rootBridge, manager, listener,
                    ).close()
                }
            }
        }
    }

    /**
     * 复用已有虚拟屏但启动新目标应用：按目标方向提示刷新逻辑几何并清空旧应用帧/触控光效，
     * 保证首帧发布前舞台已经是新目标的正确方向。
     */
    private fun reuseActiveDisplay(
        appContext: Context,
        manager: DisplayManager,
        displayId: Int,
        physicalWidth: Int,
        physicalHeight: Int,
        token: VirtualDisplaySessionState.Token,
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint,
        initialAppName: String,
        initialPackageName: String,
        rootAvailable: () -> Boolean,
    ) {
        val now = SystemClock.elapsedRealtime()
        var clearedFrame = false
        synchronized(lock) {
            if (!sessionState.isCurrent(token)) return
            val current = mutableSnapshots.value
            if (!current.active || current.displayId != displayId) return
            val packageChanged = initialPackageName.isNotBlank() &&
                current.packageName.isNotBlank() &&
                current.packageName != initialPackageName
            val hintChanged = activeOrientationHint != targetOrientationHint
            clearedFrame = packageChanged || hintChanged
            if (clearedFrame) {
                latestRawBitmap?.let { if (!it.isRecycled) it.recycle() }
                latestRawBitmap = null
                activeAwaitingStableFrame = true
                activeTransitionStartedAtElapsedMs = now
            }
            val displayFlags = if (activeRotatesWithContent) {
                CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT
            } else {
                0
            }
            val geometry = VirtualDisplayGeometry.resolveDisplayGeometry(
                physicalWidth = physicalWidth,
                physicalHeight = physicalHeight,
                displayRotation = activeDisplayRotation,
                reportedLogicalWidth = current.width,
                reportedLogicalHeight = current.height,
                displayFlags = displayFlags,
                targetOrientationHint = targetOrientationHint,
            )
            val updated = if (clearedFrame) {
                current.prepareForTargetLaunch(
                    appName = initialAppName,
                    packageName = initialPackageName,
                    physicalWidth = physicalWidth,
                    physicalHeight = physicalHeight,
                    targetOrientationHint = targetOrientationHint,
                    displayRotation = activeDisplayRotation,
                    reportedLogicalWidth = current.width,
                    reportedLogicalHeight = current.height,
                    displayFlags = displayFlags,
                )
            } else {
                current.copy(
                    appName = initialAppName.ifBlank { current.appName },
                    packageName = initialPackageName.ifBlank { current.packageName },
                    width = geometry.logicalWidth,
                    height = geometry.logicalHeight,
                    displayRotation = geometry.rotation,
                )
            }
            mutableSnapshots.value = updated
            activeOrientationHint = targetOrientationHint
            lastFrameLogSignature = ""
        }
        updateDisplayRotation(
            manager = manager,
            displayId = displayId,
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            token = token,
            targetOrientationHint = targetOrientationHint,
        )
        rescheduleGeometryPolling(
            appContext = appContext,
            manager = manager,
            displayId = displayId,
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            token = token,
            rootAvailable = rootAvailable,
        )
        AndroidAgentLogger.info(
            "Virtual display reused: displayId=$displayId physical=${physicalWidth}x$physicalHeight " +
                "hint=$targetOrientationHint clearedFrame=$clearedFrame",
        )
    }

    private fun isDisplayUsable(manager: DisplayManager, displayId: Int): Boolean = try {
        val display = manager.getDisplay(displayId)
        display != null && display.isValid && CanvasRoutingPolicy.hasRequiredDisplayFlags(display.flags)
    } catch (exception: Exception) {
        AndroidAgentLogger.warnThrottled("virtual_display_validation_failed") {
            "Virtual display validation failed: type=${exception.safeLogType()}"
        }
        false
    }

    /**
     * 在虚拟屏上启动指定应用，并对其施加后台音频焦点静默保护。
     */
    fun launchAppOnVirtualDisplay(
        context: Context,
        packageName: String,
        appName: String,
        launchIntent: Intent,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
        checkCancellation: () -> Unit = {},
    ): Int? {
        checkCancellation()
        val appContext = context.applicationContext
        val orientationHint = VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(
            context = appContext,
            intent = launchIntent,
            packageName = packageName,
        )
        val displayId = ensureVirtualDisplay(
            context = context,
            rootAvailable = rootAvailable,
            targetOrientationHint = orientationHint,
            initialAppName = appName,
            initialPackageName = packageName,
        ) ?: return null
        checkCancellation()
        AndroidAgentLogger.info(
            "Virtual display launch target: displayId=$displayId package=$packageName hint=$orientationHint",
        )
        mutePackageAudioFocusIfPossible(appContext, packageName, rootAvailable)

        var launchedByRoot = false
        if (rootAvailable()) {
            val userId = DeviceToolContract.appUserId(appContext)
            val component = launchIntent.component?.flattenToShortString()
            if (!component.isNullOrBlank()) {
                val cmd = "am start --user $userId --display $displayId -n ${DeviceToolContract.quote(component)}"
                val exec = BoundedRootCommandExecutor(AndroidAgentLogger, rootAvailable = rootAvailable)
                try {
                    launchedByRoot = exec.execute(cmd, timeoutMillis = 6_000L).exitCode == 0
                } finally {
                    exec.close()
                }
            }
        }

        if (!launchedByRoot) {
            checkCancellation()
            val startedInProcess = runCatching {
                val intent = Intent(launchIntent).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
                appContext.startActivity(intent, options.toBundle())
                true
            }.getOrElse { throwable ->
                AndroidAgentLogger.debug {
                    "Virtual display startActivity in-process fallback: type=${throwable.safeLogType()}"
                }
                false
            }
            if (!startedInProcess) return null
        }

        synchronized(lock) {
            val current = mutableSnapshots.value
            if (current.active && current.displayId == displayId) {
                mutableSnapshots.value = current.copy(
                    appName = appName,
                    packageName = packageName,
                    materializingToMain = false,
                )
            }
        }
        return displayId
    }

    /**
     * 在虚拟屏上打开外部 URI。
     */
    fun openUriOnVirtualDisplay(
        context: Context,
        intent: Intent,
        targetLabel: String,
        packageName: String = "",
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
        checkCancellation: () -> Unit = {},
    ): Int? {
        checkCancellation()
        val appContext = context.applicationContext
        val normalizedPackage = packageName.trim()
        val orientationHint = VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(
            context = appContext,
            intent = intent,
            packageName = normalizedPackage,
        )
        val displayId = ensureVirtualDisplay(
            context = context,
            rootAvailable = rootAvailable,
            targetOrientationHint = orientationHint,
            initialAppName = targetLabel.ifBlank { intent.data?.host ?: intent.data?.scheme.orEmpty() },
            initialPackageName = normalizedPackage,
        ) ?: return null
        checkCancellation()
        AndroidAgentLogger.info(
            "Virtual display openUri target: displayId=$displayId package=$normalizedPackage hint=$orientationHint",
        )
        if (normalizedPackage.isNotEmpty()) {
            mutePackageAudioFocusIfPossible(appContext, normalizedPackage, rootAvailable)
        }
        val started = runCatching {
            val launch = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
            appContext.startActivity(launch, options.toBundle())
            true
        }.getOrDefault(false)

        if (!started && rootAvailable()) {
            checkCancellation()
            val uriString = intent.dataString ?: return null
            val userId = DeviceToolContract.appUserId(appContext)
            val exec = BoundedRootCommandExecutor(AndroidAgentLogger, rootAvailable = rootAvailable)
            val ok = try {
                exec.execute(
                    "am start --user $userId --display $displayId -a android.intent.action.VIEW -d ${DeviceToolContract.quote(uriString)}",
                    timeoutMillis = 6_000L,
                ).exitCode == 0
            } finally {
                exec.close()
            }
            if (!ok) return null
        } else if (!started) {
            return null
        }

        synchronized(lock) {
            val current = mutableSnapshots.value
            if (current.active && current.displayId == displayId) {
                mutableSnapshots.value = current.copy(
                    appName = targetLabel.ifBlank { current.appName },
                    packageName = normalizedPackage.ifBlank { current.packageName },
                    materializingToMain = false,
                )
            }
        }
        return displayId
    }

    /**
     * 将虚拟屏中正在运行的应用无缝破壁移交到物理主屏（DEFAULT_DISPLAY）。
     * 先触发 UI 层的全屏放大贴合过渡，同时在底层原位迁移 RootTask，迁移落定后再释放虚拟屏。
     */
    fun handoffToMainDisplay(
        context: Context,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
    ): Boolean {
        val snapshot = synchronized(lock) {
            val current = mutableSnapshots.value
            if (!current.active || current.materializingToMain || !CanvasRoutingPolicy.isVirtualDisplay(current.displayId)) {
                return false
            }
            mutableSnapshots.value = current.copy(
                userControlling = false,
                materializingToMain = true,
            )
            highFrequencyPreview = true
            current
        }

        val handoffStartedAtMs = SystemClock.elapsedRealtime()
        val appContext = context.applicationContext
        restoreMutedPackages(appContext, rootAvailable)

        val outcome = moveVirtualTaskToMainDisplay(
            context = appContext,
            displayId = snapshot.displayId,
            packageName = snapshot.packageName,
            rootAvailable = rootAvailable,
        )

        if (outcome.moved) {
            AndroidAgentLogger.info(
                "Virtual display handoff succeeded: displayId=${snapshot.displayId} " +
                    "method=${outcome.method} detail=${outcome.detail}",
            )
            val settleDelayMs = if (outcome.method == HANDOFF_METHOD_LAUNCH_FALLBACK) {
                // 兜底 startActivity 为异步任务迁移：无论前面路径耗时多久，都留出落定窗口后再销毁虚拟屏。
                HANDOFF_FALLBACK_SETTLE_MS
            } else {
                // moveRootTaskToDisplay 同步完成，只需补齐 280ms 放大贴合动画的剩余时间。
                val elapsed = SystemClock.elapsedRealtime() - handoffStartedAtMs
                (HANDOFF_ANIMATION_MS - elapsed).coerceAtLeast(0L)
            }
            if (settleDelayMs > 0L) {
                try {
                    Thread.sleep(settleDelayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        } else {
            AndroidAgentLogger.warn(
                "Virtual display handoff failed: displayId=${snapshot.displayId} " +
                    "method=${outcome.method} detail=${outcome.detail}",
            )
        }

        release(appContext, rootAvailable)
        return outcome.moved
    }

    /**
     * 当虚拟屏内部发生跨应用跳转（如从应用 A 跳往应用 B 或拉起授权页）时，同步更新当前虚拟屏承载的包名与应用名。
     */
    fun onTopPackageObserved(
        context: Context,
        observedPackage: String,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
    ) {
        val pkg = observedPackage.trim()
        if (pkg.isBlank() || pkg == "android" || pkg == "com.android.systemui" || pkg == context.packageName) return
        val current = synchronized(lock) { mutableSnapshots.value }
        if (!current.active) return
        val appContext = context.applicationContext
        val resolvedHint = VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(
            context = appContext,
            intent = null,
            packageName = pkg,
        )
        val packageChanged = current.packageName != pkg
        val hintNeedsUpdate = !packageChanged &&
            resolvedHint != VirtualDisplayGeometry.OrientationHint.UNKNOWN &&
            synchronized(lock) {
                activeOrientationHint == VirtualDisplayGeometry.OrientationHint.UNKNOWN
            }
        if (!packageChanged && !hintNeedsUpdate) return
        val resolvedName = if (packageChanged) {
            runCatching {
                val pm = appContext.packageManager
                val info = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(info).toString().trim().takeIf { it.isNotBlank() }
            }.getOrNull() ?: pkg
        } else {
            current.appName
        }
        if (packageChanged) {
            mutePackageAudioFocusIfPossible(appContext, pkg, rootAvailable)
        }
        val now = SystemClock.elapsedRealtime()
        val refresh = synchronized(lock) {
            val latest = mutableSnapshots.value
            if (!latest.active) return
            if (!packageChanged &&
                latest.packageName == pkg &&
                activeOrientationHint == resolvedHint
            ) {
                return
            }
            latestRawBitmap?.let { if (!it.isRecycled) it.recycle() }
            latestRawBitmap = null
            activeOrientationHint = resolvedHint
            activeAwaitingStableFrame = true
            activeTransitionStartedAtElapsedMs = now
            lastFrameLogSignature = ""
            val displayFlags = if (activeRotatesWithContent) {
                CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT
            } else {
                0
            }
            val geometry = VirtualDisplayGeometry.resolveDisplayGeometry(
                physicalWidth = activePhysicalWidth,
                physicalHeight = activePhysicalHeight,
                displayRotation = activeDisplayRotation,
                reportedLogicalWidth = latest.width,
                reportedLogicalHeight = latest.height,
                displayFlags = displayFlags,
                targetOrientationHint = resolvedHint,
            )
            mutableSnapshots.value = latest.copy(
                packageName = if (packageChanged) pkg else latest.packageName,
                appName = resolvedName,
                width = geometry.logicalWidth,
                height = geometry.logicalHeight,
                displayRotation = geometry.rotation,
                frame = null,
                touchEffect = null,
                materializingToMain = false,
            )
            val manager = activeDisplayManager
            val displayId = activeDisplayId
            val token = activeToken
            if (manager != null && token != null && CanvasRoutingPolicy.isVirtualDisplay(displayId)) {
                GeometryRefreshRequest(
                    manager = manager,
                    displayId = displayId,
                    physicalWidth = activePhysicalWidth,
                    physicalHeight = activePhysicalHeight,
                    token = token,
                    targetOrientationHint = resolvedHint,
                )
            } else {
                null
            }
        } ?: return
        updateDisplayRotation(
            manager = refresh.manager,
            displayId = refresh.displayId,
            physicalWidth = refresh.physicalWidth,
            physicalHeight = refresh.physicalHeight,
            token = refresh.token,
            targetOrientationHint = refresh.targetOrientationHint,
        )
        rescheduleGeometryPolling(
            appContext = appContext,
            manager = refresh.manager,
            displayId = refresh.displayId,
            physicalWidth = refresh.physicalWidth,
            physicalHeight = refresh.physicalHeight,
            token = refresh.token,
            rootAvailable = rootAvailable,
        )
        AndroidAgentLogger.info(
            "Virtual display top package switched: displayId=${refresh.displayId} package=$pkg hint=$resolvedHint",
        )
    }
    fun captureScreenshotBitmap(waitUpToMs: Long = 450L): Bitmap? {
        val deadline = SystemClock.elapsedRealtime() + waitUpToMs.coerceAtLeast(0L)
        while (true) {
            var rawCopy: Bitmap? = null
            var physicalWidth = 0
            var physicalHeight = 0
            var logicalWidth = 0
            var logicalHeight = 0
            var rotation = Surface.ROTATION_0
            var rotatesWithContent = false
            var geometryForcedByHint = false
            var orientationHint = VirtualDisplayGeometry.OrientationHint.UNKNOWN
            synchronized(lock) {
                val raw = latestRawBitmap
                if (raw != null && !raw.isRecycled) {
                    physicalWidth = activePhysicalWidth
                    physicalHeight = activePhysicalHeight
                    logicalWidth = activeLogicalWidth.takeIf { it > 0 } ?: mutableSnapshots.value.width
                    logicalHeight = activeLogicalHeight.takeIf { it > 0 } ?: mutableSnapshots.value.height
                    rotation = activeDisplayRotation
                    rotatesWithContent = activeRotatesWithContent
                    geometryForcedByHint = activeGeometryForcedByHint
                    orientationHint = activeOrientationHint
                    rawCopy = runCatching { raw.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                } else if (sessionState.active == null) {
                    return null
                }
            }
            val copy = rawCopy
            if (copy != null) {
                val transform = resolveFrameTransformForBitmap(
                    bitmap = copy,
                    physicalWidth = physicalWidth,
                    physicalHeight = physicalHeight,
                    logicalWidth = logicalWidth,
                    logicalHeight = logicalHeight,
                    displayRotation = rotation,
                    rotatesWithContent = rotatesWithContent,
                    geometryForcedByHint = geometryForcedByHint,
                    targetOrientationHint = orientationHint,
                )
                val result = runCatching {
                    VirtualDisplayGeometry.transformFrameBitmap(copy, transform, maxLongSide = null)
                }.getOrNull()
                if (result == null) {
                    if (!copy.isRecycled) copy.recycle()
                    return null
                }
                if (result !== copy && !copy.isRecycled) copy.recycle()
                return result
            }
            if (SystemClock.elapsedRealtime() >= deadline) return null
            try {
                Thread.sleep(40L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
        }
    }

    fun emitTapEffect(x: Int, y: Int, longPress: Boolean = false, durationMs: Int = 600) {
        synchronized(lock) {
            val current = mutableSnapshots.value
            if (!current.active || current.width <= 0 || current.height <= 0) return
            val nx = (x.toFloat() / current.width).coerceIn(0f, 1f)
            val ny = (y.toFloat() / current.height).coerceIn(0f, 1f)
            val effect = VirtualTouchEffect.Tap(
                sequence = touchSequenceGenerator.incrementAndGet(),
                createdAtMs = SystemClock.uptimeMillis(),
                normalizedX = nx,
                normalizedY = ny,
                longPress = longPress,
                durationMs = durationMs.coerceIn(180, 3_000),
            )
            mutableSnapshots.value = current.copy(touchEffect = effect)
        }
    }

    fun emitSwipeEffect(
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        durationMs: Int = 420,
        isScrollAction: Boolean = false,
    ) {
        synchronized(lock) {
            val current = mutableSnapshots.value
            if (!current.active || current.width <= 0 || current.height <= 0) return
            val effect = VirtualTouchEffect.Swipe(
                sequence = touchSequenceGenerator.incrementAndGet(),
                createdAtMs = SystemClock.uptimeMillis(),
                startX = (x1.toFloat() / current.width).coerceIn(0f, 1f),
                startY = (y1.toFloat() / current.height).coerceIn(0f, 1f),
                endX = (x2.toFloat() / current.width).coerceIn(0f, 1f),
                endY = (y2.toFloat() / current.height).coerceIn(0f, 1f),
                durationMs = durationMs.coerceIn(100, 2_000),
                isScrollAction = isScrollAction,
            )
            mutableSnapshots.value = current.copy(touchEffect = effect)
        }
    }

    /**
     * 用户在画廊视窗画布上直接触摸时，将归一化坐标注入虚拟屏。
     */
    fun dispatchUserTapOnCanvas(
        normalizedX: Float,
        normalizedY: Float,
        longPress: Boolean = false,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
    ) {
        val snapshot = mutableSnapshots.value
        if (!snapshot.active || !CanvasRoutingPolicy.isVirtualDisplay(snapshot.displayId)) return
        val x = (normalizedX.coerceIn(0f, 1f) * (snapshot.width - 1)).roundToInt()
        val y = (normalizedY.coerceIn(0f, 1f) * (snapshot.height - 1)).roundToInt()
        emitTapEffect(x, y, longPress = longPress)
        thread(name = "eta-vd-user-tap", isDaemon = true) {
            val duration = if (longPress) 650L else 55L
            val dispatched = AgentAccessibilityService.current()
                ?.gestureTap(x.toFloat(), y.toFloat(), durationMs = duration, displayId = snapshot.displayId)
                ?.ok == true
            if (!dispatched && rootAvailable()) {
                val exec = BoundedRootCommandExecutor(AndroidAgentLogger, rootAvailable = rootAvailable)
                try {
                    val cmd = if (longPress) {
                        "input -d ${snapshot.displayId} swipe $x $y $x $y 650"
                    } else {
                        "input -d ${snapshot.displayId} tap $x $y"
                    }
                    exec.execute(cmd, timeoutMillis = 5_000L)
                } finally {
                    exec.close()
                }
            }
        }
    }

    fun dispatchUserSwipeOnCanvas(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Int = 320,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
    ) {
        val snapshot = mutableSnapshots.value
        if (!snapshot.active || !CanvasRoutingPolicy.isVirtualDisplay(snapshot.displayId)) return
        val x1 = (startX.coerceIn(0f, 1f) * (snapshot.width - 1)).roundToInt()
        val y1 = (startY.coerceIn(0f, 1f) * (snapshot.height - 1)).roundToInt()
        val x2 = (endX.coerceIn(0f, 1f) * (snapshot.width - 1)).roundToInt()
        val y2 = (endY.coerceIn(0f, 1f) * (snapshot.height - 1)).roundToInt()
        val safeDuration = durationMs.coerceIn(140, 1_000)
        emitSwipeEffect(x1, y1, x2, y2, safeDuration)
        thread(name = "eta-vd-user-swipe", isDaemon = true) {
            val dispatched = AgentAccessibilityService.current()
                ?.gestureSwipe(
                    x1.toFloat(),
                    y1.toFloat(),
                    x2.toFloat(),
                    y2.toFloat(),
                    durationMs = safeDuration.toLong(),
                    displayId = snapshot.displayId,
                )?.ok == true
            if (!dispatched && rootAvailable()) {
                val exec = BoundedRootCommandExecutor(AndroidAgentLogger, rootAvailable = rootAvailable)
                try {
                    exec.execute(
                        "input -d ${snapshot.displayId} swipe $x1 $y1 $x2 $y2 $safeDuration",
                        timeoutMillis = 5_000L,
                    )
                } finally {
                    exec.close()
                }
            }
        }
    }

    fun release(
        context: Context? = null,
        rootAvailable: () -> Boolean = { RootAccess.isGranted },
    ) = releaseSession(context, rootAvailable)

    private fun releaseSession(
        context: Context?,
        rootAvailable: () -> Boolean,
        expected: VirtualDisplaySessionState.Token? = null,
        closeAsync: Boolean = true,
    ) {
        val resources = synchronized(lock) {
            if (expected != null && !sessionState.isCurrent(expected)) return
            geometryPollerRunnable?.let { poller -> geometryPollerHandler?.removeCallbacks(poller) }
            geometryPollerRunnable = null
            geometryPollerHandler = null
            geometryPollGeneration += 1
            sessionState.invalidate()
            highFrequencyPreview = false
            mutableSnapshots.value = VirtualDisplaySnapshot.Inactive
            if (context != null && mutedPackages.isNotEmpty()) {
                restoreMutedPackages(context.applicationContext, rootAvailable)
            } else {
                mutedPackages.clear()
            }
            val detached = displayResources
            displayResources = null
            latestRawBitmap?.let { if (!it.isRecycled) it.recycle() }
            latestRawBitmap = null
            activePhysicalWidth = 0
            activePhysicalHeight = 0
            activeLogicalWidth = 0
            activeLogicalHeight = 0
            activeDisplayRotation = Surface.ROTATION_0
            activeRotatesWithContent = false
            activeGeometryForcedByHint = false
            activeOrientationHint = VirtualDisplayGeometry.OrientationHint.UNKNOWN
            activeAwaitingStableFrame = false
            activeTransitionStartedAtElapsedMs = 0L
            activeDisplayManager = null
            activeDisplayId = Display.INVALID_DISPLAY
            activeToken = null
            lastGeometryPollAtElapsedMs = 0L
            lastFrameLogSignature = ""
            lastUiFrameAtElapsedMs = 0L
            detached
        }
        if (resources != null) {
            if (closeAsync) {
                thread(name = "eta-vd-cleanup", isDaemon = true) { resources.close() }
            } else {
                resources.close()
            }
        }
    }

    private fun onFrameAvailable(reader: ImageReader) {
        val geometryChangedBeforeFrame = runCatching { refreshActiveDisplayGeometryIfDue() }.getOrDefault(false)
        if (geometryChangedBeforeFrame) {
            // 旋转后的首个排队帧可能仍属于旧方向，丢弃一次并等待新方向帧。
            val skipped = runCatching { reader.acquireLatestImage() }.getOrNull()
            if (skipped != null) runCatching { skipped.close() }
            return
        }
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Throwable) {
            null
        } ?: return
        var storedRaw: Bitmap? = null
        var previewBitmap: Bitmap? = null
        var accepted = false
        try {
            val now = SystemClock.elapsedRealtime()
            val raw = decodeImageToBitmap(image) ?: return
            storedRaw = raw
            val state = synchronized(lock) {
                if (sessionState.active == null || displayResources?.reader !== reader) return
                val current = mutableSnapshots.value
                ActiveFrameState(
                    rotation = activeDisplayRotation,
                    physicalWidth = activePhysicalWidth,
                    physicalHeight = activePhysicalHeight,
                    logicalWidth = activeLogicalWidth.takeIf { it > 0 } ?: current.width,
                    logicalHeight = activeLogicalHeight.takeIf { it > 0 } ?: current.height,
                    rotatesWithContent = activeRotatesWithContent,
                    forcedByHint = activeGeometryForcedByHint,
                    orientationHint = activeOrientationHint,
                    snapshot = current,
                )
            }
            var rotation = state.rotation
            var logicalWidth = state.logicalWidth
            var logicalHeight = state.logicalHeight
            var rotatesWithContent = state.rotatesWithContent
            var forcedByHint = state.forcedByHint
            var orientationHint = state.orientationHint
            var geometryUpdatedByInference = false

            // 目标方向未知时：若竖屏缓冲中出现与物理宽高比匹配的横向内容带，
            // 在发布首帧前直接归一化为横屏逻辑尺寸，避免先露出竖屏上半区。
            if (orientationHint == VirtualDisplayGeometry.OrientationHint.UNKNOWN &&
                !forcedByHint &&
                (rotation == Surface.ROTATION_0 || rotation == Surface.ROTATION_180)
            ) {
                val inferred = runCatching {
                    VirtualDisplayGeometry.detectStrongContentBandOrientation(
                        source = raw,
                        physicalWidth = state.physicalWidth,
                        physicalHeight = state.physicalHeight,
                    )
                }.getOrNull()
                if (inferred != null && inferred != VirtualDisplayGeometry.OrientationHint.UNKNOWN) {
                    val geometry = VirtualDisplayGeometry.resolveDisplayGeometry(
                        physicalWidth = state.physicalWidth,
                        physicalHeight = state.physicalHeight,
                        displayRotation = rotation,
                        reportedLogicalWidth = state.snapshot.width,
                        reportedLogicalHeight = state.snapshot.height,
                        displayFlags = if (rotatesWithContent) {
                            CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT
                        } else {
                            0
                        },
                        targetOrientationHint = inferred,
                    )
                    val applied = synchronized(lock) {
                        if (sessionState.active == null || displayResources?.reader !== reader) {
                            return@synchronized false
                        }
                        if (activeOrientationHint != state.orientationHint ||
                            activeLogicalWidth != state.logicalWidth ||
                            activeLogicalHeight != state.logicalHeight ||
                            activeDisplayRotation != state.rotation
                        ) {
                            return@synchronized false
                        }
                        activeOrientationHint = inferred
                        activeDisplayRotation = geometry.rotation
                        activeLogicalWidth = geometry.logicalWidth
                        activeLogicalHeight = geometry.logicalHeight
                        activeGeometryForcedByHint = geometry.forcedByHint
                        activeAwaitingStableFrame = true
                        activeTransitionStartedAtElapsedMs = now
                        val current = mutableSnapshots.value
                        if (current.active) {
                            mutableSnapshots.value = current.copy(
                                width = geometry.logicalWidth,
                                height = geometry.logicalHeight,
                                displayRotation = geometry.rotation,
                                frame = null,
                            )
                        }
                        lastFrameLogSignature = ""
                        true
                    }
                    if (!applied) return
                    orientationHint = inferred
                    rotation = geometry.rotation
                    logicalWidth = geometry.logicalWidth
                    logicalHeight = geometry.logicalHeight
                    forcedByHint = geometry.forcedByHint
                    geometryUpdatedByInference = true
                    AndroidAgentLogger.info(
                        "Virtual display orientation inferred from frame: hint=$inferred " +
                            "physical=${state.physicalWidth}x${state.physicalHeight} " +
                            "logical=${logicalWidth}x$logicalHeight rotation=$rotation raw=${raw.width}x${raw.height}",
                    )
                }
            }

            val hasVisibleContent = runCatching { VirtualDisplayGeometry.hasVisibleContent(raw) }.getOrDefault(true)
            val transition = synchronized(lock) {
                if (sessionState.active == null || displayResources?.reader !== reader) return
                activeAwaitingStableFrame to activeTransitionStartedAtElapsedMs
            }
            if (transition.first && !hasVisibleContent &&
                now - transition.second < TRANSITION_BLACK_GRACE_MS
            ) {
                // 启动/切换/旋转过渡期的全黑帧不发布，等待真实首帧；超时后仍接受全黑画面。
                return
            }

            val minIntervalMs = if (highFrequencyPreview) 30L else 160L
            val shouldUpdateUi: Boolean
            val logSignature: String
            val shouldLogFrame: Boolean
            var snapshotGeometryMismatch = false
            synchronized(lock) {
                if (sessionState.active == null || displayResources?.reader !== reader) return
                if (activeDisplayRotation != rotation ||
                    activeLogicalWidth != logicalWidth ||
                    activeLogicalHeight != logicalHeight ||
                    activeRotatesWithContent != rotatesWithContent ||
                    activeGeometryForcedByHint != forcedByHint ||
                    activeOrientationHint != orientationHint
                ) {
                    return
                }
                val current = mutableSnapshots.value
                snapshotGeometryMismatch = current.displayRotation != rotation ||
                    current.width != logicalWidth ||
                    current.height != logicalHeight
                shouldUpdateUi = snapshotGeometryMismatch ||
                    geometryUpdatedByInference ||
                    now - lastUiFrameAtElapsedMs >= minIntervalMs ||
                    latestRawBitmap == null
                logSignature = "${raw.width}x${raw.height}|${logicalWidth}x${logicalHeight}|" +
                    "rot=$rotation|rwc=$rotatesWithContent|forced=$forcedByHint|hint=$orientationHint"
                shouldLogFrame = logSignature != lastFrameLogSignature
                if (shouldLogFrame) lastFrameLogSignature = logSignature
            }
            if (shouldLogFrame) {
                AndroidAgentLogger.info(
                    "Virtual display frame: raw=${raw.width}x${raw.height} " +
                        "logical=${logicalWidth}x${logicalHeight} rotation=$rotation " +
                        "rotatesWithContent=$rotatesWithContent forcedByHint=$forcedByHint hint=$orientationHint",
                )
            }

            val transform = resolveFrameTransformForBitmap(
                bitmap = raw,
                physicalWidth = state.physicalWidth,
                physicalHeight = state.physicalHeight,
                logicalWidth = logicalWidth,
                logicalHeight = logicalHeight,
                displayRotation = rotation,
                rotatesWithContent = rotatesWithContent,
                geometryForcedByHint = forcedByHint,
                targetOrientationHint = orientationHint,
            )
            // 常规旋转路径先缩放再旋转；letterbox/已逻辑方向路径先裁剪再缩放，避免 UI 顶部黑条。
            previewBitmap = if (shouldUpdateUi) {
                runCatching {
                    VirtualDisplayGeometry.transformPreviewBitmap(
                        source = raw,
                        transform = transform,
                        maxLongSide = if (highFrequencyPreview) 1080 else 480,
                    )
                }.getOrNull()
            } else {
                null
            }

            var oldRaw: Bitmap? = null
            synchronized(lock) {
                if (sessionState.active == null || displayResources?.reader !== reader) {
                    // 会话已释放或替换，丢弃过渡帧。
                } else if (activeDisplayRotation != rotation ||
                    activeLogicalWidth != logicalWidth ||
                    activeLogicalHeight != logicalHeight ||
                    activeRotatesWithContent != rotatesWithContent ||
                    activeGeometryForcedByHint != forcedByHint ||
                    activeOrientationHint != orientationHint
                ) {
                    // 旋转事件/方向推断与旧方向帧交错时丢弃旧帧，等待新方向帧。
                } else {
                    oldRaw = latestRawBitmap
                    latestRawBitmap = raw
                    accepted = true
                    val current = mutableSnapshots.value
                    if (current.active) {
                        var next = current.copy(
                            width = logicalWidth,
                            height = logicalHeight,
                            displayRotation = rotation,
                        )
                        if (previewBitmap != null) {
                            next = next.copy(
                                frame = previewBitmap.asImageBitmap(),
                                frameSequence = frameSequenceGenerator.incrementAndGet(),
                            )
                            lastUiFrameAtElapsedMs = now
                        } else if (snapshotGeometryMismatch || geometryUpdatedByInference) {
                            // 尺寸/方向变化但预览生成失败时宁可清空旧比例画面，也不发布拉伸过渡帧。
                            next = next.copy(frame = null)
                        }
                        mutableSnapshots.value = next
                    }
                    activeAwaitingStableFrame = false
                }
            }
            if (!accepted) return
            oldRaw?.let { old ->
                if (old !== raw && !old.isRecycled) old.recycle()
            }
        } catch (_: Throwable) {
            // 单帧解码异常不影响后续帧流
        } finally {
            if (!accepted && storedRaw != null && !storedRaw.isRecycled) storedRaw.recycle()
            if (!accepted && previewBitmap != null && !previewBitmap.isRecycled) previewBitmap.recycle()
            runCatching { image.close() }
        }
    }

    private fun decodeImageToBitmap(image: Image): Bitmap? {
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return null

        // 优先直接通过 HardwareBuffer 映射，避免不同 ROM Gralloc 行尾 padding 差异导致的 BufferUnderflowException
        runCatching {
            image.hardwareBuffer?.use { hb ->
                val wrapped = Bitmap.wrapHardwareBuffer(hb, ColorSpace.get(ColorSpace.Named.SRGB))
                if (wrapped != null) {
                    try {
                        return wrapped.copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        if (!wrapped.isRecycled) wrapped.recycle()
                    }
                }
            }
        }

        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer ?: return null
        buffer.rewind()
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0 || rowStride <= 0) return null
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        if (paddedWidth < width) return null

        val requiredBytes = paddedWidth * height * 4
        val safeHeight = if (buffer.remaining() >= requiredBytes) {
            height
        } else {
            (buffer.remaining() / (paddedWidth * 4)).coerceAtMost(height)
        }
        if (safeHeight <= 0) return null

        val rawBitmap = Bitmap.createBitmap(paddedWidth, safeHeight, Bitmap.Config.ARGB_8888)
        rawBitmap.copyPixelsFromBuffer(buffer)
        return if (paddedWidth == width && safeHeight == height) {
            rawBitmap
        } else {
            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, safeHeight)
            rawBitmap.recycle()
            cropped
        }
    }

    private data class RawDisplayInfo(
        val logicalWidth: Int,
        val logicalHeight: Int,
        val rotation: Int,
        val flags: Int,
    )

    private data class GeometryRefreshRequest(
        val manager: DisplayManager,
        val displayId: Int,
        val physicalWidth: Int,
        val physicalHeight: Int,
        val token: VirtualDisplaySessionState.Token,
        val targetOrientationHint: VirtualDisplayGeometry.OrientationHint? = null,
    )

    private data class ActiveFrameState(
        val rotation: Int,
        val physicalWidth: Int,
        val physicalHeight: Int,
        val logicalWidth: Int,
        val logicalHeight: Int,
        val rotatesWithContent: Boolean,
        val forcedByHint: Boolean,
        val orientationHint: VirtualDisplayGeometry.OrientationHint,
        val snapshot: VirtualDisplaySnapshot,
    )

    private fun ensureHiddenApiExemptions() {
        if (hiddenApiExempted) return
        hiddenApiExempted = true
        runCatching {
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/hardware/display/",
                "Landroid/view/",
            )
        }
    }

    /**
     * 直接读取 DisplayManagerService 的 DisplayInfo（绕过 DisplayListener 在 Android 14+/15+
     * 对虚拟屏旋转事件不可靠以及本地 Display 对象缓存滞后的问题）。
     */
    private fun queryRawDisplayInfo(displayId: Int): RawDisplayInfo? {
        ensureHiddenApiExemptions()
        return runCatching {
            val dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
            val dmg = dmgClass.getMethod("getInstance").invoke(null) ?: return@runCatching null
            val info = runCatching {
                val dm = dmgClass.getDeclaredField("mDm").apply { isAccessible = true }.get(dmg)
                dm?.javaClass?.methods?.firstOrNull {
                    it.name == "getDisplayInfo" &&
                        it.parameterCount == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                }?.invoke(dm, displayId)
            }.getOrNull() ?: runCatching {
                dmgClass.methods.firstOrNull {
                    it.name == "getDisplayInfo" &&
                        it.parameterCount == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                }?.invoke(dmg, displayId)
            }.getOrNull() ?: return@runCatching null
            val cls = info.javaClass
            RawDisplayInfo(
                logicalWidth = cls.getField("logicalWidth").getInt(info),
                logicalHeight = cls.getField("logicalHeight").getInt(info),
                rotation = cls.getField("rotation").getInt(info),
                flags = runCatching { cls.getField("flags").getInt(info) }.getOrDefault(0),
            )
        }.getOrNull()
    }

    private fun resolveDisplayGeometry(
        manager: DisplayManager?,
        displayId: Int,
        physicalWidth: Int,
        physicalHeight: Int,
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint? = null,
    ): VirtualDisplayGeometry.DisplayGeometry {
        val raw = queryRawDisplayInfo(displayId)
        if (raw == null) {
            AndroidAgentLogger.warnThrottled("virtual_display_raw_info_fallback") {
                "Virtual display DisplayInfo reflection unavailable; fallback to public Display API displayId=$displayId"
            }
        }
        val display = runCatching { manager?.getDisplay(displayId) }.getOrNull()
        val publicRotation = runCatching { display?.rotation }.getOrNull()
        val publicFlags = runCatching { display?.flags }.getOrNull()
        val realSize = runCatching {
            val point = Point()
            @Suppress("DEPRECATION")
            display?.getRealSize(point)
            point.x to point.y
        }.getOrNull()
        val reportedWidth = raw?.logicalWidth?.takeIf { it > 0 } ?: realSize?.first?.takeIf { it > 0 }
        val reportedHeight = raw?.logicalHeight?.takeIf { it > 0 } ?: realSize?.second?.takeIf { it > 0 }
        val rawRotation = raw?.rotation
        val rotation = when {
            rawRotation != null && VirtualDisplayGeometry.normalizeRotation(rawRotation) != Surface.ROTATION_0 ->
                rawRotation
            publicRotation != null && VirtualDisplayGeometry.normalizeRotation(publicRotation) != Surface.ROTATION_0 ->
                publicRotation
            rawRotation != null -> rawRotation
            publicRotation != null -> publicRotation
            else -> Surface.ROTATION_0
        }
        val flags = (raw?.flags ?: 0) or (publicFlags ?: 0)
        val hint = targetOrientationHint ?: synchronized(lock) {
            if (sessionState.active != null) activeOrientationHint
            else VirtualDisplayGeometry.OrientationHint.UNKNOWN
        }
        return VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            displayRotation = rotation,
            reportedLogicalWidth = reportedWidth,
            reportedLogicalHeight = reportedHeight,
            displayFlags = flags,
            targetOrientationHint = hint,
        )
    }

    private fun resolveFrameTransformForBitmap(
        bitmap: Bitmap,
        physicalWidth: Int,
        physicalHeight: Int,
        logicalWidth: Int,
        logicalHeight: Int,
        displayRotation: Int,
        rotatesWithContent: Boolean,
        geometryForcedByHint: Boolean = false,
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint = VirtualDisplayGeometry.OrientationHint.UNKNOWN,
    ): VirtualDisplayGeometry.FrameTransform {
        val base = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = bitmap.width,
            bufferHeight = bitmap.height,
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            displayRotation = displayRotation,
            rotatesWithContent = rotatesWithContent,
            targetOrientationHint = targetOrientationHint,
            geometryForcedByHint = geometryForcedByHint,
        )
        if (!base.letterboxed) return base
        val bounds = runCatching { VirtualDisplayGeometry.detectContentBounds(bitmap) }.getOrNull()
        // 强制方向兜底时，如果画面占满整帧，说明系统实际上已经旋转内容但 DisplayInfo 滞后：
        // 按旋转恢复逻辑正向，而不是只截取中间一条内容带。
        if (geometryForcedByHint &&
            targetOrientationHint != VirtualDisplayGeometry.OrientationHint.UNKNOWN &&
            !VirtualDisplayGeometry.orientationMatches(bitmap.width, bitmap.height, logicalWidth, logicalHeight) &&
            bounds != null &&
            bounds.width >= bitmap.width * 0.85f &&
            bounds.height >= bitmap.height * 0.85f
        ) {
            val rotated = VirtualDisplayGeometry.resolveFrameTransform(
                bufferWidth = bitmap.width,
                bufferHeight = bitmap.height,
                physicalWidth = physicalWidth,
                physicalHeight = physicalHeight,
                logicalWidth = logicalWidth,
                logicalHeight = logicalHeight,
                displayRotation = if (displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270) {
                    displayRotation
                } else {
                    Surface.ROTATION_90
                },
                rotatesWithContent = true,
                targetOrientationHint = targetOrientationHint,
                geometryForcedByHint = false,
            )
            if (!rotated.letterboxed && rotated.rotateClockwiseDegrees != 0) return rotated
        }
        val top = runCatching { VirtualDisplayGeometry.detectLetterboxTop(bitmap, base) }.getOrNull()
            ?: base.cropTop
        return base.copy(
            cropTop = top.coerceIn(0, (bitmap.height - base.cropHeight).coerceAtLeast(0)),
        )
    }

    private fun rescheduleGeometryPolling(
        appContext: Context,
        manager: DisplayManager,
        displayId: Int,
        physicalWidth: Int,
        physicalHeight: Int,
        token: VirtualDisplaySessionState.Token,
        rootAvailable: () -> Boolean,
    ) {
        val handler = synchronized(lock) {
            if (!sessionState.isCurrent(token) || sessionState.active?.displayId != displayId) return
            val frameWorker = displayResources?.frameWorker ?: return
            if (!frameWorker.isAlive) return
            Handler(frameWorker.looper)
        }
        scheduleGeometryPolling(
            handler = handler,
            manager = manager,
            displayId = displayId,
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            token = token,
            appContext = appContext,
            rootAvailable = rootAvailable,
        )
    }

    private fun scheduleGeometryPolling(
        handler: Handler,
        manager: DisplayManager,
        displayId: Int,
        physicalWidth: Int,
        physicalHeight: Int,
        token: VirtualDisplaySessionState.Token,
        appContext: Context,
        rootAvailable: () -> Boolean,
    ) {
        val previousHandler: Handler?
        val previousRunnable: Runnable?
        synchronized(lock) {
            previousHandler = geometryPollerHandler
            previousRunnable = geometryPollerRunnable
        }
        if (previousHandler != null && previousRunnable != null) {
            previousHandler.removeCallbacks(previousRunnable)
        }
        val generation = synchronized(lock) { ++geometryPollGeneration }
        val poller = object : Runnable {
            override fun run() {
                val continuePolling = VirtualDisplayGeometryPolling.runIteration(
                    isActive = {
                        synchronized(lock) {
                            sessionState.isCurrent(token) && sessionState.active?.displayId == displayId
                        }
                    },
                    isUsable = { isDisplayUsable(manager, displayId) },
                    onUnusable = { releaseSession(appContext, rootAvailable, token) },
                    refresh = {
                        val now = SystemClock.elapsedRealtime()
                        val hint = synchronized(lock) {
                            lastGeometryPollAtElapsedMs = now
                            activeOrientationHint
                        }
                        updateDisplayRotation(
                            manager = manager,
                            displayId = displayId,
                            physicalWidth = physicalWidth,
                            physicalHeight = physicalHeight,
                            token = token,
                            targetOrientationHint = hint,
                        )
                    },
                    onError = { throwable ->
                        AndroidAgentLogger.warnThrottled("virtual_display_geometry_poll_failed") {
                            "Virtual display geometry poll failed: type=${throwable.safeLogType()}"
                        }
                    },
                )
                if (continuePolling) {
                    val stillOwner = synchronized(lock) {
                        geometryPollGeneration == generation && geometryPollerRunnable === this
                    }
                    if (stillOwner) {
                        handler.postDelayed(this, GEOMETRY_POLL_INTERVAL_MS)
                    }
                }
            }
        }
        synchronized(lock) {
            if (!sessionState.isCurrent(token)) return
            geometryPollerHandler = handler
            geometryPollerRunnable = poller
        }
        handler.postDelayed(poller, GEOMETRY_POLL_INTERVAL_MS)
    }

    /**
     * 帧到达时主动复核 DisplayInfo/rotation：DisplayListener 在部分 Android 14+ ROM 上
     * 不会为虚拟屏旋转派发事件，不能只依赖回调。
     */
    private fun refreshActiveDisplayGeometryIfDue(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val request = synchronized(lock) {
            if (sessionState.active == null) return false
            if (now - lastGeometryPollAtElapsedMs < GEOMETRY_FRAME_REFRESH_INTERVAL_MS) return false
            val manager = activeDisplayManager ?: return false
            val token = activeToken ?: return false
            val displayId = activeDisplayId
            val physicalWidth = activePhysicalWidth
            val physicalHeight = activePhysicalHeight
            if (physicalWidth <= 0 || physicalHeight <= 0) return false
            lastGeometryPollAtElapsedMs = now
            GeometryRefreshRequest(
                manager = manager,
                displayId = displayId,
                physicalWidth = physicalWidth,
                physicalHeight = physicalHeight,
                token = token,
                targetOrientationHint = activeOrientationHint,
            )
        }
        return updateDisplayRotation(
            manager = request.manager,
            displayId = request.displayId,
            physicalWidth = request.physicalWidth,
            physicalHeight = request.physicalHeight,
            token = request.token,
            targetOrientationHint = request.targetOrientationHint,
        )
    }

    /**
     * 逻辑几何变化时刷新快照并丢弃旧方向/旧比例原始帧与预览，等待新方向帧，
     * 避免把旧竖屏或过渡帧按新尺寸拉伸/半幅发布。
     */
    private fun updateDisplayRotation(
        manager: DisplayManager?,
        displayId: Int,
        physicalWidth: Int,
        physicalHeight: Int,
        token: VirtualDisplaySessionState.Token,
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint? = null,
    ): Boolean {
        val hint = targetOrientationHint ?: synchronized(lock) {
            if (sessionState.isCurrent(token)) activeOrientationHint else VirtualDisplayGeometry.OrientationHint.UNKNOWN
        }
        val geometry = resolveDisplayGeometry(manager, displayId, physicalWidth, physicalHeight, hint)
        var changed = false
        synchronized(lock) {
            if (!sessionState.isCurrent(token)) return false
            val current = mutableSnapshots.value
            if (!current.active || current.displayId != displayId) return false
            val geometryChanged = activeDisplayRotation != geometry.rotation ||
                activeLogicalWidth != geometry.logicalWidth ||
                activeLogicalHeight != geometry.logicalHeight ||
                activeRotatesWithContent != geometry.rotatesWithContent ||
                activeGeometryForcedByHint != geometry.forcedByHint
            val hintChanged = activeOrientationHint != hint
            activeDisplayRotation = geometry.rotation
            activeLogicalWidth = geometry.logicalWidth
            activeLogicalHeight = geometry.logicalHeight
            activeRotatesWithContent = geometry.rotatesWithContent
            activeGeometryForcedByHint = geometry.forcedByHint
            activeOrientationHint = hint
            val snapshotGeometryChanged = current.displayRotation != geometry.rotation ||
                current.width != geometry.logicalWidth ||
                current.height != geometry.logicalHeight
            if (!geometryChanged && !snapshotGeometryChanged && !hintChanged) return false
            changed = geometryChanged || snapshotGeometryChanged
            if (changed) {
                latestRawBitmap?.let { if (!it.isRecycled) it.recycle() }
                latestRawBitmap = null
                activeAwaitingStableFrame = true
                activeTransitionStartedAtElapsedMs = SystemClock.elapsedRealtime()
                lastFrameLogSignature = ""
            }
            mutableSnapshots.value = current.copy(
                width = geometry.logicalWidth,
                height = geometry.logicalHeight,
                displayRotation = geometry.rotation,
                frame = if (changed) null else current.frame,
            )
            AndroidAgentLogger.info(
                "Virtual display geometry updated: displayId=$displayId " +
                    "logical=${geometry.logicalWidth}x${geometry.logicalHeight} rotation=${geometry.rotation} " +
                    "rotatesWithContent=${geometry.rotatesWithContent} hint=$hint " +
                    "forcedByHint=${geometry.forcedByHint} raw=${if (changed) "discarded" else "kept"}",
            )
        }
        return changed
    }

    @android.annotation.SuppressLint("WrongConstant")
    private fun tryCreateInProcessVirtualDisplay(
        appContext: Context,
        surface: android.view.Surface,
        width: Int,
        height: Int,
        densityDpi: Int,
    ): VirtualDisplay? = runCatching {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/hardware/display/") }
        val dm = appContext.getSystemService(DisplayManager::class.java) ?: return@runCatching null
        val config = VirtualDisplayConfig.Builder(
            CanvasRoutingPolicy.VIRTUAL_DISPLAY_NAME,
            width,
            height,
            densityDpi,
        )
            .setSurface(surface)
            .setFlags(CanvasRoutingPolicy.TRUSTED_INTERACTIVE_FLAGS)
            .build()
        dm.createVirtualDisplay(config)
    }.getOrNull()

    private data class HandoffMoveOutcome(
        val moved: Boolean,
        val method: String,
        val detail: String,
    )

    private fun moveVirtualTaskToMainDisplay(
        context: Context,
        displayId: Int,
        packageName: String,
        rootAvailable: () -> Boolean,
    ): HandoffMoveOutcome {
        val diagnostics = mutableListOf<String>()

        // 1. 尝试进程内通过 system_server Hook 放行的 getAllRootTaskInfosOnDisplay + moveRootTaskToDisplay 迁移
        try {
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/os/",
                "Landroid/app/ActivityTaskManager",
                "Landroid/app/IActivityTaskManager",
                "Landroid/app/TaskInfo",
            )
        } catch (_: Exception) {
            // 豁免失败不阻断，后续反射调用会返回结构化错误并平滑回退 Root 桥。
        }
        val inProcessResult = VirtualDisplayTaskMover.moveVirtualTaskToMainDisplay(
            atmService = VirtualDisplayTaskMover.resolveActivityTaskManager(),
            virtualDisplayId = displayId,
            expectedPackage = packageName,
            focusAfterMove = false,
        )
        if (inProcessResult.ok) {
            return HandoffMoveOutcome(
                moved = true,
                method = HANDOFF_METHOD_IN_PROCESS,
                detail = "source=${inProcessResult.source} taskId=${inProcessResult.taskId}",
            )
        }
        diagnostics += "in_process=${formatMoveFailure(inProcessResult)}"

        // 2. Root 特权桥调用 moveRootTaskToDisplay
        if (rootAvailable()) {
            val apkPath = context.applicationInfo.sourceDir
            val cmd = "CLASSPATH=${DeviceToolContract.quote(apkPath)} app_process /system/bin " +
                "io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayCommandMain"
            val req = JSONObject()
                .put("action", "move_to_main")
                .put("display_id", displayId)
                .put("package_name", packageName)
                .toString() + "\n"
            val supervisor = ShellProcessSupervisor(rootAvailable = rootAvailable)
            val proc = supervisor.startShellProcess("root", cmd, mergeStderr = true)
            if (proc != null) {
                val bridgeResult = try {
                    proc.outputStream.write(req.toByteArray(Charsets.UTF_8))
                    proc.outputStream.flush()
                    proc.outputStream.close()
                    val out = proc.inputStream.bufferedReader().readText()
                    proc.waitFor(4, TimeUnit.SECONDS)
                    VirtualDisplayTaskMover.parseBridgeResult(out)
                        ?: VirtualDisplayTaskMover.MoveResult(ok = false, code = "BRIDGE_NO_RESULT")
                } catch (throwable: Exception) {
                    VirtualDisplayTaskMover.MoveResult(
                        ok = false,
                        code = "BRIDGE_IO_ERROR",
                        errorType = throwable.safeLogType(),
                    )
                } finally {
                    supervisor.beginClosing()
                    if (proc.isAlive) supervisor.terminateAndReap(proc) else supervisor.reapProcess(proc)
                    supervisor.unregisterProcess(proc)
                }
                if (bridgeResult.ok) {
                    return HandoffMoveOutcome(
                        moved = true,
                        method = HANDOFF_METHOD_ROOT_BRIDGE,
                        detail = "source=${bridgeResult.source} taskId=${bridgeResult.taskId}",
                    )
                }
                diagnostics += "root_bridge=${formatMoveFailure(bridgeResult)}"
            } else {
                diagnostics += "root_bridge=PROCESS_START_FAILED"
            }
        }

        // 3. 兜底：以 SINGLE_TOP + NEW_TASK 在 DEFAULT_DISPLAY 唤起该应用
        if (packageName.isNotBlank()) {
            val fallbackError = runCatching {
                val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    ?: return@runCatching "NO_LAUNCH_INTENT"
                val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
                context.startActivity(intent, options.toBundle())
                null
            }.getOrElse { throwable -> throwable.safeLogType() }
            if (fallbackError == null) {
                return HandoffMoveOutcome(
                    moved = true,
                    method = HANDOFF_METHOD_LAUNCH_FALLBACK,
                    detail = diagnostics.joinToString(";"),
                )
            }
            diagnostics += "fallback=$fallbackError"
        } else {
            diagnostics += "fallback=EMPTY_PACKAGE"
        }
        return HandoffMoveOutcome(
            moved = false,
            method = HANDOFF_METHOD_FAILED,
            detail = diagnostics.joinToString(";"),
        )
    }

    private fun formatMoveFailure(result: VirtualDisplayTaskMover.MoveResult): String =
        if (result.errorType.isNotBlank()) "${result.code}(${result.errorType})" else result.code

    private const val HANDOFF_ANIMATION_MS = 280L
    private const val HANDOFF_FALLBACK_SETTLE_MS = 260L
    private const val GEOMETRY_POLL_INTERVAL_MS = 150L
    private const val GEOMETRY_FRAME_REFRESH_INTERVAL_MS = 80L
    private const val TRANSITION_BLACK_GRACE_MS = 350L
    private const val HANDOFF_METHOD_IN_PROCESS = "in_process"
    private const val HANDOFF_METHOD_ROOT_BRIDGE = "root_bridge"
    private const val HANDOFF_METHOD_LAUNCH_FALLBACK = "launch_fallback"
    private const val HANDOFF_METHOD_FAILED = "failed"

    private fun mutePackageAudioFocusIfPossible(
        context: Context,
        packageName: String,
        rootAvailable: () -> Boolean,
    ) {
        if (!rootAvailable() || !DeviceToolContract.validPackageName(packageName)) return
        val added = synchronized(lock) { mutedPackages.add(packageName) }
        if (!added) return
        val userId = DeviceToolContract.appUserId(context)
        thread(name = "eta-vd-audio-shield", isDaemon = true) {
            val exec = BoundedRootCommandExecutor(AndroidAgentLogger, rootAvailable = rootAvailable)
            try {
                exec.execute(
                    "cmd appops set --user $userId ${DeviceToolContract.quote(packageName)} TAKE_AUDIO_FOCUS ignore",
                    timeoutMillis = 3_000L,
                )
            } catch (_: Throwable) {
                // 忽略部分 ROM appops 差异
            } finally {
                exec.close()
            }
        }
    }

    private fun restoreMutedPackages(
        context: Context,
        rootAvailable: () -> Boolean,
    ) {
        val toRestore = synchronized(lock) {
            val copy = mutedPackages.toList()
            mutedPackages.clear()
            copy
        }
        if (toRestore.isEmpty() || !rootAvailable()) return
        val userId = DeviceToolContract.appUserId(context)
        thread(name = "eta-vd-audio-restore", isDaemon = true) {
            val exec = BoundedRootCommandExecutor(AndroidAgentLogger, rootAvailable = rootAvailable)
            try {
                for (pkg in toRestore) {
                    if (!DeviceToolContract.validPackageName(pkg)) continue
                    exec.execute(
                        "cmd appops set --user $userId ${DeviceToolContract.quote(pkg)} TAKE_AUDIO_FOCUS allow",
                        timeoutMillis = 3_000L,
                    )
                }
            } catch (_: Throwable) {
            } finally {
                exec.close()
            }
        }
    }

    private fun resolvePhysicalDisplayMetrics(context: Context): Triple<Int, Int, Int> {
        val dm = context.resources.displayMetrics
        var width = dm.widthPixels.coerceAtLeast(720)
        var height = dm.heightPixels.coerceAtLeast(1280)
        val density = dm.densityDpi.coerceIn(160, 640)
        runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val display = wm?.defaultDisplay
            // 优先取显示模式自然宽高，避免主屏当前横屏/旋转时把虚拟屏基线误判为横屏。
            val mode = display?.mode
            val modeWidth = mode?.physicalWidth ?: 0
            val modeHeight = mode?.physicalHeight ?: 0
            if (modeWidth > 0 && modeHeight > 0) {
                width = modeWidth
                height = modeHeight
                return@runCatching
            }
            val point = Point()
            @Suppress("DEPRECATION")
            display?.getRealSize(point)
            if (point.x > 0 && point.y > 0) {
                val rotationSwapped = display?.rotation == Surface.ROTATION_90 ||
                    display?.rotation == Surface.ROTATION_270
                if (rotationSwapped && point.x > point.y) {
                    width = point.y
                    height = point.x
                } else {
                    width = point.x
                    height = point.y
                }
            }
        }
        return Triple(width, height, density)
    }
}
