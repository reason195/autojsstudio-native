package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import autojs6.mobile.studio.R
import autojs6.mobile.studio.ui.components.CodeViewer
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors

/**
 * Full-screen generated-code viewer with line numbers, search and jump.
 * Clicking a line reports the owning block id through [onLocateBlock].
 */
@Composable
fun CodeViewerDialog(
    code: String,
    lineBlocks: List<String?>,
    onLocateBlock: (String) -> Unit,
    onDismiss: () -> Unit,
    highlightBlockId: String? = null,
    initialLine: Int? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = StudioColors.Bg) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(Spacing.md),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.codeviewer_title),
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            stringResource(R.string.codeviewer_hint),
                            color = StudioColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    GhostButton(stringResource(R.string.tool_close), onDismiss)
                }
                Spacer(Modifier.height(Spacing.md))
                CodeViewer(
                    code = code,
                    lineBlocks = lineBlocks,
                    highlightBlockId = highlightBlockId,
                    initialLine = initialLine,
                    onLineClick = { line ->
                        val blockId = lineBlocks.getOrNull(line - 1) ?: lineBlocks.getOrNull(line)
                        if (blockId != null) onLocateBlock(blockId)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
