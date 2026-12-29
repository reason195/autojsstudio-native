package autojs6.mobile.studio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.GlyphButton
import autojs6.mobile.studio.ui.dialogs.AiSettingsDialog
import autojs6.mobile.studio.ui.dialogs.BlockParamDialog
import autojs6.mobile.studio.ui.dialogs.ExportDialog
import autojs6.mobile.studio.ui.dialogs.ProjectsDialog
import autojs6.mobile.studio.ui.dialogs.ToolInvokeDialog
import autojs6.mobile.studio.ui.screens.BlocksScreen
import autojs6.mobile.studio.ui.screens.DeviceScreen
import autojs6.mobile.studio.ui.screens.DiagnosticsScreen
import autojs6.mobile.studio.ui.screens.WriteScreen
import autojs6.mobile.studio.ui.theme.StudioColors

private data class BlockEdit(val path: BlockPath, val index: Int, val block: Block)

private val panels = listOf(
    StudioPanel.WRITE to "✎",
    StudioPanel.BLOCKS to "▤",
    StudioPanel.DIAGNOSE to "⌕",
    StudioPanel.DEVICE to "◉",
)

@Composable
private fun panelLabel(panel: StudioPanel): String = stringResource(
    when (panel) {
        StudioPanel.WRITE -> R.string.tab_write
        StudioPanel.BLOCKS -> R.string.tab_blocks
        StudioPanel.DIAGNOSE -> R.string.tab_diagnose
        StudioPanel.DEVICE -> R.string.tab_device
    },
)

@Composable
fun StudioRoot(
    viewModel: StudioViewModel,
    onRequestCapture: () -> Unit,
    onPickSaf: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onImportJson: () -> Unit = {},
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
    var deviceSection by rememberSaveable { mutableStateOf(DeviceSection.DEVICE) }
    val errorCount = state.diagnostics.count { it.severity == DiagnosticSeverity.ERROR }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Bg),
    ) {
        TopBar(
            projectName = state.project.name,
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            onUndo = viewModel::undoEdit,
            onRedo = viewModel::redoEdit,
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
            if (wide) SideRail(selected = state.panel, errorCount = errorCount, onSelect = viewModel::setPanel)
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (state.panel) {
                    StudioPanel.WRITE -> WriteScreen(
                        state = state,
                        viewModel = viewModel,
                        onOpenExport = { showExport = true },
                        onOpenProjects = { showProjects = true },
                        onOpenAiSettings = { showAiSettings = true },
                        onOpenAccessibility = onOpenAccessibility,
                        onOpenOverlayPermission = onOpenOverlayPermission,
                        onRequestCapture = onRequestCapture,
                        onPickSaf = onPickSaf,
                    )

                    StudioPanel.BLOCKS -> BlocksScreen(
                        state = state,
                        viewModel = viewModel,
                        onEdit = { path, index, block -> editing = BlockEdit(path, index, block) },
                    )

                    StudioPanel.DIAGNOSE -> DiagnosticsScreen(
                        state = state,
                        viewModel = viewModel,
                        onLocateBlock = { blockId ->
                            viewModel.setPanel(StudioPanel.BLOCKS)
                            viewModel.clearAiFocus()
                            viewModel.setBlockAiFocus(blockId)
                        },
                        onOpenBlocks = { viewModel.setPanel(StudioPanel.BLOCKS) },
                        onRun = viewModel::runScript,
                    )

                    StudioPanel.DEVICE -> DeviceScreen(
                        state = state,
                        viewModel = viewModel,
                        inspectorState = inspectorState,
                        section = deviceSection,
                        onSectionChange = { deviceSection = it },
                        onRequestCapture = onRequestCapture,
                        onPickSaf = onPickSaf,
                        onOpenAccessibility = onOpenAccessibility,
                        onOpenOverlayPermission = onOpenOverlayPermission,
                        onToolClick = { toolDialog = it },
                    )
                }
            }
        }

        if (!wide) BottomBar(
            selected = state.panel,
            errorCount = errorCount,
            onSelect = viewModel::setPanel,
        )
    }

    if (showProjects) {
        ProjectsDialog(state, viewModel, onImportJson = onImportJson) { showProjects = false }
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
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenAi: () -> Unit,
) {
    val undoLabel = stringResource(R.string.action_undo)
    val redoLabel = stringResource(R.string.action_redo)
    Surface(color = StudioColors.Panel) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(StudioColors.Lime, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("⌁", color = StudioColors.Bg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text(
                    "AUTOJS6",
                    color = StudioColors.Lime,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                )
                Text(
                    "MOBILE STUDIO",
                    color = StudioColors.Text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
                )
            }
            Spacer(Modifier.width(4.dp))
            GlyphButton("↶", undoLabel, onUndo, enabled = canUndo, color = StudioColors.Cyan, buttonSize = 24.dp)
            GlyphButton("↷", redoLabel, onRedo, enabled = canRedo, color = StudioColors.Cyan, buttonSize = 24.dp)
            Surface(
                color = StudioColors.Panel2,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StudioColors.Line),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 96.dp, max = 148.dp)
                    .clickable(onClick = onOpenProjects),
            ) {
                Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp)) {
                    Text(
                        stringResource(R.string.projects_current),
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
            Spacer(Modifier.width(4.dp))
            GhostButton("AI", onOpenAi, color = StudioColors.Lime)
        }
    }
}

@Composable
private fun Banner(message: String, color: Color, onDismiss: () -> Unit) {
    val closeLabel = stringResource(R.string.action_close)
    LaunchedEffect(message) {
        delay(4500)
        onDismiss()
    }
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
            modifier = Modifier
                .clickable(onClick = onDismiss)
                .semantics { contentDescription = closeLabel }
                .padding(4.dp),
        )
    }
}

@Composable
private fun ErrorBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Box(
        modifier = modifier
            .background(StudioColors.Red, CircleShape)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > 99) "99+" else count.toString(),
            color = StudioColors.Bg,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun BottomBar(selected: StudioPanel, errorCount: Int, onSelect: (StudioPanel) -> Unit) {
    Surface(color = StudioColors.Panel, border = BorderStroke(1.dp, StudioColors.Line)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(60.dp),
        ) {
            panels.forEach { (panel, glyph) ->
                val label = panelLabel(panel)
                val active = panel == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(panel) }
                        .semantics { role = Role.Tab; contentDescription = label }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top,
                ) {
                    Box {
                        Text(
                            glyph,
                            color = if (active) StudioColors.Lime else StudioColors.Muted,
                            fontSize = 18.sp,
                            fontFamily = FontFamily.SansSerif,
                        )
                        if (panel == StudioPanel.DIAGNOSE) {
                            ErrorBadge(errorCount, Modifier.align(Alignment.TopEnd).padding(start = 12.dp))
                        }
                    }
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
private fun SideRail(selected: StudioPanel, errorCount: Int, onSelect: (StudioPanel) -> Unit) {
    Surface(color = StudioColors.Panel, border = BorderStroke(1.dp, StudioColors.Line)) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .navigationBarsPadding()
                .width(76.dp)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            panels.forEach { (panel, glyph) ->
                val label = panelLabel(panel)
                val active = panel == selected
                val color = if (active) StudioColors.Lime else StudioColors.Muted
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(panel) }
                        .semantics { role = Role.Tab; contentDescription = label }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Text(glyph, color = color, fontSize = 18.sp, fontFamily = FontFamily.SansSerif)
                        if (panel == StudioPanel.DIAGNOSE) {
                            ErrorBadge(errorCount, Modifier.align(Alignment.TopEnd).padding(start = 12.dp))
                        }
                    }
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
