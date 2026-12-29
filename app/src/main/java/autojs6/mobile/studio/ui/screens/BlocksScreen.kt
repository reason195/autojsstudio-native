package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.block.BlockCategory
import autojs6.mobile.studio.core.block.BlockMetadataCatalog
import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockPathStep
import autojs6.mobile.studio.core.block.BlockSlot
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.ui.StudioPanel
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.GlyphButton
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.dialogs.CodeViewerDialog
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius
import kotlin.math.roundToInt

/** Depth-based rail colors so nested slots read as distinct levels. */
private val railColors = listOf(StudioColors.Cyan, StudioColors.Violet, StudioColors.Orange, StudioColors.Lime)

private fun blockAccent(block: Block): Color = when (BlockMetadataCatalog.of(block.type).category) {
    BlockCategory.CONTROL -> StudioColors.Orange
    BlockCategory.READONLY -> StudioColors.Muted
    else -> StudioColors.Lime
}

private fun subtreeIds(block: Block): Set<String> = buildSet {
    add(block.id)
    block.body.orEmpty().forEach { addAll(subtreeIds(it)) }
    block.elseBlocks.orEmpty().forEach { addAll(subtreeIds(it)) }
    block.catchBlocks.orEmpty().forEach { addAll(subtreeIds(it)) }
}

private class BlockCallbacks(
    val onEdit: (BlockPath, Int, Block) -> Unit,
    val onAddSlot: (BlockPath) -> Unit,
    val onMoveTo: (BlockPath, Int, Int) -> Unit,
    val onPaste: (BlockPath, Int?) -> Unit,
    val onOpenCode: (String) -> Unit,
)

@Composable
fun BlocksScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onEdit: (BlockPath, Int, Block) -> Unit,
) {
    var addTarget by remember { mutableStateOf<BlockPath?>(null) }
    var recentTypes by remember { mutableStateOf<List<BlockType>>(emptyList()) }
    var showCodeViewer by rememberSaveable { mutableStateOf(false) }
    var viewerHighlight by rememberSaveable { mutableStateOf<String?>(null) }
    val total = BlockTreeOps.countProjectBlocks(state.project)
    val callbacks = BlockCallbacks(
        onEdit = onEdit,
        onAddSlot = { addTarget = it },
        onMoveTo = { path, from, to -> viewModel.moveBlockTo(path, from, to) },
        onPaste = { path, at -> viewModel.pasteBlocks(path, at) },
        onOpenCode = { blockId ->
            viewerHighlight = blockId
            showCodeViewer = true
        },
    )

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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryButton(stringResource(R.string.blocks_add), { addTarget = BlockPath() }, modifier = Modifier.weight(1f))
            if (state.recording) {
                GhostButton(
                    stringResource(R.string.blocks_record_stop, state.recordedCount),
                    viewModel::stopRecording,
                    color = StudioColors.Red,
                )
                GhostButton(
                    stringResource(R.string.blocks_record_cancel),
                    viewModel::cancelRecording,
                    color = StudioColors.Muted,
                )
            } else {
                GhostButton(
                    stringResource(R.string.blocks_record_start),
                    viewModel::startRecording,
                    color = StudioColors.Cyan,
                )
            }
            if (state.lastRecording != null && state.canUndo) {
                GhostButton(
                    stringResource(R.string.blocks_record_undo),
                    viewModel::undoLastRecording,
                    color = StudioColors.Orange,
                )
            }
            if (state.copiedBlocks.isNotEmpty()) {
                GhostButton(
                    stringResource(R.string.blocks_paste),
                    { viewModel.pasteBlocks(BlockPath(), null) },
                    color = StudioColors.Cyan,
                )
            }
        }
        if (state.recording) {
            StudioCard {
                Text(
                    stringResource(R.string.blocks_record_hint, state.recordedCount),
                    color = StudioColors.Red,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (total > 1) {
            Text(
                stringResource(R.string.blocks_drag_hint),
                color = StudioColors.Faint,
                style = MaterialTheme.typography.bodySmall,
            )
        }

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
                    state = state,
                    callbacks = callbacks,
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
            recentTypes = recentTypes,
            onDismiss = { addTarget = null },
            onSelect = { type ->
                recentTypes = (listOf(type) + recentTypes.filter { it != type }).take(5)
                viewModel.addBlock(target, type)
                addTarget = null
            },
        )
    }

    if (showCodeViewer) {
        CodeViewerDialog(
            code = state.code,
            lineBlocks = state.lineBlocks,
            highlightBlockId = viewerHighlight,
            onLocateBlock = { blockId ->
                showCodeViewer = false
                viewModel.setBlockAiFocus(blockId)
            },
            onDismiss = { showCodeViewer = false },
        )
    }
}

