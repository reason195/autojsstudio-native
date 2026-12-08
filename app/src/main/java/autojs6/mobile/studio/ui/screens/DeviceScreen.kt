package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.PluginState
import autojs6.mobile.studio.native.saf.SafEntry
import autojs6.mobile.studio.ui.McpPresetUi
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.DividerLine
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.KeyValueRow
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StatusDot
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors
import kotlinx.coroutines.launch

@Composable
fun DeviceScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onRequestCapture: () -> Unit,
    onPickSaf: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onToolClick: (McpTool) -> Unit,
) {
    var endpoint by remember(state.mcp.endpoint) { mutableStateOf(state.mcp.endpoint) }
    var token by remember { mutableStateOf("") }
    var allowInsecure by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var safEntries by remember { mutableStateOf<List<SafEntry>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val nativeTools = remember { viewModel.nativeToolList() }

    val filteredTools = remember(state.mcp.tools, query) {
        if (query.isBlank()) state.mcp.tools
        else state.mcp.tools.filter {
            it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                eyebrow = "05 / 设备",
                title = "原生能力与 Bridge",
                right = "本机进程内原生实现",
            )
        }

        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("本机原生能力", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Tag(
                        if (state.native.accessibility || state.native.projection) "ACTIVE" else "STANDBY",
                        if (state.native.accessibility || state.native.projection) StudioColors.Lime else StudioColors.Muted,
                    )
                }
                Spacer(Modifier.height(10.dp))
                NativeRow("无障碍控件服务", state.native.accessibility, if (state.native.accessibility) "已启用" else "未启用") {
                    GhostButton("系统设置", onOpenAccessibility, color = StudioColors.Cyan)
                }
                NativeRow("屏幕捕获", state.native.projection, if (state.native.projection) "运行中" else "未授权") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GhostButton(if (state.native.projection) "重新授权" else "授权", onRequestCapture)
                        if (state.native.projection) {
                            GhostButton("停止", viewModel::stopCapture, color = StudioColors.Red)
                        }
                    }
                }
                NativeRow(
                    "悬浮控制台",
                    state.native.overlayPermission && state.native.overlayRunning,
                    when {
                        !state.native.overlayPermission -> "缺少悬浮窗权限"
                        state.native.overlayRunning -> "运行中"
                        else -> "已授权，未启动"
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.native.overlayRunning) {
                            GhostButton("停止", viewModel::stopOverlay, color = StudioColors.Red)
                        } else if (!state.native.overlayPermission) {
                            GhostButton("授权", onOpenOverlayPermission)
                        } else {
                            GhostButton("启动", viewModel::startOverlay, color = StudioColors.Lime)
                        }
                    }
                }
                DividerLine(Modifier.padding(vertical = 8.dp))
                KeyValueRow("SAF 工作区", state.native.safFolder ?: "未选择")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("选择目录", onPickSaf, color = StudioColors.Lime)
                    if (state.native.safFolder != null) {
                        GhostButton("取消授权", viewModel::detachSaf)
                    }
                    GhostButton("刷新文件", {
                        scope.launch { safEntries = viewModel.safFiles().getOrDefault(emptyList()) }
                    })
                }
                if (safEntries.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    safEntries.take(6).forEach { entry ->
                        Text(
                            "• ${entry.name}  ${entry.size} B",
                            color = StudioColors.Cyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (safEntries.size > 6) {
                        Text("…共 ${safEntries.size} 个文件", color = StudioColors.Muted, fontSize = 9.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "屏幕捕获每次授权只创建一个虚拟显示；锁屏、状态栏停止按钮或系统回收都会结束会话。悬浮球取色结果会复制到剪贴板，框选 PNG 保存到应用缓存。",
                    color = StudioColors.Muted,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("本机工具（无需 Bridge）", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("${nativeTools.size}", color = StudioColors.Muted, fontSize = 11.sp)
            }
        }
        item {
            Text(
                "可直接调用无障碍、截屏、取色、SAF 工具并查看真实返回值，用于安装验收；需要先授予对应系统权限。",
                color = StudioColors.Muted,
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )
        }
        items(nativeTools) { tool ->
            ToolRow(tool) { onToolClick(tool) }
        }

        if (state.devMcpPresets.isNotEmpty()) {
            item {
                StudioCard {
                    Text("测试 Bridge 预设", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "来自本机 dev-providers.json（仅 debug）。token 只用于建立当前会话，不显示、不写入偏好。",
                        color = StudioColors.Muted,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    state.devMcpPresets.forEach { preset ->
                        PresetRow(preset) { viewModel.connectDevPreset(preset) }
                    }
                }
            }
        }

        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("MCP Bridge", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Tag(if (state.mcp.connected) "CONNECTED" else "OFFLINE", if (state.mcp.connected) StudioColors.Lime else StudioColors.Muted)
                }
                Spacer(Modifier.height(10.dp))
                StudioTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = "Endpoint",
                    placeholder = "http://192.168.1.10:9127/mcp",
                    keyboardType = KeyboardType.Uri,
                )
                Spacer(Modifier.height(8.dp))
                StudioTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = "Bearer token（仅本次会话内存）",
                    placeholder = "可留空",
                    keyboardType = KeyboardType.Password,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Switch(
                        checked = allowInsecure,
                        onCheckedChange = { allowInsecure = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = StudioColors.Bg,
                            checkedTrackColor = StudioColors.Orange,
                            uncheckedThumbColor = StudioColors.Muted,
                            uncheckedTrackColor = StudioColors.Line,
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "允许 HTTP 明文（仅在可信本机/局域网使用）",
                        color = StudioColors.Muted,
                        fontSize = 10.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(
                        if (state.mcp.connected) "重新连接" else "连接并发现工具",
                        {
                            viewModel.connectMcp(endpoint, token, allowInsecure)
                        },
                        enabled = !state.mcp.connecting && endpoint.isNotBlank(),
                        color = StudioColors.Lime,
                    )
                    if (state.mcp.connected) {
                        GhostButton("刷新工具", viewModel::refreshTools)
                        GhostButton("断开", viewModel::disconnectMcp, color = StudioColors.Red)
                    }
                }
                if (!state.mcp.securityWarning.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.mcp.securityWarning, color = StudioColors.Orange, fontSize = 9.sp, lineHeight = 14.sp)
                }
                if (!state.mcp.notice.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.mcp.notice, color = StudioColors.Cyan, fontSize = 9.sp)
                }
                if (state.mcp.connected) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag(state.mcp.mode?.name ?: "MCP", StudioColors.Cyan)
                        Tag(state.mcp.protocolVersion ?: "", StudioColors.Muted)
                        Tag("${state.mcp.tools.size} TOOLS", StudioColors.Lime)
                    }
                }
                if (state.deviceSummary.line().isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(state.deviceSummary.line(), color = StudioColors.Cyan, fontSize = 10.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text("插件", color = StudioColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                listOf(
                    "OCR" to state.plugins.ocr,
                    "CV" to state.plugins.opencv,
                    "CODE" to state.plugins.barcode,
                    "YOLO" to state.plugins.yolo,
                    "FLOW" to state.plugins.flow,
                    "MAIL" to state.plugins.mail,
                ).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        row.forEach { (name, status) ->
                            Tag(
                                "$name ${if (status == PluginState.AVAILABLE) "✓" else if (status == PluginState.MISSING) "✕" else "?"}",
                                when (status) {
                                    PluginState.AVAILABLE -> StudioColors.Lime
                                    PluginState.MISSING -> StudioColors.Red
                                    PluginState.UNKNOWN -> StudioColors.Muted
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("刷新设备信息", { viewModel.refreshDeviceInfo() })
                    GhostButton("隐私提示", { viewModel.setPanel(autojs6.mobile.studio.ui.StudioPanel.AGENT) })
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("MCP 工具", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("${filteredTools.size}", color = StudioColors.Muted, fontSize = 11.sp)
            }
        }

        if (state.mcp.connected && state.mcp.tools.isNotEmpty()) {
            item {
                StudioTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索工具名或描述…",
                )
            }
            if (state.mcp.tools.any { it.name.contains("proxy") || it.name.startsWith("get_proxy") }) {
                item {
                    Surface(
                        color = StudioColors.Cyan.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioColors.Cyan.copy(alpha = 0.25f)),
                    ) {
                        Text(
                            "检测到 ProxyPin 抓包工具：代理状态、流量、历史会话、重放、cURL/代码导出都可通过下方工具直接调用。",
                            color = StudioColors.Cyan,
                            fontSize = 10.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
            items(filteredTools) { tool ->
                ToolRow(tool) { onToolClick(tool) }
            }
        } else {
            item {
                StudioCard {
                    Text(
                        if (state.mcp.connected) "Bridge 返回了 0 个工具。" else "连接 Bridge 后可发现 tools/list。连接和发现本身不会执行任何工具。",
                        color = StudioColors.Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun NativeRow(
    title: String,
    ok: Boolean,
    detail: String,
    action: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            StatusDot(ok, title)
            Text(detail, color = StudioColors.Muted, fontSize = 9.sp)
        }
        action()
    }
}

@Composable
private fun PresetRow(preset: McpPresetUi, onConnect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(preset.name, color = StudioColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                preset.endpoint,
                color = StudioColors.Muted,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GhostButton("连接", onConnect, color = StudioColors.Lime)
    }
}

@Composable
private fun ToolRow(tool: McpTool, onClick: () -> Unit) {
    Surface(
        color = StudioColors.Panel,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioColors.Line),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tool.name,
                    color = StudioColors.Lime,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("调用 ›", color = StudioColors.Muted, fontSize = 10.sp)
            }
            Text(
                tool.description.ifBlank { "（无描述）" },
                color = StudioColors.Muted,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp,
            )
        }
    }
}
