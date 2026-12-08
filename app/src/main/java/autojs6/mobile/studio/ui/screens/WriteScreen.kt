package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.mcp.DeviceSummary
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.ui.StudioPanel
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.Metric
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors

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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            eyebrow = "01 / 生成",
            title = "把一句话变成可校对流程",
            right = state.project.name,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tag("AUTOJS6 ${state.project.targetVersion}", StudioColors.Lime)
            Tag("RHINO 2.0+", StudioColors.Cyan)
            Tag("$totalBlocks BLOCKS", StudioColors.Muted)
            if (state.undoProject != null) Tag("可撤销", StudioColors.Orange)
        }

        StudioCard {
            Text(
                "自然语言编排",
                color = StudioColors.Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(8.dp))
            StudioTextField(
                value = state.prompt,
                onValueChange = viewModel::setPrompt,
                placeholder = "描述要完成的设备操作…",
                singleLine = false,
                minLines = 3,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PrimaryButton(
                    text = if (state.busy == null) "AI 改写当前项目" else state.busy,
                    onClick = viewModel::rewriteWithAi,
                    enabled = state.busy == null && state.prompt.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
                if (state.busy != null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = StudioColors.Lime,
                        strokeWidth = 2.dp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "请求只发送到你配置的默认 OpenAI 兼容服务；输出必须通过严格 Block schema，失败不会替换当前项目。",
                color = StudioColors.Muted,
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )
        }

        if (state.undoProject != null) {
            Surface(
                color = StudioColors.Orange.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioColors.Orange.copy(alpha = 0.3f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "AI 已替换当前项目，可撤销。",
                        color = StudioColors.Orange,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton("撤销", viewModel::undoAiRewrite, color = StudioColors.Orange)
                    Spacer(Modifier.width(6.dp))
                    GhostButton("保留", viewModel::dismissUndo)
                }
            }
        }

        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Metric(totalBlocks.toString(), "积木")
                Metric(errors.toString(), "错误", if (errors > 0) StudioColors.Red else StudioColors.Lime)
                Metric(warnings.toString(), "警告", if (warnings > 0) StudioColors.Orange else StudioColors.Lime)
                Metric(state.code.lineSequence().count().toString(), "代码行", StudioColors.Cyan)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("项目库", onOpenProjects)
                GhostButton("AI 设置", onOpenAiSettings)
                GhostButton("打开积木", { viewModel.setPanel(StudioPanel.BLOCKS) })
            }
        }

        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("流程预览", fontWeight = FontWeight.Bold, color = StudioColors.Text, fontSize = 14.sp)
                Text("${state.project.root.size} 个顶层积木", color = StudioColors.Muted, fontSize = 10.sp)
            }
            Spacer(Modifier.height(10.dp))
            if (state.project.root.isEmpty()) {
                Text(
                    "空项目。到“积木”页添加第一个积木，或让 AI 生成。",
                    color = StudioColors.Muted,
                    fontSize = 12.sp,
                )
            } else {
                state.project.root.take(6).forEachIndexed { index, block ->
                    MiniBlockRow(index, block)
                    if (index < minOf(state.project.root.lastIndex, 5)) {
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (state.project.root.size > 6) {
                    Text(
                        "还有 ${state.project.root.size - 6} 个积木…",
                        color = StudioColors.Muted,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("AutoJs6 代码预览", fontWeight = FontWeight.Bold, color = StudioColors.Text, fontSize = 14.sp)
                    Text(
                        "生成结果，未经目标 Rhino 真机验证",
                        color = StudioColors.Muted,
                        fontSize = 10.sp,
                    )
                }
                Tag("JS", StudioColors.Cyan)
            }
            Spacer(Modifier.height(10.dp))
            CodeBlock(state.code, maxLines = 16)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("复制代码", {
                    clipboard.setText(AnnotatedString(state.code))
                })
                GhostButton("导出 / 保存", onOpenExport, color = StudioColors.Lime)
            }
        }

        if (state.aiIndex.profiles.isEmpty()) {
            Surface(
                color = StudioColors.Cyan.copy(alpha = 0.07f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioColors.Cyan.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "还没有 AI 服务。配置后即可用一句话改写积木；密钥保存在 Android Keystore 加密存储中。",
                        color = StudioColors.Cyan,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    GhostButton("配置", onOpenAiSettings, color = StudioColors.Cyan)
                }
            }
        }

        DeviceRibbon(state.deviceSummary, state.native.accessibility)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MiniBlockRow(index: Int, block: Block) {
    val (title, detail, editable) = BlockTreeOps.describe(block)
    val color = when {
        index % 3 == 1 -> StudioColors.Cyan
        index % 3 == 2 -> StudioColors.Orange
        else -> StudioColors.Lime
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
        ) {
            Text(
                (index + 1).toString().padStart(2, '0'),
                color = color,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = StudioColors.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                color = StudioColors.Muted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            if (editable) "可编" else "只读",
            color = StudioColors.Muted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun DeviceRibbon(summary: DeviceSummary, accessibility: Boolean) {
    val line = summary.line()
    Surface(
        color = StudioColors.Panel2,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (line.isBlank()) "设备：未连接 MCP Bridge · 本机无障碍${if (accessibility) "已启用" else "未启用"}"
                else line,
                color = StudioColors.Muted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
