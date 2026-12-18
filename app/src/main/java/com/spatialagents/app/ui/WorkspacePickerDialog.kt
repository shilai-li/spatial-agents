package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.layout.offset
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.RemoteFolderEntry
import com.spatialagents.app.backend.RemoteFolderListing
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.SpatialWindowSpacing

/**
 * PICO OS 6.3 Cloud Crystal Day Theme folder browser modal for adding a workspace from the
 * connected Linux host (or simulated home folders in Demo Mode).
 *
 * Lifted forward `+48.dp` in Z (`SpatialWindowSpacing.MODAL_LIFT_Z_DP`) while the Hub occludes its
 * embedded 3D orbit so 3D entities never poke through the dialog.
 */
@Composable
fun WorkspacePickerDialog(
    backend: AgentBackend,
    isDemoMode: Boolean,
    onSelectWorkspace: (path: String, homePath: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = currentAppLanguage()
    var currentPath by remember { mutableStateOf<String?>(null) }
    var includeHidden by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var listing by remember { mutableStateOf<RemoteFolderListing?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var manualPath by remember { mutableStateOf("") }

    LaunchedEffect(backend, currentPath, includeHidden, reloadNonce) {
        loading = true
        errorMessage = null
        val result = backend.listFolders(path = currentPath, includeHidden = includeHidden)
        result.onSuccess { fetched ->
            listing = fetched
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: tr(lang, "Unable to list folders", "无法列出文件夹")
        }
        loading = false
    }

    val fieldColors = SpatialPalette.textFieldColors()
    val displayPath = remember(listing, currentPath) {
        val cur = listing?.currentPath ?: currentPath ?: "~"
        val home = listing?.homePath?.takeIf { it.isNotEmpty() && it != "~" }
        when {
            home != null && cur == home -> "~"
            home != null && cur.startsWith("$home/") -> "~/" + cur.removePrefix("$home/")
            else -> cur
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .offset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
                .width(580.dp)
                .heightIn(max = 580.dp)
                .crystalSurface(
                    cornerRadius = 24.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.2.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr(lang, "Add Workspace", "添加工作空间"),
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isDemoMode) {
                            tr(lang, "Choose a simulated folder (Demo Mode)", "选择模拟文件夹（演示模式）")
                        } else {
                            tr(lang, "Choose a remote folder over SSH", "通过 SSH 选择远程主机文件夹")
                        },
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                CrystalEyeButton(
                    label = tr(lang, "Close", "关闭"),
                    contentColor = SpatialPalette.StatusError,
                    fontSize = 13.sp,
                    onClick = onDismiss,
                    hoverKey = "ws_picker_close",
                )
            }

            // Path & Navigation Bar (eye-focus-only controls)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .crystalSurface(
                        cornerRadius = 16.dp,
                        fill = SpatialPalette.CardBg,
                        borderWidth = 0.75.dp,
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayPath,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val activeListing = listing
                    if (activeListing != null && activeListing.currentPath != activeListing.homePath) {
                        CrystalEyeButton(
                            label = tr(lang, "Home", "主目录"),
                            contentColor = SpatialPalette.TextPrimary,
                            fontSize = 11.5.sp,
                            height = 28.dp,
                            horizontalPadding = 8.dp,
                            onClick = { currentPath = null },
                            hoverKey = "ws_picker_home",
                        )
                    }
                    val parent = activeListing?.parentPath
                    if (parent != null) {
                        CrystalEyeButton(
                            label = tr(lang, "↑ Up", "↑ 上级"),
                            contentColor = SpatialPalette.TextPrimary,
                            fontSize = 11.5.sp,
                            height = 28.dp,
                            horizontalPadding = 8.dp,
                            onClick = { currentPath = parent },
                            hoverKey = "ws_picker_up",
                        )
                    }
                    CrystalEyeButton(
                        label = tr(lang, "Hidden", "隐藏项"),
                        active = includeHidden,
                        fontSize = 11.5.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = { includeHidden = !includeHidden },
                        hoverKey = "ws_picker_hidden",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Refresh", "刷新"),
                        contentColor = SpatialPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = { reloadNonce++ },
                        hoverKey = "ws_picker_refresh",
                    )
                }
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            // Scrollable Folder List
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 310.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when {
                    loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr(lang, "Loading folders…", "正在加载文件夹…"),
                                color = SpatialPalette.TextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }

                    errorMessage != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = errorMessage ?: tr(lang, "Unable to list folders", "无法列出文件夹"),
                                color = SpatialPalette.StatusError,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            CrystalEyeButton(
                                label = tr(lang, "Retry", "重试"),
                                contentColor = SpatialPalette.Accent,
                                fontSize = 12.5.sp,
                                onClick = { reloadNonce++ },
                                hoverKey = "ws_picker_retry",
                            )
                        }
                    }

                    listing?.folders.isNullOrEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr(
                                    lang,
                                    "No subfolders here — tap Use This Folder below.",
                                    "当前目录无子文件夹 — 点击下方“使用此文件夹”。",
                                ),
                                color = SpatialPalette.TextSecondary,
                                fontSize = 12.5.sp,
                            )
                        }
                    }

                    else -> {
                        val activeListing = listing!!
                        for (entry in activeListing.folders) {
                            WorkspaceFolderRow(
                                entry = entry,
                                onOpenFolder = { currentPath = entry.fullPath },
                                onSelectFolder = {
                                    onSelectWorkspace(entry.fullPath, activeListing.homePath)
                                },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            // Footer: Manual Path + Use This Folder
            val candidatePath = manualPath.trim().ifEmpty { listing?.currentPath.orEmpty() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = manualPath,
                    onValueChange = { manualPath = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = tr(
                                lang,
                                "Or type a path (e.g. ~/Projects/my-app)",
                                "或手动输入路径（如 ~/Projects/my-app）",
                            ),
                            color = SpatialPalette.TextMuted,
                            fontSize = 12.sp,
                        )
                    },
                    singleLine = true,
                    colors = fieldColors,
                )
                CrystalEyeButton(
                    label = tr(lang, "Use This Folder", "使用此文件夹"),
                    contentColor = SpatialPalette.Accent,
                    enabled = TeamOrbitHelper.normalizePath(candidatePath).isNotEmpty(),
                    fontSize = 12.5.sp,
                    height = 36.dp,
                    horizontalPadding = 12.dp,
                    onClick = {
                        val chosen = TeamOrbitHelper.normalizePath(candidatePath)
                        if (chosen.isNotEmpty()) {
                            onSelectWorkspace(chosen, listing?.homePath)
                        }
                    },
                    hoverKey = "ws_picker_use_this",
                )
            }
        }
    }
}

