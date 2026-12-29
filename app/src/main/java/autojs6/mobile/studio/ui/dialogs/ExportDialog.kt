package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.StudioSheet
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import kotlinx.coroutines.launch

private data class ExportMessage(val text: String, val isError: Boolean)

@Composable
fun ExportDialog(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onPickSaf: () -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<ExportMessage?>(null) }
    var working by remember { mutableStateOf(false) }

    StudioSheet(
        title = stringResource(R.string.export_title),
        onDismiss = onDismiss,
        tags = {
            Tag("EXPORT", StudioColors.Lime)
            Tag("SAF", StudioColors.Cyan)
        },
    ) {
        Text(viewModel.scriptFilename(), color = StudioColors.Cyan, style = StudioMono.code)
        Spacer(Modifier.height(Spacing.md))
        CollapsibleSection(stringResource(R.string.write_code_preview), key = "export_code") {
            CodeBlock(state.code, maxLines = 12)
        }
        CollapsibleSection(stringResource(R.string.section_about), key = "export_about") {
            Text(stringResource(R.string.export_hint), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(Spacing.sm))

        if (state.native.safFolder == null) {
            Callout(stringResource(R.string.export_no_saf), StudioColors.Orange) {
                GhostButton(stringResource(R.string.device_pick_folder), onPickSaf, color = StudioColors.Cyan)
            }
            Spacer(Modifier.height(Spacing.md))
        }

        PrimaryButton(
            text = stringResource(if (working) R.string.export_saving else R.string.export_save),
            onClick = {
                if (!working) {
                    working = true
                    message = null
                    scope.launch {
                        val result = viewModel.saveScriptToSaf()
                        message = result.fold(
                            onSuccess = { ExportMessage(context.getString(R.string.export_saved, it.toString()), false) },
                            onFailure = { ExportMessage(context.getString(R.string.export_save_failed, it.message.orEmpty()), true) },
                        )
                        working = false
                    }
                }
            },
            enabled = !working,
            loading = working,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.sm))
        GhostButton(
            text = if (state.run.running) stringResource(R.string.run_running) else stringResource(R.string.run_button),
            onClick = viewModel::runScript,
            enabled = !state.run.running && state.code.isNotBlank() && !working,
            color = StudioColors.Cyan,
            modifier = Modifier.fillMaxWidth(),
        )
        val run = state.run
        if (run.output != null || run.error != null) {
            Spacer(Modifier.height(Spacing.xs))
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
        Spacer(Modifier.height(Spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            GhostButton(stringResource(R.string.export_copy), {
                clipboard.setText(AnnotatedString(state.code))
                message = ExportMessage(context.getString(R.string.export_copied), false)
            })
            GhostButton(stringResource(R.string.export_library), {
                if (!working) {
                    working = true
                    scope.launch {
                        val result = viewModel.exportProjectJsonToSaf()
                        message = result.fold(
                            onSuccess = { ExportMessage(context.getString(R.string.export_library_done, it.toString()), false) },
                            onFailure = { ExportMessage(context.getString(R.string.export_library_failed, it.message.orEmpty()), true) },
                        )
                        working = false
                    }
                }
            }, enabled = !working)
            GhostButton(stringResource(R.string.action_cancel), onDismiss)
        }

        Reveal(message != null) {
            message?.let {
                Spacer(Modifier.height(Spacing.md))
                Callout(it.text, if (it.isError) StudioColors.Red else StudioColors.Cyan)
            }
        }
    }
}
