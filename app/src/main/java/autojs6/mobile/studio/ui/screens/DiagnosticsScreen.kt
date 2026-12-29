package autojs6.mobile.studio.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.fix.QuickFix
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.core.model.PluginState
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.CardTitle
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.Metric
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.dialogs.CodeViewerDialog
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioRadius

/** Mirrors CodeGen.GeneratedCode.blockIdAt: exact line first, then ±6 neighbouring lines. */
private fun blockIdAt(line: Int?, lineBlocks: List<String?>): String? {
    if (line == null) return null
    val index = line - 1
    if (index in lineBlocks.indices && lineBlocks[index] != null) return lineBlocks[index]
    for (delta in 1..6) {
        val before = index - delta
        if (before in lineBlocks.indices && lineBlocks[before] != null) return lineBlocks[before]
        val after = index + delta
        if (after in lineBlocks.indices && lineBlocks[after] != null) return lineBlocks[after]
    }
    return null
}

@Composable
fun DiagnosticsScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onLocateBlock: (String) -> Unit,
    onOpenBlocks: () -> Unit,
    onRun: () -> Unit,
) {
    val errors = state.diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warnings = state.diagnostics.count { it.severity == DiagnosticSeverity.WARN }
    val plugins = listOf(
        "OCR" to state.plugins.ocr,
        "OpenCV" to state.plugins.opencv,
        "Barcode" to state.plugins.barcode,
        "YOLO" to state.plugins.yolo,
        "Flow" to state.plugins.flow,
        "Mail" to state.plugins.mail,
        "Docs" to state.plugins.docs,
    )
    // (line, blockId) for the code viewer dialog; null means closed.
    var viewerTarget by remember { mutableStateOf<Pair<Int?, String?>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenH, vertical = Spacing.screenV),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        SectionHeader(
            eyebrow = stringResource(R.string.diag_eyebrow),
            title = stringResource(R.string.diag_title),
            right = stringResource(R.string.diag_right),
        )

        StudioCard {
            CardTitle(
                title = stringResource(R.string.diag_run_title),
                trailing = {
                    if (state.run.running) Tag(stringResource(R.string.run_running), StudioColors.Cyan)
                },
            )
            Spacer(Modifier.height(Spacing.sm))
            PrimaryButton(
                text = if (state.run.running) stringResource(R.string.run_running) else stringResource(R.string.run_button),
                onClick = onRun,
                enabled = !state.run.running && state.code.isNotBlank() && state.busy == null,
                loading = state.run.running,
                modifier = Modifier.fillMaxWidth(),
            )
            val run = state.run
            if (run.output != null || run.error != null) {
                Spacer(Modifier.height(Spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    run.toolName?.let { Tag(stringResource(R.string.run_tool_label, it), StudioColors.Cyan) }
                    if (run.savedOnly) Tag(stringResource(R.string.run_saved_only), StudioColors.Orange)
                    if (run.error != null) Tag(stringResource(R.string.run_error_label), StudioColors.Red)
                    Spacer(Modifier.weight(1f))
                    GhostButton(stringResource(R.string.run_clear), viewModel::clearRunResult)
                }
                Spacer(Modifier.height(Spacing.xs))
                CodeBlock(run.error ?: run.output.orEmpty(), maxLines = 14)
            }
        }

        StudioCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric(errors.toString(), "ERROR", if (errors > 0) StudioColors.Red else StudioColors.Lime)
                Metric(warnings.toString(), "WARN", if (warnings > 0) StudioColors.Orange else StudioColors.Lime)
                Metric(state.diagnostics.size.toString(), stringResource(R.string.diag_total), StudioColors.Cyan)
                Metric(
                    plugins.count { it.second == PluginState.AVAILABLE }.toString(),
                    stringResource(R.string.diag_plugins_available),
                    StudioColors.Lime,
                )
            }
            CollapsibleSection(stringResource(R.string.section_about), key = "diag_about") {
                EmptyHint(stringResource(R.string.diag_scope_hint))
            }
            CollapsibleSection(
                stringResource(R.string.diag_plugins_title),
                caption = stringResource(R.string.diag_plugins_available) + " " + plugins.count { it.second == PluginState.AVAILABLE } + "/" + plugins.size,
                key = "diag_plugins",
            ) {
                plugins.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { (name, status) ->
                            Row(Modifier.weight(1f)) {
                                Tag(
                                    text = "$name ${stringResource(pluginLabel(status))}",
                                    color = when (status) {
                                        PluginState.AVAILABLE -> StudioColors.Lime
                                        PluginState.MISSING -> StudioColors.Red
                                        PluginState.UNKNOWN -> StudioColors.Muted
                                    },
                                )
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.diag_plugins_unknown_hint),
                    color = StudioColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (state.diagnostics.isEmpty()) {
            StudioCard {
                EmptyState(
                    title = stringResource(R.string.diag_clean_title),
                    message = stringResource(R.string.diag_clean_message),
                    glyph = "✓",
                    actionText = stringResource(R.string.write_open_blocks),
                    onAction = onOpenBlocks,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.diag_title),
                    color = StudioColors.Faint,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f),
                )
                if (state.aiIndex.profiles.isNotEmpty()) {
                    GhostButton(
                        stringResource(R.string.diag_ai_fix),
                        viewModel::fixDiagnosticsWithAi,
                        enabled = state.busy == null,
                        color = StudioColors.Orange,
                    )
                }
            }
            state.diagnostics.forEach { diagnostic ->
                DiagnosticCard(
                    diagnostic = diagnostic,
                    state = state,
                    blockId = blockIdAt(diagnostic.line, state.lineBlocks),
                    onLocateBlock = onLocateBlock,
                    onShowLine = { line, blockId -> viewerTarget = line to blockId },
                    onApplyFix = { viewModel.applyDiagnosticFix(diagnostic) },
                    onAiFix = viewModel::fixDiagnosticsWithAi,
                )
            }
        }

        Spacer(Modifier.height(Spacing.md))
    }

    viewerTarget?.let { (line, blockId) ->
        CodeViewerDialog(
            code = state.code,
            lineBlocks = state.lineBlocks,
            highlightBlockId = blockId,
            initialLine = line,
            onLocateBlock = { target ->
                viewerTarget = null
                onLocateBlock(target)
            },
            onDismiss = { viewerTarget = null },
        )
    }
}