@Composable
private fun WorkspaceFolderRow(
    entry: RemoteFolderEntry,
    onOpenFolder: () -> Unit,
    onSelectFolder: () -> Unit,
) {
    CrystalEyeItemContainer(
        selected = false,
        cornerRadius = 16.dp,
        hoverKey = "ws_folder_${entry.fullPath}",
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpenFolder,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.name,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.isGitRepo) {
                    Text(
                        text = "git",
                        color = SpatialPalette.StatusRunning,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(SpatialPalette.StatusRunning.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            CrystalEyeButton(
                label = tr("Select", "选择"),
                contentColor = SpatialPalette.Accent,
                fontSize = 11.5.sp,
                height = 28.dp,
                horizontalPadding = 10.dp,
                onClick = onSelectFolder,
                hoverKey = "ws_folder_select_${entry.fullPath}",
            )
        }
    }
}

/**
 * Cloud Crystal confirmation dialog triggered ONLY when the user long-presses a workspace row
 * in the left `WORKSPACES` sidebar. Lifted forward `+48.dp` in Z while the Hub occludes its 3D stage.
 */
@Composable
fun CloseWorkspaceConfirmDialog(
    workspaceName: String,
    workspacePath: String,
    paneCount: Int,
    isDemoMode: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = currentAppLanguage()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .offset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
                .width(440.dp)
                .crystalSurface(
                    cornerRadius = 24.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.2.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr(lang, "Close Workspace?", "关闭工作空间？"),
                color = SpatialPalette.TextPrimary,
                style = PicoTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = workspacePath,
                color = SpatialPalette.TextMuted,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isDemoMode) {
                    tr(
                        lang,
                        "Remove \"$workspaceName\" and its $paneCount demo panes from the workspace list?",
                        "确定移除演示工作空间“$workspaceName”及其 $paneCount 个面板吗？",
                    )
                } else {
                    tr(
                        lang,
                        "Close \"$workspaceName\" in herdr-app and end all $paneCount live panes (including orchestrator and subagents)?",
                        "确定在 herdr-app 中关闭“$workspaceName”并结束全部 $paneCount 个运行中的面板（含调度核心与子代理）吗？",
                    )
                },
                color = SpatialPalette.TextSecondary,
                fontSize = 13.sp,
            )
            HorizontalDivider(color = SpatialPalette.DividerColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrystalEyeButton(
                    label = tr(lang, "Cancel", "取消"),
                    contentColor = SpatialPalette.TextSecondary,
                    onClick = onDismiss,
                    hoverKey = "close_ws_cancel",
                )
                CrystalBarDivider()
                CrystalEyeButton(
                    label = tr(lang, "Close Workspace", "关闭工作空间"),
                    contentColor = SpatialPalette.StatusError,
                    onClick = onConfirm,
                    hoverKey = "close_ws_confirm",
                )
            }
        }
    }
}

