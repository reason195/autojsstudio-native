package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.PluginState
import autojs6.mobile.studio.native.saf.SafEntry
import autojs6.mobile.studio.ui.McpPresetUi
import autojs6.mobile.studio.ui.DeviceSection
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.StudioDropdown
import autojs6.mobile.studio.ui.components.CardTitle
import autojs6.mobile.studio.ui.components.DividerLine
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.KeyValueRow
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StatusDot
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.state.InspectorUiState
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius
import kotlinx.coroutines.launch

@Composable
fun DeviceScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    inspectorState: InspectorUiState,
    section: DeviceSection,
    onSectionChange: (DeviceSection) -> Unit,
    onRequestCapture: () -> Unit,
    onPickSaf: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onToolClick: (McpTool) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        DeviceSectionTabs(section, onSectionChange)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (section) {
                DeviceSection.DEVICE -> DeviceContent(
                    state = state,
                    viewModel = viewModel,
                    onRequestCapture = onRequestCapture,
                    onPickSaf = onPickSaf,
                    onOpenAccessibility = onOpenAccessibility,
                    onOpenOverlayPermission = onOpenOverlayPermission,
                    onToolClick = onToolClick,
                    onOpenAgent = { onSectionChange(DeviceSection.AGENT) },
                )
                DeviceSection.INSPECTOR -> InspectorScreen(
                    state = inspectorState,
                    onRefresh = viewModel::inspectorRefresh,
                    onSelect = viewModel::inspectorSelect,
                    onQuery = viewModel::inspectorQuery,
                    onAppendBlocks = viewModel::inspectorAppendBlocks,
                    mcpConnected = state.mcp.connected,
                )
                DeviceSection.AGENT -> AgentScreen(state, viewModel)
            }
        }
    }
}

