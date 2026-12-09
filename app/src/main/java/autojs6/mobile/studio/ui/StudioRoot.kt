package autojs6.mobile.studio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import autojs6.mobile.studio.R
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.dialogs.AiSettingsDialog
import autojs6.mobile.studio.ui.dialogs.BlockParamDialog
import autojs6.mobile.studio.ui.dialogs.ExportDialog
import autojs6.mobile.studio.ui.dialogs.ProjectsDialog
import autojs6.mobile.studio.ui.dialogs.ToolInvokeDialog
import autojs6.mobile.studio.ui.screens.AgentScreen
import autojs6.mobile.studio.ui.screens.BlocksScreen
import autojs6.mobile.studio.ui.screens.DeviceScreen
import autojs6.mobile.studio.ui.screens.InspectorScreen
import autojs6.mobile.studio.ui.screens.DiagnosticsScreen
import autojs6.mobile.studio.ui.screens.WriteScreen
import autojs6.mobile.studio.ui.theme.StudioColors

private data class BlockEdit(val path: BlockPath, val index: Int, val block: Block)

private val panels = listOf(
    Triple(StudioPanel.WRITE, "⌁", "生成"),
    Triple(StudioPanel.BLOCKS, "▤", "积木"),
    Triple(StudioPanel.DIAGNOSE, "⌕", "诊断"),
    Triple(StudioPanel.AGENT, "✦", "AI"),
    Triple(StudioPanel.DEVICE, "◉", "设备"),
    Triple(StudioPanel.INSPECTOR, "⌖", "检查器"),
)

@Composable
fun StudioRoot(
    viewModel: StudioViewModel,
    onRequestCapture: () -> Unit,
    onPickSaf: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val inspectorState by viewModel.inspector.state.collectAsStateWithLifecycle()
    // 自适应：宽度 >= 600dp（平板/横屏/折叠屏展开）使用侧边导航栏，否则底部导航栏
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    var showProjects by remember { mutableStateOf(false) }
    var showAiSettings by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BlockEdit?>(null) }
    var toolDialog by remember { mutableStateOf<McpTool?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Bg),
    ) {
        TopBar(
            projectName = state.project.name,
            onOpenProjects = { showProjects = true },
            onOpenAi = { showAiSettings = true },
        )
        state.error?.let { message ->
            Banner(message, StudioColors.Red) { viewModel.clearError() }
        }
        state.notice?.let { message ->
            Banner(message, StudioColors.Cyan) { viewModel.clearNotice() }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (wide) SideRail(selected = state.panel, onSelect = viewModel::setPanel)
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (state.panel) {
                StudioPanel.WRITE -> WriteScreen(
                    state = state,
                    viewModel = viewModel,
                    onOpenExport = { showExport = true },
                    onOpenProjects = { showProjects = true },
                    onOpenAiSettings = { showAiSettings = true },
                )

                StudioPanel.BLOCKS -> BlocksScreen(
                    state = state,
                    viewModel = viewModel,
                    onEdit = { path, index, block -> editing = BlockEdit(path, index, block) },
                )

                StudioPanel.DIAGNOSE -> DiagnosticsScreen(state)
                StudioPanel.AGENT -> AgentScreen(state, viewModel)
                StudioPanel.DEVICE -> DeviceScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestCapture = onRequestCapture,
                    onPickSaf = onPickSaf,
                    onOpenAccessibility = onOpenAccessibility,
                    onOpenOverlayPermission = onOpenOverlayPermission,
                    onToolClick = { toolDialog = it },
                )

                StudioPanel.INSPECTOR -> InspectorScreen(
                    inspectorState,
                    viewModel::inspectorRefresh,
                    viewModel::inspectorSelect,
                    viewModel::inspectorQuery,
                    viewModel::inspectorAppendBlocks,
                    state.mcp.connected,
                )
            }
        }

        }

        if (!wide) BottomBar(
            selected = state.panel,
            onSelect = viewModel::setPanel,
        )
    }

    if (showProjects) {
        ProjectsDialog(state, viewModel) { showProjects = false }
    }
    if (showAiSettings) {
        AiSettingsDialog(state, viewModel) { showAiSettings = false }
    }
    if (showExport) {
        ExportDialog(
            state = state,
            viewModel = viewModel,
            onPickSaf = onPickSaf,
            onDismiss = { showExport = false },
        )
    }
    editing?.let { target ->
        BlockParamDialog(
            path = target.path,
            index = target.index,
            block = target.block,
            onDismiss = { editing = null },
            onSave = { params ->
                viewModel.updateBlockParams(target.path, target.index, params)
                editing = null
            },
        )
    }
    toolDialog?.let { tool ->
        ToolInvokeDialog(tool, viewModel) { toolDialog = null }
    }
}

@Composable
private fun TopBar(
    projectName: String,
    onOpenProjects: () -> Unit,
    onOpenAi: () -> Unit,
) {
    Surface(color = StudioColors.Panel) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(StudioColors.Lime, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("⌁", color = StudioColors.Bg, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "AUTOJS6",
                    color = StudioColors.Lime,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                )
                Text(
                    "MOBILE STUDIO",
                    color = StudioColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                )
            }
            Spacer(Modifier.weight(1f))
            Surface(
                color = StudioColors.Panel2,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StudioColors.Line),
                modifier = Modifier
                    .width(132.dp)
                    .clickable(onClick = onOpenProjects),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        "当前项目",
                        color = StudioColors.Muted,
                        fontSize = 8.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Text(
                        projectName,
                        color = StudioColors.Text,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            GhostButton("AI", onOpenAi, color = StudioColors.Lime)
        }
    }
}

@Composable
private fun Banner(message: String, color: Color, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            message,
            color = color,
            fontSize = 10.sp,
            lineHeight = 15.sp,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "✕",
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onDismiss).padding(4.dp),
        )
    }
}

@Composable
private fun BottomBar(selected: StudioPanel, onSelect: (StudioPanel) -> Unit) {
    Surface(color = StudioColors.Panel, border = BorderStroke(1.dp, StudioColors.Line)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(60.dp),
        ) {
            panels.forEach { (panel, glyph, rawLabel) ->
                val label = if (panel == StudioPanel.INSPECTOR) stringResource(R.string.inspector_tab) else rawLabel
                val active = panel == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(panel) }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top,
                ) {
                    Text(
                        glyph,
                        color = if (active) StudioColors.Lime else StudioColors.Muted,
                        fontSize = 18.sp,
                        fontFamily = FontFamily.SansSerif,
                    )
                    Text(
                        label,
                        color = if (active) StudioColors.Lime else StudioColors.Muted,
                        fontSize = 9.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .background(
                                if (active) StudioColors.Lime else Color.Transparent,
                                RoundedCornerShape(2.dp),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SideRail(selected: StudioPanel, onSelect: (StudioPanel) -> Unit) {
    Surface(color = StudioColors.Panel, border = BorderStroke(1.dp, StudioColors.Line)) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .navigationBarsPadding()
                .width(76.dp)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            panels.forEach { (panel, glyph, rawLabel) ->
                val label = if (panel == StudioPanel.INSPECTOR) stringResource(R.string.inspector_tab) else rawLabel
                val active = panel == selected
                val color = if (active) StudioColors.Lime else StudioColors.Muted
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(panel) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(glyph, color = color, fontSize = 18.sp, fontFamily = FontFamily.SansSerif)
                    Text(
                        label,
                        color = color,
                        fontSize = 9.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
