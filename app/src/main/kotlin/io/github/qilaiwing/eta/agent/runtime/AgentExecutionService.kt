package io.github.qilaiwing.eta.agent.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayStatus
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayFluidCloudFallbackState
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayPresentationMode
import io.github.qilaiwing.eta.config.Prefs
import io.github.qilaiwing.eta.core.AndroidAgentLogger
import io.github.qilaiwing.eta.core.safeLogType
import io.github.qilaiwing.eta.ui.MainActivity
import io.github.qilaiwing.eta.ui.VirtualDisplayStageEntryActivity
import java.util.concurrent.atomic.AtomicLong

/** 只在用户任务存活期间持有前台执行生命周期；进程被系统停止后不重放任务。 */
internal class AgentExecutionService : Service() {
    private val stopQueue = ExecutionStopQueue { failure ->
        AndroidAgentLogger.warn("Execution task stop failed: type=${failure.safeLogType()}")
    }
    private val owner = ownerSequence.incrementAndGet()
    private var foregroundActive = false
    private var lastStartId = 0
    private var lastBuiltContentKind: ExecutionNotificationContent.Kind? = null
    private var ignoreDeleteUntilElapsedMs = 0L
    @Volatile private var startRejected = false

    /**
     * 系统「锁屏显示敏感内容」默认允许，VISIBILITY_PRIVATE 只在用户主动关闭时才生效；
     * 后台命令通知的正文可能包含敏感命令，因此在息屏或锁定期间主动改发脱敏内容。
     * 息屏时键盘锁可能延迟上锁，故 SCREEN_OFF 即视为锁定，直到 USER_PRESENT 或亮屏且未上锁。
     */
    private var lockScreenRedacted = false
    private val lockStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> updateLockScreenRedaction(true)
                Intent.ACTION_USER_PRESENT -> updateLockScreenRedaction(false)
                Intent.ACTION_SCREEN_ON -> updateLockScreenRedaction(isKeyguardLocked())
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        leases.attachOwner(owner)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                EXECUTION_NOTIFICATION_CHANNEL,
                getString(R.string.execution_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        lockScreenRedacted = !getSystemService(PowerManager::class.java).isInteractive || isKeyguardLocked()
        ContextCompat.registerReceiver(
            this,
            lockStateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ensureForeground()
    }

    private fun isKeyguardLocked(): Boolean = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun updateLockScreenRedaction(redacted: Boolean) {
        if (lockScreenRedacted == redacted) return
        lockScreenRedacted = redacted
        if (foregroundActive) refreshNotification()
    }

    private fun ensureForeground() {
        if (foregroundActive || startRejected) return
        leases.attachOwner(owner)
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            foregroundActive = true
        } catch (failure: RuntimeException) {
            startRejected = true
            AndroidAgentLogger.warn("Execution service foreground failed: type=${failure.safeLogType()}")
            stopTasks(startFailed = true)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_STOP -> stopTasks()
            ACTION_NOTIFICATION_DISMISSED -> handleNotificationDismissedByUser()
            else -> {
                ensureForeground()
                refreshNotification()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * 用户主动清除/移除流体云通知时，不再立即重发提升通知；标记本次虚拟屏会话回退悬浮窗，
     * 由 Runtime 切换浮窗并降级通知。正常完成/stopForeground 移除由 [ignoreDeleteUntilElapsedMs] 忽略。
     */
    private fun handleNotificationDismissedByUser() {
        if (!foregroundActive) return
        if (SystemClock.elapsedRealtime() <= ignoreDeleteUntilElapsedMs) return
        if (lastBuiltContentKind != ExecutionNotificationContent.Kind.VIRTUAL_DISPLAY) return
        val snapshot = VirtualDisplayController.snapshots.value
        if (!snapshot.active) return
        if (Prefs.virtualDisplayPresentationMode() != VirtualDisplayPresentationMode.FLUID_CLOUD) return
        VirtualDisplayFluidCloudFallbackState.markDismissed(snapshot.displayId)
        lastBuiltContentKind = null
        AndroidAgentLogger.info(
            "Execution fluid cloud dismissed by user; falling back to overlay displayId=${snapshot.displayId}",
        )
        AgentRuntimeService.onVirtualDisplayFluidCloudDismissed()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (instance === this) instance = null
        foregroundActive = false
        ignoreDeleteUntilElapsedMs = SystemClock.elapsedRealtime() + 1_000L
        unregisterReceiver(lockStateReceiver)
        // 销毁时同样收回本服务拥有的任务。回收在独立有界工作线程上完成，不阻塞 Main。
        stopQueue.close(leases.drainOwner(owner))
        super.onDestroy()
    }

    private fun stopTasks(startFailed: Boolean = false) {
        val callbacks = leases.drain(startFailed)
        stopQueue.submit(callbacks) {
            mainHandler.post { if (instance === this) refreshNotification() }
        }
    }

    private fun notificationsEnabled(): Boolean =
        getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    private fun hasPendingFormNotification(): Boolean =
        pendingUserForms.isNotEmpty() && notificationsEnabled()

    private fun refreshNotification() {
        val hasForegroundWork = leases.count() > 0 || activeRunCount > 0 || runStatus != null ||
            hasPendingFormNotification() || virtualDisplayNotice?.active == true
        if (!hasForegroundWork) {
            leases.closeOwnerIfIdle(owner)
            foregroundActive = false
            lastBuiltContentKind = null
            ignoreDeleteUntilElapsedMs = SystemClock.elapsedRealtime() + 1_000L
            stopForeground(STOP_FOREGROUND_REMOVE)
            // 显式取消同 ID 通知，避免部分 ROM 在 stopForeground 后仍残留流体云/通知栏卡片。
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            // acquire 可能在其他线程发起 startForegroundService：按 startId 停止，有新启动时保留服务并由其 onStartCommand 重新进入前台
            stopSelf(lastStartId)
        } else {
            if (!foregroundActive) ensureForeground()
            if (foregroundActive) {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
            }
        }
    }

    private fun notification(): Notification {
        val status = runStatus
        val taskCount = if (activeRunCount > 0) activeRunCount else leases.count()
        val content = ExecutionNotificationContent.of(
            resources,
            status,
            taskCount,
            currentTaskTitle,
            backgroundCommandLabels,
            pendingUserForms.firstOrNull(),
            virtualDisplayNotice,
        )
        lastBuiltContentKind = content.kind
        val pendingForm = pendingUserForms.firstOrNull()
            ?.takeIf { content.kind == ExecutionNotificationContent.Kind.AWAITING_USER_FORM }
        val conversationIdSnapshot = pendingForm?.conversationId ?: currentConversationId
        val archivedSourceSnapshot = currentArchivedSource
        val archivedKeySnapshot = currentArchivedKey

        val openIntent = if (content.kind == ExecutionNotificationContent.Kind.VIRTUAL_DISPLAY) {
            Intent(this, VirtualDisplayStageEntryActivity::class.java)
                .setAction(VirtualDisplayStageEntryActivity.ACTION_OPEN_VIRTUAL_DISPLAY_STAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply {
                    conversationIdSnapshot.takeIf(String::isNotBlank)?.let {
                        putExtra(MainActivity.EXTRA_CONVERSATION_ID, it)
                    }
                }
        } else {
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply {
                    when {
                        conversationIdSnapshot.isNotBlank() -> {
                            action = MainActivity.ACTION_OPEN_CONVERSATION_ID
                            putExtra(MainActivity.EXTRA_CONVERSATION_ID, conversationIdSnapshot)
                            pendingForm?.let { putExtra(MainActivity.EXTRA_USER_FORM_REQUEST_ID, it.requestId) }
                        }
                        archivedSourceSnapshot.isNotBlank() && archivedKeySnapshot.isNotBlank() -> {
                            action = MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION
                            putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, archivedSourceSnapshot)
                            putExtra(MainActivity.EXTRA_CONVERSATION_KEY, archivedKeySnapshot)
                        }
                    }
                }
        }
        val open = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, AgentExecutionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val delete = PendingIntent.getService(
            this, 3, Intent(this, AgentExecutionService::class.java).setAction(ACTION_NOTIFICATION_DISMISSED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val tap = if (content.kind == ExecutionNotificationContent.Kind.BACKGROUND_COMMANDS) {
            PendingIntent.getActivity(
                this, 2,
                Intent(this, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_OPEN_TERMINAL)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            open
        }
        val builder = NotificationCompat.Builder(this, EXECUTION_NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND_COLOR)
            .setContentTitle(if (lockScreenRedacted) content.publicTitle else content.title)
            .setContentText(if (lockScreenRedacted) content.publicText else content.text)
            .setContentIntent(tap)
            .setDeleteIntent(delete)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

        val publicBuilder = NotificationCompat.Builder(this, EXECUTION_NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND_COLOR)
            .setContentTitle(content.publicTitle)
            .setContentText(content.publicText)
            .setDeleteIntent(delete)
            .setOngoing(true)

        when (content.kind) {
            // Live Update 卡片保持极简（模型名 + 当前动作/虚拟屏状态），不启用 Chronometer（ColorOS 开启后会用计时器独占正文槽位并忽略 contentText），
            // 也不放操作按钮，点按卡片直达对话或流体云临时舞台，仅在离散状态变化时刷新。
            ExecutionNotificationContent.Kind.AGENT_RUN,
            ExecutionNotificationContent.Kind.AWAITING_USER_FORM,
            ExecutionNotificationContent.Kind.VIRTUAL_DISPLAY,
            -> {
                builder.setShowWhen(false)
                publicBuilder.setShowWhen(false)
            }
            ExecutionNotificationContent.Kind.BACKGROUND_COMMANDS -> builder
                .addAction(0, getString(R.string.execution_action_open), tap)
                .addAction(0, getString(R.string.execution_action_stop), stop)
            ExecutionNotificationContent.Kind.TASKS -> builder.addAction(0, getString(R.string.execution_stop), stop)
        }

        // Agent run、等待填写表单与流体云虚拟屏状态申请提升为 Live Update / 流体云；
        // 等待表单优先级独立，不因运行结果卡片短暂压制而漏掉用户需要处理的提示。不设置 Style：标准模板满足提升条件。
        // 同一 NOTIFICATION_ID 降级后恢复提升时，每次均由完整 Builder 重新补齐标题/正文/胶囊与
        // requestPromotedOngoing，不保留降级态字段；部分 ROM（如 ColorOS）对同 ID 再次提升的
        // 刷新行为仍需真机验证，不能用更换通知 ID 规避以免残留重复通知。
        val chipText = content.chipText
        val allowPromotion = content.kind == ExecutionNotificationContent.Kind.AWAITING_USER_FORM ||
            content.kind == ExecutionNotificationContent.Kind.VIRTUAL_DISPLAY ||
            !suppressLiveUpdate
        if (chipText != null && allowPromotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            builder.setShortCriticalText(chipText).setRequestPromotedOngoing(true)
        }
        return builder.setPublicVersion(publicBuilder.build()).build()
    }

    companion object {
        internal const val ACTION_NOTIFICATION_DISMISSED = "io.github.qilaiwing.eta.action.EXECUTION_NOTIFICATION_DISMISSED"
        private const val NOTIFICATION_ID = 1107
        private const val ACTION_STOP = "io.github.qilaiwing.eta.action.STOP_USER_EXECUTION"
        private const val BRAND_COLOR = 0xFF4285F4.toInt()
        private val leases = ExecutionLeaseRegistry()
        private val ownerSequence = AtomicLong()
        private val mainHandler = Handler(Looper.getMainLooper())
        @Volatile private var instance: AgentExecutionService? = null
        private var runStatus: AgentOverlayStatus? = null
        private var activeRunCount = 0
        private var currentConversationId: String = ""
        private var currentArchivedSource: String = ""
        private var currentArchivedKey: String = ""
        private var currentTaskTitle: String = ""
        private var backgroundCommandLabels: List<String> = emptyList()
        private var suppressLiveUpdate: Boolean = false
        private var virtualDisplayNotice: VirtualDisplayNotice? = null
        private var publishedSignature: String? = null
        private var pendingUserForms: List<PendingUserFormNotice> = emptyList()

        internal fun pendingUserFormsForTest(): List<PendingUserFormNotice> = pendingUserForms

        internal fun virtualDisplayNoticeForTest(): VirtualDisplayNotice? = virtualDisplayNotice

        internal fun resetPresentationStateForTest() {
            virtualDisplayNotice = null
            publishedSignature = null
        }

        /**
         * 同步等待填写的候选表单列表（UI 按“当前选中会话优先，其余按最近更新”排序）。
         * - 运行中先登记但不抢运行通知，待 run 结束/租约释放后同一实时通知自然切换为“等待填写”；
         * - 列表为空时及时清除通知/停止无其他工作的前台服务；
         * - 通知权限关闭或系统拒绝启动前台服务时静默降级，不崩溃。
         */
        fun updatePendingUserForms(context: Context, forms: List<PendingUserFormNotice>) {
            val normalized = forms.asSequence()
                .filter { it.conversationId.isNotBlank() && it.requestId.isNotBlank() && it.questionCount > 0 }
                .distinctBy { it.conversationId }
                .toList()
            val appContext = context.applicationContext
            mainHandler.post {
                val changed = normalized != pendingUserForms
                if (changed) {
                    pendingUserForms = normalized
                    publishedSignature = null
                }
                val notificationsEnabled = runCatching {
                    appContext.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
                }.getOrDefault(false)
                val current = instance
                if (normalized.isEmpty() || !notificationsEnabled) {
                    // 列表清空或通知权限/总开关关闭时立刻撤下待填表通知；若还有其他前台工作则退回对应状态。
                    current?.takeIf { it.foregroundActive }?.refreshNotification()
                    return@post
                }
                if (current?.foregroundActive == true) {
                    current.refreshNotification()
                } else if (runStatus == null && activeRunCount == 0 && leases.count() == 0) {
                    try {
                        appContext.startForegroundService(Intent(appContext, AgentExecutionService::class.java))
                    } catch (failure: RuntimeException) {
                        AndroidAgentLogger.warn("Pending form service start failed: type=${failure.safeLogType()}")
                    }
                }
            }
        }

        /**
         * Agent run 的当前状态，供通知与状态栏胶囊展示；null 表示没有 Agent run 在跑。
         * 只在离散展示字段变化时刷新通知，避免流式事件把通知更新频率推到系统限流。
         */
        fun updateRunStatus(
            context: Context,
            status: AgentOverlayStatus?,
            activeRunCount: Int,
            conversationId: String = "",
            archivedSource: String = "",
            archivedKey: String = "",
            taskTitle: String = "",
            suppressLiveUpdate: Boolean = false,
            virtualDisplay: VirtualDisplayNotice? = null,
        ) {
            mainHandler.post {
                runStatus = status
                this.activeRunCount = activeRunCount
                currentConversationId = conversationId
                currentArchivedSource = archivedSource
                currentArchivedKey = archivedKey
                currentTaskTitle = taskTitle
                this.suppressLiveUpdate = suppressLiveUpdate
                virtualDisplayNotice = virtualDisplay
                val count = if (activeRunCount > 0) activeRunCount else leases.count()
                val pendingForm = pendingUserForms.firstOrNull()
                val content = ExecutionNotificationContent.of(
                    context.resources,
                    status,
                    count,
                    taskTitle,
                    backgroundCommandLabels,
                    pendingForm,
                    virtualDisplay,
                )
                val pendingFormSignature = pendingForm?.let {
                    "${it.conversationId}|${it.requestId}|${it.title}|${it.questionCount}"
                }.orEmpty()
                val signature = listOf(
                    content,
                    conversationId,
                    archivedSource,
                    archivedKey,
                    suppressLiveUpdate,
                    pendingFormSignature,
                    virtualDisplay?.signature().orEmpty(),
                ).joinToString("|")
                if (signature == publishedSignature) return@post
                publishedSignature = signature
                val current = instance
                if (current?.foregroundActive == true) {
                    current.refreshNotification()
                } else if (virtualDisplay?.active == true) {
                    val notificationsEnabled = runCatching {
                        context.applicationContext.getSystemService(NotificationManager::class.java)
                            ?.areNotificationsEnabled() == true
                    }.getOrDefault(false)
                    if (notificationsEnabled) {
                        try {
                            context.applicationContext.startForegroundService(
                                Intent(context.applicationContext, AgentExecutionService::class.java),
                            )
                        } catch (failure: RuntimeException) {
                            AndroidAgentLogger.warn(
                                "Virtual display execution service start failed: type=${failure.safeLogType()}",
                            )
                        }
                    }
                }
            }
        }

        /** 后台命令的说明（无说明时为命令本身），按启动时间倒序；仅在没有 Agent run 时展示。 */
        fun updateBackgroundCommands(labels: List<String>) {
            mainHandler.post {
                if (labels == backgroundCommandLabels) return@post
                backgroundCommandLabels = labels
                instance?.takeIf { it.foregroundActive }?.refreshNotification()
            }
        }

        /** 必须从有效的用户入口取得引用，再创建会话或子进程；失败时调用方不启动任务。 */
        fun acquire(
            context: Context,
            id: String,
            allowBoundFallback: Boolean = false,
            onStop: () -> Unit,
        ): Boolean {
            if (instance?.startRejected == true) return false
            if (!leases.acquire(id, allowBoundFallback, onStop)) return true
            return try {
                context.applicationContext.startForegroundService(Intent(context, AgentExecutionService::class.java))
                true
            } catch (failure: RuntimeException) {
                leases.release(id)
                AndroidAgentLogger.warn("Execution service start rejected: type=${failure.safeLogType()}")
                false
            }
        }

        fun release(id: String) {
            leases.release(id)
            mainHandler.post { instance?.refreshNotification() }
        }
    }
}
