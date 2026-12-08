package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import autojs6.mobile.studio.core.block.BlockMetadataCatalog
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockPathStep
import autojs6.mobile.studio.core.block.BlockSlot
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors

@Composable
fun BlocksScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onEdit: (BlockPath, Int, Block) -> Unit,
) {
    var addTarget by remember { mutableStateOf<BlockPath?>(null) }
    val total = BlockTreeOps.countProjectBlocks(state.project)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            eyebrow = "02 / 积木",
            title = "主流程",
            right = "$total 个积木 · 即时重算",
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("＋ 添加积木", { addTarget = BlockPath() }, color = StudioColors.Lime)
            Tag("根路径", StudioColors.Cyan)
            Tag("嵌套槽位可编辑", StudioColors.Muted)
        }

        if (state.project.root.isEmpty()) {
            StudioCard {
                Text("流程还是空的", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "添加“等待无障碍服务”作为第一块，或者回到生成页让 AI 改写。",
                    color = StudioColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        } else {
            BlockList(
                path = BlockPath(),
                blocks = state.project.root,
                depth = 0,
                viewModel = viewModel,
                onEdit = onEdit,
                onAddSlot = { addTarget = it },
            )
        }

        if (state.project.modules.isNotEmpty()) {
            StudioCard {
                Text("模块（本版只读展示）", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                state.project.modules.forEach { module ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${module.name}(${module.params.orEmpty().joinToString(", ")})",
                            color = StudioColors.Cyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                        Text(
                            "${module.blocks.size} 个积木",
                            color = StudioColors.Muted,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }

        Surface(
            color = StudioColors.Panel2,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Text(
                "积木编辑只修改本地 Project；不会连接设备、不会运行脚本。代码预览由同一 Project 派生。",
                color = StudioColors.Muted,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(12.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    addTarget?.let { target ->
        AddBlockDialog(
            path = target,
            onDismiss = { addTarget = null },
            onSelect = { type ->
                viewModel.addBlock(target, type)
                addTarget = null
            },
        )
    }
}

@Composable
private fun BlockList(
    path: BlockPath,
    blocks: List<Block>,
    depth: Int,
    viewModel: StudioViewModel,
    onEdit: (BlockPath, Int, Block) -> Unit,
    onAddSlot: (BlockPath) -> Unit,
) {
    blocks.forEachIndexed { index, block ->
        BlockCard(
            path = path,
            block = block,
            index = index,
            lastIndex = blocks.lastIndex,
            depth = depth,
            viewModel = viewModel,
            onEdit = onEdit,
            onAddSlot = onAddSlot,
        )
    }
}

@Composable
private fun BlockCard(
    path: BlockPath,
    block: Block,
    index: Int,
    lastIndex: Int,
    depth: Int,
    viewModel: StudioViewModel,
    onEdit: (BlockPath, Int, Block) -> Unit,
    onAddSlot: (BlockPath) -> Unit,
) {
    val meta = BlockMetadataCatalog.of(block.type)
    val (title, detail, editable) = BlockTreeOps.describe(block)
    val color = when {
        meta.category.name == "CONTROL" -> StudioColors.Orange
        meta.category.name == "READONLY" -> StudioColors.Muted
        index % 3 == 1 -> StudioColors.Cyan
        else -> StudioColors.Lime
    }

    Column(modifier = Modifier.padding(start = (depth * 12).dp)) {
        Surface(
            color = StudioColors.Panel,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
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
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            detail,
                            color = StudioColors.Muted,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Tag(
                        if (editable) "可编" else "只读",
                        if (editable) StudioColors.Lime else StudioColors.Muted,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TinyAction("↑", enabled = index > 0) { viewModel.moveBlock(path, index, -1) }
                    TinyAction("↓", enabled = index < lastIndex) { viewModel.moveBlock(path, index, 1) }
                    TinyAction("⧉", enabled = true) { viewModel.duplicateBlock(path, index) }
                    if (editable) {
                        TinyAction("✎", enabled = true) { onEdit(path, index, block) }
                    }
                    TinyAction("✕", enabled = true, color = StudioColors.Red) {
                        viewModel.deleteBlock(path, index)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        block.type.wireName,
                        color = StudioColors.Muted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        meta.slots.forEach { slot ->
            val slotPath = path.child(BlockPathStep(block.id, slot))
            val children = when (slot) {
                BlockSlot.BODY -> block.body.orEmpty()
                BlockSlot.ELSE -> block.elseBlocks.orEmpty()
                BlockSlot.CATCH -> block.catchBlocks.orEmpty()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ((depth + 1) * 12).dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "↳ ${slot.wireName}",
                    color = StudioColors.Cyan,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "＋ 添加",
                    color = StudioColors.Lime,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onAddSlot(slotPath) }
                        .padding(4.dp),
                )
                Spacer(Modifier.weight(1f))
                Text("${children.size} 项", color = StudioColors.Muted, fontSize = 9.sp)
            }
            if (children.isEmpty()) {
                Box(
                    modifier = Modifier
                        .padding(start = ((depth + 2) * 12).dp)
                        .fillMaxWidth()
                        .height(1.dp),
                )
            } else {
                BlockList(
                    path = slotPath,
                    blocks = children,
                    depth = depth + 1,
                    viewModel = viewModel,
                    onEdit = onEdit,
                    onAddSlot = onAddSlot,
                )
            }
        }
    }
}

@Composable
private fun TinyAction(
    label: String,
    enabled: Boolean,
    color: Color = StudioColors.Muted,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = if (enabled) color else StudioColors.Line,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun AddBlockDialog(
    path: BlockPath,
    onDismiss: () -> Unit,
    onSelect: (BlockType) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = true)) {
        Surface(
            color = StudioColors.Panel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("添加到 ${path.label()}", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "仅列出可编辑类型；视觉/插件积木保持只读，避免静默丢参数。",
                    color = StudioColors.Muted,
                    fontSize = 10.sp,
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    BlockMetadataCatalog.editableTypes.forEach { type ->
                        val meta = BlockMetadataCatalog.of(type)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(type) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(meta.title, color = StudioColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(meta.subtitle, color = StudioColors.Muted, fontSize = 10.sp)
                            }
                            Text(
                                type.wireName,
                                color = StudioColors.Cyan,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                GhostButton("取消", onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
