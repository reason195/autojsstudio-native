package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius

@Composable
fun ProjectsDialog(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
) {
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = StudioColors.Bg) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(Spacing.lg),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.projects_title), color = StudioColors.Text, style = MaterialTheme.typography.headlineMedium)
                        Text(
                            stringResource(R.string.projects_caption, state.library.schemaVersion),
                            color = StudioColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    GhostButton(stringResource(R.string.tool_close), onDismiss)
                }
                Spacer(Modifier.height(Spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    GhostButton(stringResource(R.string.projects_new_blank), { viewModel.newProject(NewProjectKind.BLANK) }, color = StudioColors.Lime)
                    GhostButton(stringResource(R.string.projects_new_sample), { viewModel.newProject(NewProjectKind.SAMPLE) }, color = StudioColors.Cyan)
                    if (state.hasBackup) {
                        GhostButton(stringResource(R.string.projects_restore), viewModel::restoreBackup, color = StudioColors.Orange)
                    }
                }
                Spacer(Modifier.height(Spacing.md))

                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(state.library.projects, key = { it.id }) { project ->
                        val active = project.id == state.library.activeProjectId
                        Surface(
                            color = if (active) StudioColors.Panel2 else StudioColors.Panel,
                            shape = RoundedCornerShape(StudioRadius.lg),
                            border = BorderStroke(1.dp, if (active) StudioColors.Lime.copy(alpha = 0.5f) else StudioColors.Line),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(start = Spacing.md, end = Spacing.md, top = Spacing.md, bottom = Spacing.xs)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        project.name,
                                        color = StudioColors.Text,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (active) Tag(stringResource(R.string.projects_current), StudioColors.Lime)
                                }
                                Text(
                                    stringResource(R.string.projects_meta, BlockTreeOps.countProjectBlocks(project), project.id),
                                    color = StudioColors.Faint,
                                    style = StudioMono.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row {
                                    if (!active) {
                                        ActionText(stringResource(R.string.projects_open), StudioColors.Lime) { viewModel.switchProject(project.id) }
                                    }
                                    ActionText(stringResource(R.string.projects_rename), StudioColors.Muted) {
                                        renameTarget = project
                                        renameText = project.name
                                    }
                                    ActionText(stringResource(R.string.projects_duplicate), StudioColors.Cyan) { viewModel.duplicateProject(project.id) }
                                    ActionText(stringResource(R.string.projects_delete), StudioColors.Red) { deleteTarget = project }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Spacing.sm))
                Text(stringResource(R.string.projects_footer), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioColors.Panel,
            shape = RoundedCornerShape(StudioRadius.xl),
            title = { Text(stringResource(R.string.projects_rename_title), color = StudioColors.Text) },
            text = {
                StudioTextField(value = renameText, onValueChange = { renameText = it }, label = stringResource(R.string.projects_name_label))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(target.id, renameText)
                    renameTarget = null
                }) { Text(stringResource(R.string.projects_save), color = StudioColors.Lime) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.action_cancel), color = StudioColors.Muted) }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = StudioColors.Panel,
            shape = RoundedCornerShape(StudioRadius.xl),
            title = { Text(stringResource(R.string.projects_delete_title), color = StudioColors.Text) },
            text = {
                Text(
                    stringResource(R.string.projects_delete_message, target.name),
                    color = StudioColors.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(target.id)
                    deleteTarget = null
                }) { Text(stringResource(R.string.projects_delete), color = StudioColors.Red) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.action_cancel), color = StudioColors.Muted) }
            },
        )
    }
}

@Composable
private fun ActionText(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(Spacing.touch)) {
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
    }
}