@Composable
private fun DeviceSectionTabs(section: DeviceSection, onSectionChange: (DeviceSection) -> Unit) {
    val tabs = listOf(
        DeviceSection.DEVICE to stringResource(R.string.device_section_device),
        DeviceSection.INSPECTOR to stringResource(R.string.device_section_inspector),
        DeviceSection.AGENT to stringResource(R.string.device_section_agent),
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screenH, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        tabs.forEach { (item, label) ->
            val active = item == section
            Surface(
                onClick = { onSectionChange(item) },
                color = if (active) StudioColors.Lime.copy(alpha = 0.14f) else StudioColors.Panel,
                shape = RoundedCornerShape(StudioRadius.md),
                border = BorderStroke(1.dp, if (active) StudioColors.Lime.copy(alpha = 0.55f) else StudioColors.Line),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (active) StudioColors.Lime else StudioColors.Muted,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceContent(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onRequestCapture: () -> Unit,
    onPickSaf: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onToolClick: (McpTool) -> Unit,
    onOpenAgent: () -> Unit,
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
        contentPadding = PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.screenV),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item {
            SectionHeader(
                eyebrow = stringResource(R.string.device_eyebrow),
                title = stringResource(R.string.device_title),
                right = stringResource(R.string.device_right),
            )
        }

        item {
            StudioCard {
                val active = state.native.accessibility || state.native.projection
                CardTitle(
                    stringResource(R.string.device_native_title),
                    trailing = { Tag(if (active) "ACTIVE" else "STANDBY", if (active) StudioColors.Lime else StudioColors.Muted) },
                )
                Spacer(Modifier.height(Spacing.sm))
                NativeRow(
                    stringResource(R.string.device_a11y),
                    state.native.accessibility,
                    stringResource(if (state.native.accessibility) R.string.state_enabled else R.string.state_disabled),
                ) {
                    GhostButton(stringResource(R.string.device_system_settings), onOpenAccessibility, color = StudioColors.Cyan)
                }
                NativeRow(
                    stringResource(R.string.device_capture),
                    state.native.projection,
                    stringResource(if (state.native.projection) R.string.device_running else R.string.device_unauthorized),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GhostButton(
                            stringResource(if (state.native.projection) R.string.device_reauthorize else R.string.device_authorize),
                            onRequestCapture,
                        )
                        if (state.native.projection) {
                            GhostButton(stringResource(R.string.agent_stop), viewModel::stopCapture, color = StudioColors.Red)
                        }
                    }
                }
                NativeRow(
                    stringResource(R.string.device_overlay),
                    state.native.overlayPermission && state.native.overlayRunning,
                    stringResource(
                        when {
                            !state.native.overlayPermission -> R.string.device_overlay_no_perm
                            state.native.overlayRunning -> R.string.device_running
                            else -> R.string.device_overlay_idle
                        },
                    ),
                ) {
                    when {
                        state.native.overlayRunning ->
                            GhostButton(stringResource(R.string.agent_stop), viewModel::stopOverlay, color = StudioColors.Red)
                        !state.native.overlayPermission ->
                            GhostButton(stringResource(R.string.device_authorize), onOpenOverlayPermission)
                        else ->
                            GhostButton(stringResource(R.string.device_start), viewModel::startOverlay, color = StudioColors.Lime)
                    }
                }
                DividerLine(Modifier.padding(vertical = Spacing.sm))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.device_saf),
                        color = StudioColors.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        state.native.safFolder ?: stringResource(R.string.device_saf_none),
                        color = if (state.native.safFolder != null) StudioColors.Cyan else StudioColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GhostButton(stringResource(R.string.device_pick_folder), onPickSaf, color = StudioColors.Lime, modifier = Modifier.weight(1f))
                    OverflowMenu(
                        listOf(
                            MenuAction(stringResource(R.string.device_refresh_files), {
                                scope.launch { safEntries = viewModel.safFiles().getOrDefault(emptyList()) }
                            }),
                            MenuAction(stringResource(R.string.device_revoke), viewModel::detachSaf, enabled = state.native.safFolder != null, destructive = true),
                        ),
                    )
                }
                if (safEntries.isNotEmpty()) {
                    Spacer(Modifier.height(Spacing.sm))
                    safEntries.take(6).forEach { entry ->
                        Text(
                            "• ${entry.name}  ${entry.size} B",
                            color = StudioColors.Cyan,
                            style = StudioMono.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (safEntries.size > 6) {
                        Text(
                            stringResource(R.string.device_file_total, safEntries.size),
                            color = StudioColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                CollapsibleSection(stringResource(R.string.section_about), key = "device_native_about") {
                    Text(stringResource(R.string.device_native_hint), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            CollapsibleSection(
                stringResource(R.string.device_native_tools),
                caption = stringResource(R.string.device_native_tools_hint),
                key = "device_native_tools",
                trailing = { Tag("${nativeTools.size}", StudioColors.Muted) },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    nativeTools.forEach { tool -> ToolRow(tool) { onToolClick(tool) } }
                }
            }
        }

        if (state.devMcpPresets.isNotEmpty()) {
            item {
                StudioCard {
                    CardTitle(stringResource(R.string.device_presets_title), caption = stringResource(R.string.device_presets_hint))
                    Spacer(Modifier.height(Spacing.sm))
                    var preset by remember(state.devMcpPresets) { mutableStateOf(state.devMcpPresets.firstOrNull()) }
                    StudioDropdown(
                        label = stringResource(R.string.device_presets_title),
                        options = state.devMcpPresets,
                        selected = preset,
                        onSelect = { preset = it },
                        optionLabel = { it.name },
                        optionCaption = { it.endpoint },
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    PrimaryButton(
                        stringResource(R.string.device_connect),
                        { preset?.let(viewModel::connectDevPreset) },
                        enabled = preset != null && !state.mcp.connecting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            StudioCard {
                CardTitle(
                    "MCP Bridge",
                    trailing = {
                        Tag(
                            if (state.mcp.connected) "CONNECTED" else "OFFLINE",
                            if (state.mcp.connected) StudioColors.Lime else StudioColors.Muted,
                        )
                    },
                )
                Spacer(Modifier.height(Spacing.md))
                StudioTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = "Endpoint",
                    placeholder = "http://192.168.1.10:9127/mcp",
                    keyboardType = KeyboardType.Uri,
                )
                Spacer(Modifier.height(Spacing.sm))
                StudioTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = stringResource(R.string.device_token_label),
                    placeholder = stringResource(R.string.device_token_placeholder),
                    keyboardType = KeyboardType.Password,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm).heightIn(min = Spacing.touch),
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
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.device_allow_http), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(Spacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(
                        stringResource(if (state.mcp.connected) R.string.device_reconnect else R.string.device_connect_discover),
                        { viewModel.connectMcp(endpoint, token, allowInsecure) },
                        enabled = !state.mcp.connecting && endpoint.isNotBlank(),
                        loading = state.mcp.connecting,
                        modifier = Modifier.weight(1f),
                    )
                    OverflowMenu(
                        listOf(
                            MenuAction(stringResource(R.string.device_refresh_tools), viewModel::refreshTools, enabled = state.mcp.connected),
                            MenuAction(stringResource(R.string.device_refresh_info), { viewModel.refreshDeviceInfo() }),
                            MenuAction(stringResource(R.string.device_privacy), { onOpenAgent() }),
                            MenuAction(stringResource(R.string.device_disconnect), viewModel::disconnectMcp, enabled = state.mcp.connected, destructive = true),
                        ),
                    )
                }
                state.mcp.securityWarning?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(Spacing.sm))
                    Callout(it, StudioColors.Orange)
                }
                state.mcp.notice?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(Spacing.sm))
                    Callout(it, StudioColors.Cyan)
                }
                if (state.mcp.connected) {
                    Spacer(Modifier.height(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag(state.mcp.mode?.name ?: "MCP", StudioColors.Cyan)
                        state.mcp.protocolVersion?.takeIf { it.isNotBlank() }?.let { Tag(it, StudioColors.Muted) }
                        Tag("${state.mcp.tools.size} TOOLS", StudioColors.Lime)
                    }
                }
                val summaryLine = state.deviceSummary.line()
                if (summaryLine.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.md))
                    Text(summaryLine, color = StudioColors.Cyan, style = MaterialTheme.typography.bodySmall)
                }
                CollapsibleSection(stringResource(R.string.device_plugins), key = "device_plugins") {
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
                                "$name ${when (status) { PluginState.AVAILABLE -> "✓"; PluginState.MISSING -> "✕"; PluginState.UNKNOWN -> "?" }}",
                                when (status) {
                                    PluginState.AVAILABLE -> StudioColors.Lime
                                    PluginState.MISSING -> StudioColors.Red
                                    PluginState.UNKNOWN -> StudioColors.Muted
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(Spacing.xs))
                }
                }
            }
        }

        item {
            CardTitle(
                stringResource(R.string.device_mcp_tools),
                trailing = { Tag("${filteredTools.size}", StudioColors.Muted) },
            )
        }

        if (state.mcp.connected && state.mcp.tools.isNotEmpty()) {
            item {
                StudioTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.device_search_tools),
                )
            }
            if (state.mcp.tools.any { it.name.contains("proxy") || it.name.startsWith("get_proxy") }) {
                item { Callout(stringResource(R.string.device_proxypin), StudioColors.Cyan) }
            }
            items(filteredTools, key = { "mcp:" + it.name }) { tool ->
                ToolRow(tool) { onToolClick(tool) }
            }
        } else {
            item {
                StudioCard {
                    EmptyState(
                        title = "MCP",
                        message = stringResource(if (state.mcp.connected) R.string.device_zero_tools else R.string.device_connect_hint),
                        glyph = "◉",
                    )
                }
            }
        }

        item { Spacer(Modifier.height(Spacing.sm)) }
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
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            StatusDot(ok, title)
            Text(
                detail,
                color = StudioColors.Muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 18.dp),
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Box(modifier = Modifier.widthIn(min = 96.dp), contentAlignment = Alignment.CenterEnd) { action() }
    }
}

@Composable
private fun ToolRow(tool: McpTool, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = StudioColors.Panel,
        shape = RoundedCornerShape(StudioRadius.md),
        border = BorderStroke(1.dp, StudioColors.Line),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Column(Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tool.name,
                    color = StudioColors.Lime,
                    style = StudioMono.code,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(stringResource(R.string.device_invoke), color = StudioColors.Muted, style = MaterialTheme.typography.labelMedium)
            }
            Text(
                tool.description.ifBlank { stringResource(R.string.device_no_desc) },
                color = StudioColors.Muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