@Composable
private fun BlockList(
    path: BlockPath,
    blocks: List<Block>,
    depth: Int,
    viewModel: StudioViewModel,
    state: StudioUiState,
    callbacks: BlockCallbacks,
) {
    blocks.forEachIndexed { index, block ->
        key(block.id) {
            BlockCard(path, block, index, blocks.lastIndex, depth, viewModel, state, callbacks)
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
    state: StudioUiState,
    callbacks: BlockCallbacks,
) {
    val meta = BlockMetadataCatalog.of(block.type)
    val (title, detail, editable) = BlockTreeOps.describe(block)
    val accent = blockAccent(block)
    val isAiFocus = state.focusBlockId == block.id
    val hasClipboard = state.copiedBlocks.isNotEmpty()
    val density = LocalDensity.current
    val spacingPx = with(density) { 6.dp.toPx() }
    var itemHeightPx by remember(block.id) { mutableFloatStateOf(1f) }
    var dragOffset by remember(block.id) { mutableFloatStateOf(0f) }
    var dragging by remember(block.id) { mutableStateOf(false) }

    val previewCode = remember(state.code, state.lineBlocks, block) {
        val ids = subtreeIds(block)
        val lines = state.code.removeSuffix("\n").split("\n")
        lines.indices
            .filter { id -> state.lineBlocks.getOrNull(id) in ids }
            .joinToString("\n") { id -> lines[id] }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .offset { IntOffset(0, dragOffset.roundToInt()) }
            .onGloballyPositioned { coords ->
                val measured = coords.size.height.toFloat()
                if (measured > 0f) itemHeightPx = measured
            }
            .pointerInput(block.id, index, lastIndex, itemHeightPx, spacingPx) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragging = true
                        dragOffset = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragOffset += amount.y
                    },
                    onDragEnd = {
                        val step = (itemHeightPx + spacingPx).coerceAtLeast(1f)
                        val target = (index + (dragOffset / step).roundToInt()).coerceIn(0, lastIndex)
                        dragging = false
                        dragOffset = 0f
                        if (target != index) callbacks.onMoveTo(path, index, target)
                    },
                    onDragCancel = {
                        dragging = false
                        dragOffset = 0f
                    },
                )
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            color = if (isAiFocus) StudioColors.Panel2 else StudioColors.Panel,
            shape = RoundedCornerShape(StudioRadius.lg),
            border = BorderStroke(
                if (dragging) 2.dp else 1.dp,
                when {
                    dragging -> StudioColors.Cyan
                    isAiFocus -> StudioColors.Orange
                    else -> StudioColors.Line
                },
            ),
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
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
                        Text(
                            "≡",
                            color = StudioColors.Faint,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                        if (editable) {
                            GlyphButton("✎", stringResource(R.string.action_edit), { callbacks.onEdit(path, index, block) }, color = StudioColors.Lime)
                        }
                        OverflowMenu(
                            listOf(
                                MenuAction(stringResource(R.string.blocks_ai_rewrite), {
                                    viewModel.setBlockAiFocus(block.id)
                                    viewModel.setPanel(StudioPanel.WRITE)
                                }),
                                MenuAction(stringResource(R.string.action_move_up), { viewModel.moveBlock(path, index, -1) }, enabled = index > 0),
                                MenuAction(stringResource(R.string.action_move_down), { viewModel.moveBlock(path, index, 1) }, enabled = index < lastIndex),
                                MenuAction(stringResource(R.string.action_duplicate), { viewModel.duplicateBlock(path, index) }),
                                MenuAction(stringResource(R.string.action_copy), { viewModel.copyBlock(path, index) }),
                                MenuAction(stringResource(R.string.blocks_cut), { viewModel.cutBlock(path, index) }),
                                MenuAction(stringResource(R.string.blocks_paste), { viewModel.pasteBlocks(path, index + 1) }, enabled = hasClipboard),
                                MenuAction(stringResource(R.string.action_delete), { viewModel.deleteBlock(path, index) }, destructive = true),
                            ),
                        )
                    }
                    if (isAiFocus) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Tag(stringResource(R.string.blocks_ai_focus), StudioColors.Orange)
                            Text(
                                stringResource(R.string.blocks_ai_focus_clear),
                                color = StudioColors.Orange,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier
                                    .clickable { viewModel.clearAiFocus() }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                            )
                        }
                    }
                    CollapsibleSection(
                        stringResource(R.string.blocks_preview_title),
                        key = "preview_${block.id}",
                        trailing = { Tag(block.type.wireName, StudioColors.Muted) },
                    ) {
                        CodeBlock(previewCode.ifBlank { "//" }, maxLines = 10)
                        Spacer(Modifier.height(Spacing.xs))
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            GhostButton(stringResource(R.string.blocks_preview_full), { callbacks.onOpenCode(block.id) }, color = StudioColors.Cyan)
                            GhostButton(
                                stringResource(R.string.blocks_ai_rewrite),
                                {
                                    viewModel.setBlockAiFocus(block.id)
                                    viewModel.setPanel(StudioPanel.WRITE)
                                },
                                color = StudioColors.Orange,
                            )
                        }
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
                        if (hasClipboard) {
                            Text(
                                stringResource(R.string.blocks_paste_here),
                                color = StudioColors.Cyan,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier
                                    .heightIn(min = Spacing.touch)
                                    .clickable { callbacks.onPaste(slotPath, null) }
                                    .padding(horizontal = Spacing.sm, vertical = 14.dp),
                            )
                        }
                        Text(
                            stringResource(R.string.action_add),
                            color = StudioColors.Lime,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .heightIn(min = Spacing.touch)
                                .clickable { callbacks.onAddSlot(slotPath) }
                                .padding(horizontal = Spacing.md, vertical = 14.dp),
                        )
                    }
                    if (children.isEmpty()) {
                        Surface(
                            onClick = { callbacks.onAddSlot(slotPath) },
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
                        BlockList(slotPath, children, depth + 1, viewModel, state, callbacks)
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
    recentTypes: List<BlockType>,
    onDismiss: () -> Unit,
    onSelect: (BlockType) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    val recentLabel = stringResource(R.string.blocks_add_group_recent)
    val linearLabel = stringResource(R.string.blocks_add_group_linear)
    val controlLabel = stringResource(R.string.blocks_add_group_control)
    val recent = recentTypes.filter { BlockMetadataCatalog.isEditable(it) }
    val filtered = BlockMetadataCatalog.editableTypes.filter { type ->
        val meta = BlockMetadataCatalog.of(type)
        query.isBlank() ||
            meta.title.contains(query, ignoreCase = true) ||
            meta.subtitle.contains(query, ignoreCase = true) ||
            type.wireName.contains(query, ignoreCase = true)
    }
    val groups = buildList {
        if (query.isBlank() && recent.isNotEmpty()) {
            add(recentLabel to recent.filter { it in filtered })
        }
        val linear = filtered.filter { BlockMetadataCatalog.of(it).category == BlockCategory.LINEAR }
        val control = filtered.filter { BlockMetadataCatalog.of(it).category == BlockCategory.CONTROL }
        if (linear.isNotEmpty()) add(linearLabel to linear)
        if (control.isNotEmpty()) add(controlLabel to control)
    }.filter { it.second.isNotEmpty() }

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
            Spacer(Modifier.height(Spacing.sm))
            StudioTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.blocks_add_search),
            )
            Spacer(Modifier.height(Spacing.md))
            if (groups.isEmpty()) {
                Text(
                    stringResource(R.string.blocks_add_empty),
                    color = StudioColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = Spacing.lg),
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    groups.forEach { (label, types) ->
                        Text(
                            label,
                            color = StudioColors.Faint,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = Spacing.sm, bottom = 2.dp),
                        )
                        types.forEach { type ->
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
                }
            }
            Spacer(Modifier.height(Spacing.md))
            GhostButton(stringResource(R.string.action_cancel), onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}
