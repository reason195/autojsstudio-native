package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CardTitle
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.StudioSheet
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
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
    val context = LocalContext.current
    var argsText by remember(tool.name) { mutableStateOf("{}") }
    var resultText by remember(tool.name) { mutableStateOf<String?>(null) }
    var errorText by remember(tool.name) { mutableStateOf<String?>(null) }
    var running by remember(tool.name) { mutableStateOf(false) }

    val schemaText = remember(tool.name) {
        runCatching { prettyJson.encodeToString(JsonObject.serializer(), tool.inputSchema) }
            .getOrDefault(tool.inputSchema.toString())
    }
    val nativeTool = tool.name.startsWith("native_")
    val scriptLike = !nativeTool && Regex(
        "(?:script.*(?:run|exec|execute)|(?:run|exec|execute).*script)",
        RegexOption.IGNORE_CASE,
    ).containsMatchIn(tool.name)

    StudioSheet(
        title = tool.name,
        subtitle = tool.description.ifBlank { stringResource(R.string.device_no_desc) }.take(400),
        onDismiss = onDismiss,
        tags = {
            Tag(if (nativeTool) "NATIVE TOOL" else "MCP TOOL", if (nativeTool) StudioColors.Lime else StudioColors.Cyan)
            if (scriptLike) Tag(stringResource(R.string.tool_script_exec), StudioColors.Red)
        },
    ) {
        CollapsibleSection(stringResource(R.string.tool_schema), key = "tool_schema_${tool.name}") {
            CodeBlock(schemaText, maxLines = 10)
        }
        Spacer(Modifier.height(Spacing.sm))
        StudioTextField(
            value = argsText,
            onValueChange = { argsText = it },
            label = "arguments (JSON object)",
            singleLine = false,
            minLines = 5,
        )
        if (scriptLike) {
            Spacer(Modifier.height(Spacing.sm))
            Callout(stringResource(R.string.tool_script_warning), StudioColors.Red)
        }
        if (nativeTool) {
            Spacer(Modifier.height(Spacing.sm))
            Callout(stringResource(R.string.tool_native_hint), StudioColors.Lime)
        }
        Spacer(Modifier.height(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(
                text = stringResource(if (running) R.string.tool_calling else R.string.tool_send),
                enabled = !running,
                loading = running,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (!running) {
                        val parsed = runCatching { Json.parseToJsonElement(argsText) as? JsonObject }.getOrNull()
                        if (parsed == null) {
                            errorText = context.getString(R.string.tool_args_invalid)
                        } else {
                            running = true
                            errorText = null
                            resultText = null
                            scope.launch {
                                runCatching { viewModel.invokeTool(tool, parsed) }
                                    .onSuccess { resultText = it.toString() }
                                    .onFailure { errorText = it.message ?: context.getString(R.string.tool_call_failed) }
                                running = false
                            }
                        }
                    }
                },
            )
            GhostButton(stringResource(R.string.tool_close), onDismiss)
        }
        Reveal(errorText != null) {
            errorText?.let {
                Spacer(Modifier.height(Spacing.md))
                Callout(it, StudioColors.Red)
            }
        }
        Reveal(resultText != null) {
            resultText?.let { result ->
                androidx.compose.foundation.layout.Column {
                    Spacer(Modifier.height(Spacing.md))
                    CardTitle(
                        stringResource(R.string.tool_result),
                        trailing = {
                            GhostButton(stringResource(R.string.export_copy), { clipboard.setText(AnnotatedString(result)) }, color = StudioColors.Cyan)
                        },
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    CodeBlock(result, maxLines = 14)
                }
            }
        }
        CollapsibleSection(stringResource(R.string.section_about), key = "tool_about") {
            Text(stringResource(R.string.tool_untrusted), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
