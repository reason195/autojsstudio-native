package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private val prettyJson = Json { prettyPrint = true }

@Composable
fun ToolInvokeDialog(
    tool: McpTool,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var argsText by remember(tool.name) { mutableStateOf("{}") }
    var resultText by remember(tool.name) { mutableStateOf<String?>(null) }
    var errorText by remember(tool.name) { mutableStateOf<String?>(null) }
    var running by remember(tool.name) { mutableStateOf(false) }

    val schemaText = remember(tool.name) {
        runCatching {
            prettyJson.encodeToString(JsonObject.serializer(), tool.inputSchema)
        }.getOrDefault(tool.inputSchema.toString())
    }
    val nativeTool = tool.name.startsWith("native_")
    val scriptLike = !nativeTool && Regex(
        "(?:script.*(?:run|exec|execute)|(?:run|exec|execute).*script)",
        RegexOption.IGNORE_CASE,
    ).containsMatchIn(tool.name)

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
                    Tag(if (nativeTool) "NATIVE TOOL" else "MCP TOOL", if (nativeTool) StudioColors.Lime else StudioColors.Cyan)
                    if (scriptLike) Tag("脚本执行", StudioColors.Red)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    tool.name,
                    color = StudioColors.Text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    tool.description.ifBlank { "（无描述）" }.take(400),
                    color = StudioColors.Muted,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text("输入 schema", color = StudioColors.Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                CodeBlock(schemaText, maxLines = 10)
                Spacer(Modifier.height(10.dp))
                StudioTextField(
                    value = argsText,
                    onValueChange = { argsText = it },
                    label = "arguments (JSON object)",
                    singleLine = false,
                    minLines = 5,
                )
                if (scriptLike) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "这是脚本执行类工具。请确认参数里包含完整脚本正文与目标路径；缺少任一项时不要发送。调用结果只按 Bridge 返回展示。",
                        color = StudioColors.Red,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                }
                if (nativeTool) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "本机工具直接在本应用进程执行，不经过 MCP Bridge。无障碍/屏幕捕获/SAF 未授权时会返回明确错误。",
                        color = StudioColors.Lime,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = if (running) "调用中…" else "发送 tools/call",
                        enabled = !running,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!running) {
                                val parsed = runCatching {
                                    Json.parseToJsonElement(argsText) as? JsonObject
                                }.getOrNull()
                                if (parsed == null) {
                                    errorText = "arguments 必须是 JSON 对象。"
                                } else {
                                    running = true
                                    errorText = null
                                    resultText = null
                                    scope.launch {
                                        val result = runCatching { viewModel.invokeTool(tool, parsed) }
                                        result.onSuccess { resultText = it.toString() }
                                            .onFailure { errorText = it.message ?: "工具调用失败" }
                                        running = false
                                    }
                                }
                            }
                        },
                    )
                    GhostButton("关闭", onDismiss)
                }
                errorText?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = StudioColors.Red, fontSize = 11.sp, lineHeight = 16.sp)
                }
                resultText?.let {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("结果", color = StudioColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "复制",
                            color = StudioColors.Cyan,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clickable { clipboard.setText(AnnotatedString(it)) }
                                .padding(4.dp),
                        )
                    }
                    CodeBlock(it, maxLines = 14)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "工具描述、schema 与结果均来自不可信 Bridge，只按返回展示；token 不会写入项目或日志。",
                    color = StudioColors.Muted,
                    fontSize = 9.sp,
                )
            }
        }
    }
}
