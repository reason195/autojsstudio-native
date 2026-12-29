package autojs6.mobile.studio.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.mcp.DeviceSummary
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.ui.StudioPanel
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CodeViewer
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.Metric
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StatusDot
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.dialogs.CodeViewerDialog
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius

@Composable
fun WriteScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onOpenExport: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenAccessibility: () -> Unit = {},
    onOpenOverlayPermission: () -> Unit = {},
    onRequestCapture: () -> Unit = {},
    onPickSaf: () -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val totalBlocks = BlockTreeOps.countProjectBlocks(state.project)
    val errors = state.diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warnings = state.diagnostics.count { it.severity == DiagnosticSeverity.WARN }
    var showCodeViewer by rememberSaveable { mutableStateOf(false) }
    val notificationGranted = remember(state.native, context) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.refreshNativeStatus() }
    val focusBlock = remember(state.focusBlockId, state.project) {
        state.focusBlockId?.let { id -> BlockTreeOps.findById(state.project, id) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenH, vertical = Spacing.screenV),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            SectionHeader(
                eyebrow = stringResource(R.string.write_eyebrow),
                title = stringResource(R.string.write_title),
                modifier = Modifier.weight(1f),
            )
            OverflowMenu(
                listOf(
                    MenuAction(stringResource(R.string.write_projects), onOpenProjects),
                    MenuAction(stringResource(R.string.write_ai_settings), onOpenAiSettings),
                    MenuAction(stringResource(R.string.write_open_blocks), { viewModel.setPanel(StudioPanel.BLOCKS) }),
                    MenuAction(stringResource(R.string.write_open_code), { showCodeViewer = true }),
                    MenuAction(stringResource(R.string.action_copy_code), { clipboard.setText(AnnotatedString(state.code)) }),
                    MenuAction(stringResource(R.string.action_export), onOpenExport),
                ),
            )
        }

        if (state.aiIndex.profiles.isEmpty()) {
            Callout(stringResource(R.string.write_no_ai), StudioColors.Cyan) {
                GhostButton(stringResource(R.string.action_configure), onOpenAiSettings, color = StudioColors.Cyan)
            }
        }

        StudioCard {
            StudioTextField(
                value = state.prompt,
                onValueChange = viewModel::setPrompt,
                label = stringResource(R.string.write_nl_label),
                placeholder = stringResource(R.string.write_placeholder),
                singleLine = false,
                minLines = 3,
            )
            Spacer(Modifier.height(Spacing.md))
            PrimaryButton(
                text = state.busy ?: stringResource(R.string.write_rewrite),
                onClick = viewModel::rewriteWithAi,
                enabled = state.busy == null && state.prompt.isNotBlank(),
                loading = state.busy != null,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.diagnostics.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.sm))
                GhostButton(
                    text = stringResource(R.string.write_ai_fix_diag),
                    onClick = viewModel::fixDiagnosticsWithAi,
                    enabled = state.busy == null && state.aiIndex.profiles.isNotEmpty(),
                    color = StudioColors.Orange,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric(totalBlocks.toString(), stringResource(R.string.write_metric_blocks))
                Metric(errors.toString(), stringResource(R.string.write_metric_errors), if (errors > 0) StudioColors.Red else StudioColors.Lime)
                Metric(warnings.toString(), stringResource(R.string.write_metric_warnings), if (warnings > 0) StudioColors.Orange else StudioColors.Lime)
                Metric(state.code.lineSequence().count().toString(), stringResource(R.string.write_metric_lines), StudioColors.Cyan)
            }
            CollapsibleSection(stringResource(R.string.section_about), key = "write_about") {
                Text(stringResource(R.string.write_rewrite_hint), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    "AUTOJS6 ${state.project.targetVersion} · RHINO 2.0+ · ${state.project.name}",
                    color = StudioColors.Faint,
                    style = StudioMono.label,
                )
            }
        }

        state.lastRewrite?.let { info ->
            Surface(
                color = StudioColors.Violet.copy(alpha = 0.08f),
                shape = RoundedCornerShape(StudioRadius.lg),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.write_ai_last_title),
                            color = StudioColors.Violet,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f),
                        )
                        GhostButton(stringResource(R.string.action_done), viewModel::clearRewriteInfo)
                    }
                    Text(info.summary, color = StudioColors.Text, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(Spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag(info.model, StudioColors.Cyan)
                        Tag(
                            stringResource(R.string.write_ai_diff, info.diff.added, info.diff.modified, info.diff.removed),
                            if (info.diff.hasChanges) StudioColors.Lime else StudioColors.Muted,
                        )
                        info.focusLabel?.let { Tag("只改：$it", StudioColors.Orange) }
                    }
                }
            }
        }

        focusBlock?.let { ref ->
            val title = BlockTreeOps.describe(ref.block).first
            Callout(stringResource(R.string.write_ai_focus, title), StudioColors.Orange) {
                GhostButton(stringResource(R.string.write_clear_focus), viewModel::clearAiFocus)
            }
        }

        Reveal(state.undoProject != null) {
            Callout(stringResource(R.string.write_undo_notice), StudioColors.Orange) {
                GhostButton(stringResource(R.string.action_undo), viewModel::undoAiRewrite, color = StudioColors.Orange)
                GhostButton(stringResource(R.string.action_keep), viewModel::dismissUndo)
            }
        }

        StudioCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.run_button),
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        if (state.mcp.connected) {
                            val toolName = state.run.toolName ?: stringResource(R.string.run_placeholder_hint)
                            stringResource(R.string.run_tool_label, toolName)
                        } else {
                            stringResource(R.string.run_placeholder_hint)
                        },
                        color = StudioColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            PrimaryButton(
                text = if (state.run.running) stringResource(R.string.run_running) else stringResource(R.string.run_button),
                onClick = viewModel::runScript,
                enabled = !state.run.running && state.code.isNotBlank() && state.busy == null,
                loading = state.run.running,
                modifier = Modifier.fillMaxWidth(),
            )
            val run = state.run
            if (run.output != null || run.error != null) {
                Spacer(Modifier.height(Spacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    run.toolName?.let { Tag(stringResource(R.string.run_tool_label, it), StudioColors.Cyan) }
                    if (run.savedOnly) Tag(stringResource(R.string.run_saved_only), StudioColors.Orange)
                    if (run.error != null) Tag(stringResource(R.string.run_error_label), StudioColors.Red)
                    Spacer(Modifier.weight(1f))
                    GhostButton(stringResource(R.string.run_clear), viewModel::clearRunResult)
                }
                Spacer(Modifier.height(Spacing.xs))
                Surface(
                    color = StudioColors.Bg,
                    shape = RoundedCornerShape(StudioRadius.md),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        run.error ?: run.output.orEmpty(),
                        color = if (run.error != null) StudioColors.Red else StudioColors.Cyan,
                        style = StudioMono.code,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        PreflightCard(
            state = state,
            notificationGranted = notificationGranted,
            onOpenAccessibility = onOpenAccessibility,
            onRequestCapture = onRequestCapture,
            onOpenOverlayPermission = onOpenOverlayPermission,
            onRequestNotification = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onPickSaf = onPickSaf,
        )

        StudioCard {
            CollapsibleSection(
                stringResource(R.string.write_flow_preview),
                caption = stringResource(R.string.write_top_level, state.project.root.size),
                key = "write_flow",
                initiallyExpanded = true,
            ) {
                if (state.project.root.isEmpty()) {
                    Text(stringResource(R.string.write_flow_empty), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        state.project.root.take(6).forEachIndexed { index, block -> MiniBlockRow(index, block) }
                    }
                    if (state.project.root.size > 6) {
                        Text(
                            stringResource(R.string.write_more_blocks, state.project.root.size - 6),
                            color = StudioColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = Spacing.sm),
                        )
                    }
                }
            }
            CollapsibleSection(
                stringResource(R.string.write_code_preview),
                caption = stringResource(R.string.write_code_caption),
                key = "write_code",
            ) {
                CodeViewer(
                    code = state.code,
                    lineBlocks = state.lineBlocks,
                    maxHeight = 220.dp,
                    onLineClick = { line ->
                        val blockId = state.lineBlocks.getOrNull(line - 1)
                        if (blockId != null) {
                            viewModel.setPanel(StudioPanel.BLOCKS)
                            viewModel.setBlockAiFocus(blockId)
                        }
                    },
                )
                Spacer(Modifier.height(Spacing.xs))
                GhostButton(stringResource(R.string.write_open_code), { showCodeViewer = true }, color = StudioColors.Cyan)
            }
        }

        DeviceRibbon(state.deviceSummary, state.native.accessibility)
        Spacer(Modifier.height(Spacing.md))
    }

    if (showCodeViewer) {
        CodeViewerDialog(
            code = state.code,
            lineBlocks = state.lineBlocks,
            highlightBlockId = state.focusBlockId,
            onLocateBlock = { blockId ->
                showCodeViewer = false
                viewModel.setPanel(StudioPanel.BLOCKS)
                viewModel.setBlockAiFocus(blockId)
            },
            onDismiss = { showCodeViewer = false },
        )
    }
}

