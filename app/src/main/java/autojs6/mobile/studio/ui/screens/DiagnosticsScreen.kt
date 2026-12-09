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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.core.model.PluginState
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.Metric
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioRadius

@Composable
fun DiagnosticsScreen(state: StudioUiState) {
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
                )
            }
        } else {
            state.diagnostics.forEach { diagnostic ->
                val color = if (diagnostic.severity == DiagnosticSeverity.ERROR) StudioColors.Red else StudioColors.Orange
                val fix = diagnostic.fix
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
                                CollapsibleSection(stringResource(R.string.diag_fix), key = "fix_${diagnostic.code}_${diagnostic.line}") {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(color.copy(alpha = 0.06f), RoundedCornerShape(StudioRadius.sm))
                                        .padding(Spacing.sm),
                                ) {
                                    Text(fix, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                                }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.md))
    }
}

@StringRes
private fun pluginLabel(state: PluginState): Int = when (state) {
    PluginState.AVAILABLE -> R.string.plugin_available
    PluginState.MISSING -> R.string.plugin_missing
    PluginState.UNKNOWN -> R.string.plugin_unknown
}