/**
 * Cloud Crystal confirmation dialog triggered ONLY when the user long-presses a non-orchestrator
 * pane card in the right `Panes` list. Lifted forward `+48.dp` in Z while the Hub occludes 3D.
 */
@Composable
fun ClosePaneConfirmDialog(
    paneName: String,
    paneMeta: String,
    inOrbit: Boolean,
    isDemoMode: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = currentAppLanguage()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .offset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
                .width(420.dp)
                .crystalSurface(
                    cornerRadius = 24.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.2.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr(lang, "Close Pane?", "关闭面板？"),
                color = SpatialPalette.TextPrimary,
                style = PicoTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "$paneName · $paneMeta",
                color = SpatialPalette.TextMuted,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    isDemoMode && inOrbit -> tr(
                        lang,
                        "Close demo pane \"$paneName\" and remove its 3D bot from the orbit?",
                        "确定关闭演示面板“$paneName”并将其 3D 机器人移出轨道吗？",
                    )
                    isDemoMode -> tr(
                        lang,
                        "Close demo pane \"$paneName\"?",
                        "确定关闭演示面板“$paneName”吗？",
                    )
                    inOrbit -> tr(
                        lang,
                        "Close terminal pane \"$paneName\" in herdr-app / herdr-core and remove its 3D bot from the orbit?",
                        "确定在 herdr-app / herdr-core 中关闭终端面板“$paneName”并将其 3D 机器人移出轨道吗？",
                    )
                    else -> tr(
                        lang,
                        "Close terminal pane \"$paneName\" in herdr-app / herdr-core?",
                        "确定在 herdr-app / herdr-core 中关闭终端面板“$paneName”吗？",
                    )
                },
                color = SpatialPalette.TextSecondary,
                fontSize = 13.sp,
            )
            HorizontalDivider(color = SpatialPalette.DividerColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrystalEyeButton(
                    label = tr(lang, "Cancel", "取消"),
                    contentColor = SpatialPalette.TextSecondary,
                    onClick = onDismiss,
                    hoverKey = "close_pane_cancel",
                )
                CrystalBarDivider()
                CrystalEyeButton(
                    label = tr(lang, "Close Pane", "关闭面板"),
                    contentColor = SpatialPalette.StatusError,
                    onClick = onConfirm,
                    hoverKey = "close_pane_confirm",
                )
            }
        }
    }
}
