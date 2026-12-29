package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import autojs6.mobile.studio.core.model.ProjectTemplates
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.core.store.ProjectLibraryOps
import autojs6.mobile.studio.core.store.ProjectSnapshot
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsDialog(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onImportJson: () -> Unit,
    onDismiss: () -> Unit,
) {
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showTemplates by remember { mutableStateOf(false) }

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

                state.error?.takeIf { it.isNotBlank() }?.let { message ->
                    Callout(message, StudioColors.Red) {
                        GhostButton(stringResource(R.string.action_close), viewModel::clearError)
                    }
                    Spacer(Modifier.height(Spacing.sm))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    GhostButton(
                        stringResource(R.string.projects_new_blank),
                        { viewModel.newProject(NewProjectKind.BLANK) },
                        color = StudioColors.Lime,
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton(
                        stringResource(R.string.projects_new_sample),
                        { viewModel.newProject(NewProjectKind.SAMPLE) },
                        color = StudioColors.Cyan,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(Spacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    GhostButton(
                        stringResource(R.string.projects_templates),
                        { showTemplates = true },
                        color = StudioColors.Violet,
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton(
                        stringResource(R.string.projects_import),
                        onImportJson,
                        color = StudioColors.Cyan,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.hasBackup) {
                    Spacer(Modifier.height(Spacing.xs))
                    GhostButton(
                        stringResource(R.string.projects_restore),
                        viewModel::restoreBackup,
                        color = StudioColors.Orange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    stringResource(R.string.projects_import_hint),
                    color = StudioColors.Faint,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
                Spacer(Modifier.height(Spacing.sm))

                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(state.library.projects, key = { it.id }) { project ->
                        val active = project.id == state.library.activeProjectId
                        val snapshots = ProjectLibraryOps.snapshotsFor(state.library, project.id)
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
                                CollapsibleSection(
                                    title = stringResource(R.string.projects_snapshots, snapshots.size),
                                    caption = if (snapshots.isEmpty()) stringResource(R.string.projects_snapshot_empty) else null,
                                    key = "snapshots_${project.id}",
                                ) {
                                    if (snapshots.isEmpty()) {
                                        EmptyHint(stringResource(R.string.projects_snapshot_empty))
                                    } else {
                                        snapshots.asReversed().forEach { snapshot ->
                                            SnapshotRow(snapshot, project.id, viewModel)
                                        }
                                    }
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

    if (showTemplates) {
        TemplatePickerDialog(
            onDismiss = { showTemplates = false },
            onPick = { templateId ->
                viewModel.newProjectFromTemplate(templateId)
                showTemplates = false
            },
        )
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
private fun SnapshotRow(
    snapshot: ProjectSnapshot,
    projectId: String,
    viewModel: StudioViewModel,
) {
    val time = remember(snapshot.at) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(snapshot.at))
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(time, color = StudioColors.Text, style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.projects_snapshot_meta, BlockTreeOps.countProjectBlocks(snapshot.project)),
                color = StudioColors.Faint,
                style = StudioMono.label,
            )
        }
        GhostButton(
            stringResource(R.string.projects_snapshot_restore),
            { viewModel.restoreProjectSnapshot(projectId, snapshot) },
            color = StudioColors.Orange,
        )
    }
}

@Composable
private fun TemplatePickerDialog(
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioColors.Panel,
        shape = RoundedCornerShape(StudioRadius.xl),
        title = {
            Column {
                Text(stringResource(R.string.projects_template_title), color = StudioColors.Text)
                Text(
                    stringResource(R.string.projects_template_caption),
                    color = StudioColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                ProjectTemplates.all.forEach { template ->
                    Surface(
                        onClick = { onPick(template.id) },
                        color = StudioColors.Panel2,
                        shape = RoundedCornerShape(StudioRadius.md),
                        border = BorderStroke(1.dp, StudioColors.Line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(Spacing.md)) {
                            Text(template.title, color = StudioColors.Text, style = MaterialTheme.typography.titleSmall)
                            Text(template.subtitle, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.projects_snapshot_meta, BlockTreeOps.countProjectBlocks(template.project)),
                                color = StudioColors.Faint,
                                style = StudioMono.label,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = StudioColors.Muted) }
        },
    )
}

@Composable
private fun ActionText(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(Spacing.touch)) {
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
    }
}
