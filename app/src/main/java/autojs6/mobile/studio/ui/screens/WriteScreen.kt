package autojs6.mobile.studio.ui.screens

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.mcp.DeviceSummary
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.ui.StudioPanel
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.Metric
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono

@Composable
fun WriteScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onOpenExport: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val totalBlocks = BlockTreeOps.countProjectBlocks(state.project)
    val errors = state.diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warnings = state.diagnostics.count { it.severity == DiagnosticSeverity.WARN }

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

        Reveal(state.undoProject != null) {
            Callout(stringResource(R.string.write_undo_notice), StudioColors.Orange) {
                GhostButton(stringResource(R.string.action_undo), viewModel::undoAiRewrite, color = StudioColors.Orange)
                GhostButton(stringResource(R.string.action_keep), viewModel::dismissUndo)
            }
        }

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
                CodeBlock(state.code, maxLines = 16)
            }
        }

        DeviceRibbon(state.deviceSummary, state.native.accessibility)
        Spacer(Modifier.height(Spacing.md))
    }
}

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
