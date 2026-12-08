package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.store.NewProjectKind
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors

@Composable
fun ProjectsDialog(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
) {
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = StudioColors.Bg) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            "项目库",
                            color = StudioColors.Text,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "本机保存 · schemaVersion ${state.library.schemaVersion} · 自动备份",
                            color = StudioColors.Muted,
                            fontSize = 10.sp,
                        )
                    }
                    GhostButton("关闭", onDismiss)
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("＋ 空白项目", {
                        viewModel.newProject(NewProjectKind.BLANK)
                    }, color = StudioColors.Lime)
                    GhostButton("＋ 示例项目", {
                        viewModel.newProject(NewProjectKind.SAMPLE)
                    }, color = StudioColors.Cyan)
                    if (state.hasBackup) {
                        GhostButton("恢复备份", viewModel::restoreBackup, color = StudioColors.Orange)
                    }
                }
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.library.projects, key = { it.id }) { project ->
                        val active = project.id == state.library.activeProjectId
                        Surface(
                            color = if (active) StudioColors.Panel2 else StudioColors.Panel,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) StudioColors.Lime.copy(alpha = 0.5f) else StudioColors.Line,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(13.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        project.name,
                                        color = StudioColors.Text,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (active) Tag("当前", StudioColors.Lime)
                                }
                                Text(
                                    "${BlockTreeOps.countProjectBlocks(project)} 个积木 · ${project.id}",
                                    color = StudioColors.Muted,
                                    fontSize = 10.sp,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (!active) {
                                        ActionText("打开", StudioColors.Lime) {
                                            viewModel.switchProject(project.id)
                                        }
                                    }
                                    ActionText("重命名", StudioColors.Muted) {
                                        renameTarget = project
                                        renameText = project.name
                                    }
                                    ActionText("复制", StudioColors.Cyan) {
                                        viewModel.duplicateProject(project.id)
                                    }
                                    ActionText("删除", StudioColors.Red) {
                                        deleteTarget = project
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    "项目保存于应用私有目录 projects.json，并保留最近一次备份；API Key 与 MCP token 不进入项目库。",
                    color = StudioColors.Muted,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                )
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioColors.Panel,
            title = { Text("重命名项目", color = StudioColors.Text) },
            text = {
                StudioTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = "项目名称",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(target.id, renameText)
                    renameTarget = null
                }) { Text("保存", color = StudioColors.Lime) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消", color = StudioColors.Muted) }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = StudioColors.Panel,
            title = { Text("删除项目？", color = StudioColors.Text) },
            text = {
                Text(
                    "将删除“${target.name}”。删除后无法从当前项目库恢复；只有最近一次整库备份可能包含它。",
                    color = StudioColors.Muted,
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(target.id)
                    deleteTarget = null
                }) { Text("删除", color = StudioColors.Red) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", color = StudioColors.Muted) }
            },
        )
    }
}

@Composable
private fun ActionText(label: String, color: Color, onClick: () -> Unit) {
    Text(
        text = label,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}