@Composable
private fun PreflightCard(
    state: StudioUiState,
    notificationGranted: Boolean,
    onOpenAccessibility: () -> Unit,
    onRequestCapture: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onRequestNotification: () -> Unit,
    onPickSaf: () -> Unit,
) {
    val items = listOf(
        PreflightItem(stringResource(R.string.write_check_a11y), state.native.accessibility, stringResource(R.string.write_check_fix), onOpenAccessibility),
        PreflightItem(stringResource(R.string.write_check_projection), state.native.projection, stringResource(R.string.state_enabled), onRequestCapture),
        PreflightItem(stringResource(R.string.write_check_overlay), state.native.overlayPermission, stringResource(R.string.write_check_fix), onOpenOverlayPermission),
        PreflightItem(stringResource(R.string.write_check_notif), notificationGranted, stringResource(R.string.write_check_fix), onRequestNotification),
        PreflightItem(stringResource(R.string.write_check_saf), state.native.safFolder != null, stringResource(R.string.device_pick_folder), onPickSaf),
    )
    val ready = items.count { it.ok }
    StudioCard {
        CollapsibleSection(
            stringResource(R.string.write_check_title),
            caption = stringResource(R.string.write_check_caption, ready, items.size),
            key = "write_preflight",
            initiallyExpanded = ready < items.size,
        ) {
            items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(
                        ok = item.ok,
                        text = item.title,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.ok) {
                        Text(
                            stringResource(R.string.write_check_ready),
                            color = StudioColors.Lime,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    } else {
                        GhostButton(item.actionLabel, item.action, color = StudioColors.Cyan)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                stringResource(R.string.write_check_note),
                color = StudioColors.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private data class PreflightItem(
    val title: String,
    val ok: Boolean,
    val actionLabel: String,
    val action: () -> Unit,
)

@Composable
private fun MiniBlockRow(index: Int, block: Block) {
    val (title, detail, editable) = BlockTreeOps.describe(block)
    val color = when (index % 3) {
        1 -> StudioColors.Cyan
        2 -> StudioColors.Orange
        else -> StudioColors.Lime
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            (index + 1).toString().padStart(2, '0'),
            color = color,
            style = StudioMono.label,
            modifier = Modifier
                .background(color.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, color = StudioColors.Text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!editable) {
            Text(stringResource(R.string.blocks_readonly), color = StudioColors.Faint, style = StudioMono.label)
        }
    }
}

@Composable
private fun DeviceRibbon(summary: DeviceSummary, accessibility: Boolean) {
    val line = summary.line()
    val text = line.ifBlank {
        stringResource(
            R.string.write_device_offline,
            stringResource(if (accessibility) R.string.state_enabled else R.string.state_disabled),
        )
    }
    Text(text, color = StudioColors.Faint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
