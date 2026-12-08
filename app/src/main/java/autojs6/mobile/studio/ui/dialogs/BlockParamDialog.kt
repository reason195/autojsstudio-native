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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import autojs6.mobile.studio.core.ai.AiSchemaValidator
import autojs6.mobile.studio.core.block.BlockMetadataCatalog
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.FieldKind
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.paramText
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

@Composable
fun BlockParamDialog(
    path: BlockPath,
    index: Int,
    block: Block,
    onDismiss: () -> Unit,
    onSave: (Map<String, JsonElement>) -> Unit,
) {
    val meta = BlockMetadataCatalog.of(block.type)
    val values = remember(block.id) {
        mutableStateMapOf<String, String>().apply {
            meta.fields.forEach { field -> this[field.key] = block.paramText(field.key) }
        }
    }
    var error by remember(block.id) { androidx.compose.runtime.mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = true)) {
        Surface(
            color = StudioColors.Panel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tag(meta.type.wireName, StudioColors.Cyan)
                    Tag("${path.label()} #${index + 1}", StudioColors.Muted)
                }
                Spacer(Modifier.height(8.dp))
                Text(meta.title, color = StudioColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(meta.subtitle, color = StudioColors.Muted, fontSize = 10.sp)
                Spacer(Modifier.height(12.dp))

                if (meta.fields.isEmpty()) {
                    Text("该积木没有可编辑参数。", color = StudioColors.Muted, fontSize = 12.sp)
                }

                meta.fields.forEach { field ->
                    StudioTextField(
                        value = values[field.key].orEmpty(),
                        onValueChange = { values[field.key] = it },
                        label = field.label,
                        placeholder = field.placeholder,
                        keyboardType = if (field.kind == FieldKind.NUMBER) KeyboardType.Number else KeyboardType.Text,
                        supportingText = field.helper.takeIf { it.isNotBlank() },
                    )
                    Spacer(Modifier.height(8.dp))
                }

                error?.let {
                    Text(it, color = StudioColors.Red, fontSize = 11.sp, lineHeight = 16.sp)
                    Spacer(Modifier.height(8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "保存参数",
                        onClick = {
                            val validation = validate(block.type, meta.fields.map { it.key }, values.toMap())
                            if (validation.isSuccess) {
                                onSave(validation.getOrThrow())
                            } else {
                                error = validation.exceptionOrNull()?.message
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton("取消", onDismiss)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "参数写入同一个 Project；不触发 MCP 或脚本执行。",
                    color = StudioColors.Muted,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

private fun validate(
    type: BlockType,
    fields: List<String>,
    values: Map<String, String>,
): Result<Map<String, JsonElement>> = runCatching {
    val params = linkedMapOf<String, JsonElement>()
    fields.forEach { key ->
        val raw = values[key].orEmpty().trim()
        if (raw.isEmpty()) return@forEach
        val metaField = BlockMetadataCatalog.of(type).fields.firstOrNull { it.key == key }
        if (metaField?.kind == FieldKind.NUMBER) {
            val number = raw.toDoubleOrNull()
                ?: throw IllegalArgumentException("${metaField.label} 必须是数字。")
            params[key] = JsonPrimitive(number)
        } else {
            params[key] = JsonPrimitive(raw)
        }
    }

    when (type) {
        BlockType.IF, BlockType.WHILE_GUARD -> {
            val condition = (params["condition"] as? JsonPrimitive)?.content.orEmpty()
            if (condition.isNotEmpty() && !AiSchemaValidator.isSafeCondition(condition)) {
                throw IllegalArgumentException("条件只能使用受限表达式：标识符、字面量、属性访问和布尔/比较/算术运算，不允许函数调用。")
            }
        }
        BlockType.FOR_OF -> {
            val item = (params["item"] as? JsonPrimitive)?.content.orEmpty()
            if (item.isNotEmpty() && !Regex("^[A-Za-z_$][A-Za-z0-9_$]{0,39}$").matches(item)) {
                throw IllegalArgumentException("循环变量必须是合法 JavaScript 标识符。")
            }
        }
        BlockType.INTENT -> {
            val url = (params["url"] as? JsonPrimitive)?.content.orEmpty()
            if (url.isNotEmpty() && !Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) {
                throw IllegalArgumentException("Intent URL 必须以 http:// 或 https:// 开头。")
            }
        }
        else -> Unit
    }

    if (type == BlockType.WHILE_GUARD) {
        val max = (params["max"] as? JsonPrimitive)?.content?.toDoubleOrNull()
        if (max != null && max !in 1.0..100.0) {
            throw IllegalArgumentException("最大次数必须在 1–100 之间。")
        }
        val interval = (params["interval"] as? JsonPrimitive)?.content?.toDoubleOrNull()
        if (interval != null && interval < 100) {
            throw IllegalArgumentException("循环间隔不能小于 100 ms。")
        }
    }

    params
}
