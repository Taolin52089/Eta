package io.github.qilaiwing.eta.ui.screens.terminal

import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.etaSurface

import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import androidx.compose.ui.graphics.vector.ImageVector

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.terminal.LinuxDistribution
import io.github.qilaiwing.eta.agent.terminal.linux.LinuxEnvironmentPaths
import io.github.qilaiwing.eta.agent.terminal.linux.LinuxFileExplorer
import io.github.qilaiwing.eta.agent.terminal.ShellProcessSupervisor
import io.github.qilaiwing.eta.ui.components.EtaMonospace
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.PreferenceGroupItem
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun LinuxFilesScreen(
    context: Context,
    distribution: String,
    onBack: () -> Unit,
) {
    val appContext = context.applicationContext
    val linuxDistribution = remember(distribution) {
        LinuxDistribution.entries.firstOrNull { it.wireName == distribution }
    }
    val rootfsDir = remember(linuxDistribution) {
        linuxDistribution?.let { LinuxEnvironmentPaths.rootfsDir(appContext, it) }
    }
    val installed = rootfsDir != null && LinuxEnvironmentPaths.rootfsReady(rootfsDir.absolutePath)

    val shellSupervisor = remember { ShellProcessSupervisor() }
    DisposableEffect(Unit) {
        onDispose { shellSupervisor.beginClosing() }
    }

    var currentPath by remember { mutableStateOf("/") }
    var entries by remember { mutableStateOf<List<LinuxFileExplorer.Entry>?>(null) }
    var listError by remember { mutableStateOf<Int?>(null) }
    var openFilePath by remember { mutableStateOf<String?>(null) }
    var fileResult by remember { mutableStateOf<LinuxFileExplorer.ReadResult?>(null) }

    LaunchedEffect(currentPath, linuxDistribution) {
        val dir = rootfsDir ?: return@LaunchedEffect
        if (!installed) return@LaunchedEffect
        entries = null
        listError = null
        val result = withContext(Dispatchers.IO) {
            LinuxFileExplorer.list(shellSupervisor, dir, currentPath)
        }
        when (result) {
            is LinuxFileExplorer.ListResult.Success -> entries = result.entries
            LinuxFileExplorer.ListResult.NotDirectory ->
                listError = R.string.linux_files_error_not_directory
            LinuxFileExplorer.ListResult.Unreadable,
            LinuxFileExplorer.ListResult.CommandFailed,
            LinuxFileExplorer.ListResult.NotInstalled ->
                listError = R.string.linux_files_error_unreadable
        }
    }

    LaunchedEffect(openFilePath) {
        val path = openFilePath ?: return@LaunchedEffect
        val dir = rootfsDir ?: return@LaunchedEffect
        fileResult = null
        fileResult = withContext(Dispatchers.IO) {
            LinuxFileExplorer.readText(shellSupervisor, dir, path)
        }
    }

    fun closeFile() {
        openFilePath = null
        fileResult = null
    }

    val viewerBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = viewerBackState,
        isBackEnabled = openFilePath != null,
        onBackCompleted = { closeFile() },
    )

    ScaffoldPage(
        title = stringResource(R.string.linux_files_title),
        onBack = { if (openFilePath != null) closeFile() else onBack() },
    ) {
        when {
            linuxDistribution == null -> {
                item(key = "invalid-distribution") {
                    StateMessage(stringResource(R.string.linux_files_invalid_distribution), EtaIcons.Error2)
                }
            }
            !installed -> {
                item(key = "not-installed") {
                    StateMessage(stringResource(R.string.linux_files_not_installed), EtaIcons.Computer)
                }
            }
            openFilePath != null -> {
                item(key = "viewer-path") {
                    PathBar(openFilePath.orEmpty())
                }
                when (val result = fileResult) {
                    is LinuxFileExplorer.ReadResult.Text -> {
                        if (result.truncated) {
                            item(key = "viewer-truncated") {
                                HintText(stringResource(R.string.linux_files_truncated_hint))
                            }
                        }
                        item(key = "viewer-content") {
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = 12.dp)
                                    .fillMaxWidth()
                                    .etaSurface(color = EtaTheme.colors.surfaceContainer, cornerRadius = 16.dp)
                                    .padding(16.dp),
                            ) {
                                SelectionContainer {
                                    EtaText(
                                        text = result.content,
                                        style = EtaTheme.textStyles.footnote1
                                            .copy(fontFamily = EtaMonospace),
                                    )
                                }
                            }
                        }
                    }
                    LinuxFileExplorer.ReadResult.Binary -> {
                        item(key = "viewer-binary") {
                            StateMessage(stringResource(R.string.linux_files_binary_hint), EtaIcons.File)
                        }
                    }
                    LinuxFileExplorer.ReadResult.NotFile -> {
                        item(key = "viewer-not-file") {
                            StateMessage(stringResource(R.string.linux_files_error_not_file), EtaIcons.Error2)
                        }
                    }
                    LinuxFileExplorer.ReadResult.Unreadable,
                    LinuxFileExplorer.ReadResult.CommandFailed,
                    LinuxFileExplorer.ReadResult.NotInstalled -> {
                        item(key = "viewer-error") {
                            StateMessage(stringResource(R.string.linux_files_error_unreadable), EtaIcons.Error2)
                        }
                    }
                    null -> item(key = "viewer-loading") { LoadingRow() }
                }
            }
            else -> {
                item(key = "path-bar") {
                    PathBar(currentPath)
                }
                val currentEntries = entries
                val hasParent = currentPath != "/"
                if (hasParent) {
                    item(key = "..") {
                        FileRow(
                            name = "../",
                            isDir = true,
                            summary = null,
                            isFirst = true,
                            isLast = currentEntries.isNullOrEmpty() || listError != null,
                            onClick = {
                                currentPath = currentPath.trimEnd('/')
                                    .substringBeforeLast('/')
                                    .ifBlank { "/" }
                            },
                        )
                    }
                }
                when {
                    listError != null -> {
                        item(key = "list-error") {
                            StateMessage(stringResource(listError ?: R.string.linux_files_error_unreadable), EtaIcons.Error2)
                        }
                    }
                    currentEntries == null -> {
                        item(key = "list-loading") { LoadingRow() }
                    }
                    currentEntries.isEmpty() -> {
                        item(key = "list-empty") {
                            StateMessage(stringResource(R.string.linux_files_empty), EtaIcons.Folder)
                        }
                    }
                    else -> {
                        itemsIndexed(currentEntries, key = { _, entry -> entry.name }) { index, entry ->
                            FileRow(
                                name = entry.name,
                                isDir = entry.isDir,
                                isFirst = index == 0 && !hasParent,
                                isLast = index == currentEntries.lastIndex,
                                summary = if (entry.isDir) {
                                    null
                                } else {
                                    Formatter.formatShortFileSize(appContext, entry.sizeBytes)
                                },
                                onClick = {
                                    val target = currentPath.trimEnd('/') + "/" + entry.name
                                    if (entry.isDir) {
                                        currentPath = target
                                    } else {
                                        openFilePath = target
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PathBar(path: String) {
    EtaText(
        text = path,
        style = EtaTheme.textStyles.body2.copy(fontFamily = EtaMonospace),
        color = EtaTheme.colors.onSurfaceVariantSummary,
        modifier = Modifier
            .padding(horizontal = 28.dp)
            .padding(top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun StateMessage(message: String, icon: ImageVector) {
    ListEmptyState(title = message, imageVector = icon)
}

@Composable
private fun LoadingRow() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        EtaLoadingIndicator(size = 24.dp)
    }
}

@Composable
private fun HintText(message: String) {
    EtaText(
        text = message,
        style = EtaTheme.textStyles.footnote1,
        color = EtaTheme.colors.onSurfaceVariantSummary,
        modifier = Modifier
            .padding(horizontal = 28.dp)
            .padding(bottom = 8.dp),
    )
}

@Composable
private fun FileRow(
    name: String,
    isDir: Boolean,
    summary: String?,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val icon = if (isDir) EtaIcons.Folder else EtaIcons.File
    PreferenceGroupItem(isFirst = isFirst, isLast = isLast) {
        EtaNavItem(
            title = name,
            summary = summary,
            icon = icon,
            onClick = onClick,
        )
    }
}
