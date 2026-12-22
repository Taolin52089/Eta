package io.github.qilaiwing.eta.ui.components.chat.dock.tasks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * 底栏「任务」图标使用的实时进度来源。
 *
 * 语义与 `ChatDockBar(taskProgress = ...)` 一致：`null` 空闲、负数表示运行中但进度未知。
 * 目前没有可确定的完成度来源，运行中一律返回负值让底栏画动态圈；`0..1` 保留给未来的真实进度。
 *
 * 该组合函数在底栏每次出现时确保 [TasksDockCenter] 已启动；状态由 Room 流、执行器登记、
 * Runtime 轮询和后台命令记录文件共同驱动，面板关闭后仍会更新。
 */
@Composable
internal fun rememberTasksDockProgress(): Float? {
    val context = LocalContext.current
    LaunchedEffect(context) { TasksDockCenter.ensureStarted(context) }
    val badge by TasksDockCenter.badge.collectAsStateWithLifecycle()
    return badge.progress
}
