package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.block.BlockMetadataCatalog
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockPathStep
import autojs6.mobile.studio.core.block.BlockSlot
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.GlyphButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius

/** Depth-based rail colors so nested slots read as distinct levels. */
private val railColors = listOf(StudioColors.Cyan, StudioColors.Violet, StudioColors.Orange, StudioColors.Lime)

private fun blockAccent(block: Block): Color {
    val name = BlockMetadataCatalog.of(block.type).category.name
    return when (name) {
        "CONTROL" -> StudioColors.Orange
        "READONLY" -> StudioColors.Muted
        else -> StudioColors.Lime
    }
}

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
            .padding(horizontal = Spacing.screenH, vertical = Spacing.screenV),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        SectionHeader(
            eyebrow = stringResource(R.string.blocks_eyebrow),
            title = stringResource(R.string.blocks_title),
            right = stringResource(R.string.blocks_count, total),
        )

        PrimaryButton(stringResource(R.string.blocks_add), { addTarget = BlockPath() }, modifier = Modifier.fillMaxWidth())

        if (state.project.root.isEmpty()) {
            StudioCard {
                EmptyState(
                    title = stringResource(R.string.blocks_empty_title),
                    message = stringResource(R.string.blocks_empty_message),
                    glyph = "▤",
                    actionText = stringResource(R.string.blocks_add),
                    onAction = { addTarget = BlockPath() },
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                BlockList(
                    path = BlockPath(),
                    blocks = state.project.root,
                    depth = 0,
                    viewModel = viewModel,
                    onEdit = onEdit,
                    onAddSlot = { addTarget = it },
                )
            }
        }

        if (state.project.modules.isNotEmpty()) {
            CollapsibleSection(stringResource(R.string.blocks_modules_title), key = "blocks_modules") {
                state.project.modules.forEach { module ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${module.name}(${module.params.orEmpty().joinToString(", ")})",
                            color = StudioColors.Cyan,
                            style = StudioMono.code,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(R.string.blocks_module_count, module.blocks.size),
                            color = StudioColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        CollapsibleSection(stringResource(R.string.section_about), key = "blocks_about") {
            Text(stringResource(R.string.blocks_footer), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(Spacing.md))
    }

    addTarget?.let { target ->
        AddBlockSheet(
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
        androidx.compose.runtime.key(block.id) {
            BlockCard(path, block, index, blocks.lastIndex, depth, viewModel, onEdit, onAddSlot)
        }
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
    val accent = blockAccent(block)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            color = StudioColors.Panel,
            shape = RoundedCornerShape(StudioRadius.lg),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                // Type color stripe
                Box(Modifier.width(4.dp).fillMaxHeight().background(accent.copy(alpha = 0.85f)))
                Column(Modifier.fillMaxWidth().padding(start = Spacing.md, end = Spacing.xs, top = Spacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (index + 1).toString().padStart(2, '0'),
                            color = accent,
                            style = StudioMono.label,
                            modifier = Modifier
                                .background(accent.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                        Spacer(Modifier.width(Spacing.md))
                        Column(Modifier.weight(1f)) {
                            Text(
                                title,
                                color = StudioColors.Text,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                detail,
                                color = StudioColors.Muted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!editable) {
                            Spacer(Modifier.width(Spacing.sm))
                            Tag(stringResource(R.string.blocks_readonly), StudioColors.Muted, modifier = Modifier.padding(end = Spacing.sm))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            block.type.wireName,
                            color = StudioColors.Faint,
                            style = StudioMono.label,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (editable) {
                            GlyphButton("✎", stringResource(R.string.action_edit), { onEdit(path, index, block) }, color = StudioColors.Lime)
                        }
                        OverflowMenu(
                            listOf(
                                MenuAction(stringResource(R.string.action_move_up), { viewModel.moveBlock(path, index, -1) }, enabled = index > 0),
                                MenuAction(stringResource(R.string.action_move_down), { viewModel.moveBlock(path, index, 1) }, enabled = index < lastIndex),
                                MenuAction(stringResource(R.string.action_duplicate), { viewModel.duplicateBlock(path, index) }),
                                MenuAction(stringResource(R.string.action_delete), { viewModel.deleteBlock(path, index) }, destructive = true),
                            ),
                        )
                    }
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
            val rail = railColors[depth % railColors.size]
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = Spacing.md)) {
                // Nesting rail
                Box(
                    Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(rail.copy(alpha = 0.45f), RoundedCornerShape(1.dp)),
                )
                Column(
                    Modifier.weight(1f).padding(start = Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("↳ ${slot.wireName}", color = rail, style = StudioMono.label)
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            stringResource(R.string.blocks_slot_items, children.size),
                            color = StudioColors.Faint,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            stringResource(R.string.action_add),
                            color = StudioColors.Lime,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .heightIn(min = Spacing.touch)
                                .clickable { onAddSlot(slotPath) }
                                .padding(horizontal = Spacing.md, vertical = 14.dp),
                        )
                    }
                    if (children.isEmpty()) {
                        Surface(
                            onClick = { onAddSlot(slotPath) },
                            color = Color.Transparent,
                            shape = RoundedCornerShape(StudioRadius.md),
                            border = BorderStroke(1.dp, StudioColors.Line),
                            modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.touch),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(R.string.blocks_slot_empty),
                                    color = StudioColors.Faint,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    } else {
                        BlockList(slotPath, children, depth + 1, viewModel, onEdit, onAddSlot)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddBlockSheet(
    path: BlockPath,
    onDismiss: () -> Unit,
    onSelect: (BlockType) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioColors.Panel,
    ) {
        Column(Modifier.padding(horizontal = Spacing.lg).navigationBarsPadding()) {
            Text(
                stringResource(R.string.blocks_add_to, path.label()),
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.blocks_add_hint),
                color = StudioColors.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(Spacing.md))
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                BlockMetadataCatalog.editableTypes.forEach { type ->
                    val meta = BlockMetadataCatalog.of(type)
                    Surface(
                        onClick = { onSelect(type) },
                        color = StudioColors.Panel2,
                        shape = RoundedCornerShape(StudioRadius.md),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = Spacing.md, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(meta.title, color = StudioColors.Text, style = MaterialTheme.typography.titleSmall)
                                Text(meta.subtitle, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(type.wireName, color = StudioColors.Cyan, style = StudioMono.label)
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
            GhostButton(stringResource(R.string.action_cancel), onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}