@Composable
private fun DiagnosticCard(
    diagnostic: Diagnostic,
    state: StudioUiState,
    blockId: String?,
    onLocateBlock: (String) -> Unit,
    onShowLine: (Int?, String?) -> Unit,
    onApplyFix: () -> Unit,
    onAiFix: () -> Unit,
) {
    val color = if (diagnostic.severity == DiagnosticSeverity.ERROR) StudioColors.Red else StudioColors.Orange
    val fix = diagnostic.fix
    val canQuickFix = QuickFix.canFix(diagnostic)
    Surface(
        color = StudioColors.Panel,
        shape = RoundedCornerShape(StudioRadius.lg),
        border = BorderStroke(1.dp, color.copy(alpha = 0.30f)),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(color))
            Column(Modifier.fillMaxWidth().padding(Spacing.md)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Tag(diagnostic.severity.name, color)
                    Tag(diagnostic.code, StudioColors.Muted)
                    if (diagnostic.line != null) Tag("L${diagnostic.line}", StudioColors.Cyan)
                }
                Spacer(Modifier.height(Spacing.sm))
                Text(diagnostic.message, color = StudioColors.Text, style = MaterialTheme.typography.bodyMedium)
                if (!fix.isNullOrBlank()) {
                    CollapsibleSection(stringResource(R.string.diag_fix), key = "fix_${diagnostic.code}_${diagnostic.line}_${diagnostic.message.hashCode()}") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(color.copy(alpha = 0.06f), RoundedCornerShape(StudioRadius.sm))
                                .padding(Spacing.sm),
                        ) {
                            Text(fix, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    Spacer(Modifier.height(Spacing.xs))
                }
                if (diagnostic.line != null && blockId == null) {
                    Text(
                        stringResource(R.string.diag_no_position),
                        color = StudioColors.Faint,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.height(Spacing.xs))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    GhostButton(
                        stringResource(R.string.diag_locate),
                        { blockId?.let(onLocateBlock) },
                        enabled = blockId != null,
                        color = StudioColors.Cyan,
                    )
                    GhostButton(
                        stringResource(R.string.diag_locate_line),
                        { onShowLine(diagnostic.line, blockId) },
                        enabled = diagnostic.line != null,
                        color = StudioColors.Cyan,
                    )
                }
                if (canQuickFix || state.aiIndex.profiles.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (canQuickFix) {
                            GhostButton(
                                stringResource(R.string.diag_apply_fix),
                                onApplyFix,
                                color = StudioColors.Lime,
                            )
                        }
                        if (state.aiIndex.profiles.isNotEmpty()) {
                            GhostButton(
                                stringResource(R.string.diag_ai_fix),
                                onAiFix,
                                enabled = state.busy == null,
                                color = StudioColors.Orange,
                            )
                        }
                    }
                }
            }
        }
    }
}

@StringRes
private fun pluginLabel(state: PluginState): Int = when (state) {
    PluginState.AVAILABLE -> R.string.plugin_available
    PluginState.MISSING -> R.string.plugin_missing
    PluginState.UNKNOWN -> R.string.plugin_unknown
}
