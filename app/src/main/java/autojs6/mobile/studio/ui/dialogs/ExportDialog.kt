package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors
import kotlinx.coroutines.launch

@Composable
fun ExportDialog(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onPickSaf: () -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = StudioColors.Panel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tag("EXPORT", StudioColors.Lime)
                    Tag("SAF", StudioColors.Cyan)
                }
                Spacer(Modifier.height(8.dp))
                Text("导出脚本", color = StudioColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    viewModel.scriptFilename(),
                    color = StudioColors.Cyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))
                CodeBlock(state.code, maxLines = 12)
                Spacer(Modifier.height(8.dp))
                Text(
                    "导出的是当前代码预览，未经目标 Rhino / AutoJs6 设备验证。导出动作不会触发 MCP、脚本执行或设备写入。",
                    color = StudioColors.Muted,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                )
                Spacer(Modifier.height(12.dp))

                if (state.native.safFolder == null) {
                    Text(
                        "尚未选择 SAF 工作区。请先选择一个目录，应用会持久化系统授予的 URI 权限，不使用 MANAGE_EXTERNAL_STORAGE。",
                        color = StudioColors.Orange,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    GhostButton("选择目录", onPickSaf, color = StudioColors.Cyan)
                    Spacer(Modifier.height(8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = if (working) "保存中…" else "保存到工作区",
                        onClick = {
                            if (!working) {
                                working = true
                                message = null
                                scope.launch {
                                    val result = viewModel.saveScriptToSaf()
                                    message = result.fold(
                                        onSuccess = { "已保存：$it" },
                                        onFailure = { "保存失败：${it.message}" },
                                    )
                                    working = false
                                }
                            }
                        },
                        enabled = !working,
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton("复制", {
                        clipboard.setText(AnnotatedString(state.code))
                        message = "代码已复制到剪贴板"
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("导出项目库 JSON", {
                        if (!working) {
                            working = true
                            scope.launch {
                                val result = viewModel.exportProjectJsonToSaf()
                                message = result.fold(
                                    onSuccess = { "项目库已导出：$it" },
                                    onFailure = { "导出失败：${it.message}" },
                                )
                                working = false
                            }
                        }
                    })
                    GhostButton("取消", onDismiss)
                }

                message?.let {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = StudioColors.Bg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioColors.Line),
                    ) {
                        Text(
                            it,
                            color = if (it.contains("失败")) StudioColors.Red else StudioColors.Cyan,
                            fontSize = 10.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}
