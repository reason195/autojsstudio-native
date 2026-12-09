package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.ai.AiSchemaValidator
import autojs6.mobile.studio.core.block.BlockMetadataCatalog
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.FieldKind
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.paramText
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.StudioSheet
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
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
    var error by remember(block.id) { mutableStateOf<String?>(null) }

    StudioSheet(
        title = meta.title,
        subtitle = meta.subtitle,
        onDismiss = onDismiss,
        tags = {
            Tag(meta.type.wireName, StudioColors.Cyan)
            Tag("${path.label()} #${index + 1}", StudioColors.Muted)
        },
    ) {
        if (meta.fields.isEmpty()) EmptyHint(stringResource(R.string.param_none))

        meta.fields.forEach { field ->
            StudioTextField(
                value = values[field.key].orEmpty(),
                onValueChange = { values[field.key] = it; error = null },
                label = field.label,
                placeholder = field.placeholder,
                keyboardType = if (field.kind == FieldKind.NUMBER) KeyboardType.Number else KeyboardType.Text,
                supportingText = field.helper.takeIf { it.isNotBlank() },
            )
            Spacer(Modifier.height(Spacing.sm))
        }

        Reveal(error != null) {
            error?.let {
                Callout(it, StudioColors.Red)
                Spacer(Modifier.height(Spacing.sm))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(
                text = stringResource(R.string.param_save),
                onClick = {
                    val validation = validate(block.type, meta.fields.map { it.key }, values.toMap())
                    if (validation.isSuccess) onSave(validation.getOrThrow())
                    else error = validation.exceptionOrNull()?.message
                },
                modifier = Modifier.weight(1f),
            )
            GhostButton(stringResource(R.string.action_cancel), onDismiss)
        }
        CollapsibleSection(stringResource(R.string.section_about), key = "param_about") {
            Text(stringResource(R.string.param_hint), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// Validation messages are domain errors surfaced verbatim; kept here unchanged to preserve behavior.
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
