package autojs6.mobile.studio.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.inspector.InspectorAction
import autojs6.mobile.studio.core.inspector.InspectorNode
import autojs6.mobile.studio.core.inspector.InspectorSource
import autojs6.mobile.studio.core.inspector.InspectorTree
import autojs6.mobile.studio.core.inspector.SelectorCandidate
import autojs6.mobile.studio.core.inspector.SelectorGenerator
import autojs6.mobile.studio.core.inspector.SelectorStrategy
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CodeBlock
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.LoadingState
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioDropdown
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.state.InspectorUiState
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val RailColors = listOf(StudioColors.Lime, StudioColors.Cyan, StudioColors.Violet, StudioColors.Orange)

@Composable
fun InspectorScreen(
    state: InspectorUiState,
    onRefresh: (InspectorSource) -> Unit,
    onSelect: (Int?) -> Unit,
    onQuery: (String) -> Unit,
    onAppendBlocks: (List<Block>) -> Unit,
    mcpConnected: Boolean,
    modifier: Modifier = Modifier,
) {
    val tree = state.tree
    var collapsed by remember(tree) { mutableStateOf(setOf<Int>()) }
    var source by rememberSaveable { mutableStateOf(state.source) }
    val selectedNode = state.selected?.let { tree.node(it) }
    val visible = remember(tree, collapsed, state.query) { visibleRows(tree, collapsed, state.query) }
    val sourceLabel: @Composable (InspectorSource) -> String = {
        stringResource(if (it == InspectorSource.MCP) R.string.inspector_refresh_mcp else R.string.inspector_refresh_native)
    }
    val mcpLabel = sourceLabel(InspectorSource.MCP)
    val nativeLabel = sourceLabel(InspectorSource.NATIVE)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.screenV),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        item(key = "header") {
            SectionHeader(
                eyebrow = stringResource(R.string.inspector_eyebrow),
                title = stringResource(R.string.inspector_title),
                right = if (tree.nodes.isEmpty()) null else stringResource(R.string.inspector_nodes_count, tree.nodes.size),
            )
        }
        item(key = "source") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                StudioDropdown(
                    label = stringResource(R.string.inspector_source_label),
                    options = listOf(InspectorSource.MCP, InspectorSource.NATIVE),
                    selected = source,
                    onSelect = { source = it },
                    optionLabel = { if (it == InspectorSource.MCP) mcpLabel else nativeLabel },
                    modifier = Modifier.weight(1f),
                    enabled = !state.loading,
                )
                PrimaryButton(
                    text = "↻",
                    onClick = { onRefresh(source) },
                    enabled = !state.loading && (source != InspectorSource.MCP || mcpConnected),
                    loading = state.loading,
                )
            }
        }
        state.error?.let { err -> item(key = "error") { Callout(text = err, color = StudioColors.Red) } }
        if (tree.truncated) item(key = "trunc") { Callout(text = stringResource(R.string.inspector_truncated), color = StudioColors.Orange) }

        if (state.loading && tree.nodes.isEmpty()) {
            item(key = "loading") { LoadingState(text = stringResource(R.string.inspector_title)) }
        } else if (tree.nodes.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    title = stringResource(R.string.inspector_empty),
                    message = stringResource(R.string.inspector_need_accessibility),
                    glyph = "⌖",
                )
            }
        } else {
            state.screenshotPath?.let { path ->
                item(key = "shot") {
                    CollapsibleSection(title = stringResource(R.string.inspector_screenshot), key = "inspector_shot") {
                        ScreenshotOverlay(path, tree, selectedNode, onPick = { onSelect(it) })
                    }
                }
            }
            selectedNode?.let { node ->
                item(key = "detail-${node.index}") { NodeDetail(tree, node, onAppendBlocks, onSelect) }
            }
            item(key = "search") {
                StudioTextField(
                    value = state.query,
                    onValueChange = onQuery,
                    placeholder = stringResource(R.string.inspector_search_hint),
                )
            }
            items(visible, key = { "n${it.index}" }) { node ->
                TreeRow(
                    node = node,
                    flat = state.query.isNotBlank(),
                    selected = node.index == state.selected,
                    collapsed = node.index in collapsed,
                    onToggle = {
                        collapsed = if (node.index in collapsed) collapsed - node.index else collapsed + node.index
                    },
                    onClick = { onSelect(node.index) },
                )
            }
        }
    }
}

private fun visibleRows(tree: InspectorTree, collapsed: Set<Int>, query: String): List<InspectorNode> {
    if (query.isNotBlank()) return tree.search(query)
    val out = ArrayList<InspectorNode>()
    fun visit(n: InspectorNode) {
        out += n
        if (n.index !in collapsed) tree.children(n).forEach(::visit)
    }
    tree.roots.forEach(::visit)
    return out
}

@Composable
private fun TreeRow(
    node: InspectorNode,
    flat: Boolean,
    selected: Boolean,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    val indent = if (flat) 0 else node.depth.coerceAtMost(24)
    val toggleLabel = stringResource(if (collapsed) R.string.inspector_expand else R.string.inspector_collapse)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Spacing.touch)
            .background(if (selected) StudioColors.Lime.copy(alpha = 0.12f) else StudioColors.Panel)
            .clickable(onClick = onClick)
            .padding(start = (indent * 10).dp, end = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .heightIn(min = 28.dp)
                .background(RailColors[node.depth % RailColors.size].copy(alpha = 0.6f)),
        )
        val hasKids = node.childIndices.isNotEmpty() && !flat
        Box(
            Modifier
                .width(36.dp)
                .heightIn(min = Spacing.touch)
                .then(if (hasKids) Modifier.clickable(onClick = onToggle).semantics { contentDescription = toggleLabel } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (hasKids) Text(if (collapsed) "▸" else "▾", color = StudioColors.Muted)
        }
        Column(Modifier.weight(1f)) {
            Text(node.label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = StudioColors.Text)
            Text(
                node.shortClass + (if (node.id.isNotBlank()) " · #" + node.shortId else ""),
                style = StudioMono.label, color = StudioColors.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (node.clickable) Tag("click", StudioColors.Lime)
    }
}

@Composable
private fun ScreenshotOverlay(path: String, tree: InspectorTree, selected: InspectorNode?, onPick: (Int?) -> Unit) {
    var image by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) {
        image = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() }
    }
    val img = image ?: return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth(0.7f)
                .aspectRatio(img.width.toFloat() / img.height.coerceAtLeast(1))
                .pointerInput(tree, img) {
                    detectTapGestures { p ->
                        val scale = img.width / size.width.toFloat()
                        onPick(tree.hitTest((p.x * scale).toInt(), (p.y * scale).toInt())?.index)
                    }
                },
        ) {
            drawImage(img, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            val s = size.width / img.width
            selected?.bounds?.takeIf { it.isValid }?.let { b ->
                drawRect(StudioColors.Lime.copy(alpha = 0.18f), Offset(b.left * s, b.top * s), Size(b.width * s, b.height * s))
                drawRect(StudioColors.Lime, Offset(b.left * s, b.top * s), Size(b.width * s, b.height * s), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun NodeDetail(tree: InspectorTree, node: InspectorNode, onAppendBlocks: (List<Block>) -> Unit, onSelect: (Int?) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val candidates = remember(tree, node) { SelectorGenerator.candidates(tree, node) }
    var chosen by remember(tree, node) { mutableStateOf<SelectorCandidate?>(SelectorGenerator.best(tree, node)) }
    var action by rememberSaveable { mutableStateOf(InspectorAction.CLICK) }
    var input by rememberSaveable { mutableStateOf("") }
    var timeout by rememberSaveable { mutableStateOf(SelectorGenerator.DEFAULT_TIMEOUT_MS.toString()) }
    val script = remember(tree, node, chosen, action, input, timeout) {
        SelectorGenerator.script(tree, node, action, input, timeout.toLongOrNull() ?: SelectorGenerator.DEFAULT_TIMEOUT_MS, chosen)
    }
    val coordsLabel = stringResource(R.string.inspector_strategy_coords)
    val uniqueLabel = stringResource(R.string.inspector_unique)
    val notUniqueLabel = stringResource(R.string.inspector_not_unique)
    val actionLabels = mapOf(
        InspectorAction.CLICK to stringResource(R.string.inspector_action_click),
        InspectorAction.LONG_CLICK to stringResource(R.string.inspector_action_long_click),
        InspectorAction.SET_TEXT to stringResource(R.string.inspector_action_set_text),
        InspectorAction.WAIT_FOR to stringResource(R.string.inspector_action_wait),
    )
    val copyLabel = stringResource(R.string.inspector_copy_code)
    val parent = tree.node(node.parentIndex)
    val parentLabel = parent?.let { "↑ " + it.shortClass }

    StudioCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.inspector_detail), style = StudioMono.label, color = StudioColors.Muted)
                Text(node.label, color = StudioColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(node.shortClass, style = StudioMono.label, color = StudioColors.Faint)
            }
            OverflowMenu(
                actions = listOfNotNull(
                    script?.let { s -> MenuAction(copyLabel, { clipboard.setText(AnnotatedString(s.code)) }) },
                    parent?.let { p -> MenuAction(parentLabel!!, { onSelect(p.index) }) },
                ),
            )
        }
        StudioDropdown(
            label = stringResource(R.string.inspector_selector),
            options = candidates,
            selected = chosen,
            onSelect = { chosen = it },
            optionLabel = { c -> if (c.strategy == SelectorStrategy.COORDINATES) "$coordsLabel (${c.x}, ${c.y})" else c.expression },
            optionCaption = { c -> if (c.strategy == SelectorStrategy.COORDINATES) null else if (c.unique) uniqueLabel else notUniqueLabel },
        )
        StudioDropdown(
            label = stringResource(R.string.inspector_action_click) + " / …",
            options = InspectorAction.entries.toList(),
            selected = action,
            onSelect = { action = it },
            optionLabel = { actionLabels[it].orEmpty() },
        )
        if (action == InspectorAction.SET_TEXT) {
            StudioTextField(value = input, onValueChange = { input = it }, label = stringResource(R.string.inspector_input_hint))
        }
        script?.let { s -> CodeBlock(code = s.code) }
        CollapsibleSection(title = stringResource(R.string.section_advanced), key = "inspector_advanced") {
            StudioTextField(
                value = timeout,
                onValueChange = { v -> timeout = v.filter(Char::isDigit).take(6) },
                label = stringResource(R.string.inspector_timeout),
                keyboardType = KeyboardType.Number,
            )
        }
        CollapsibleSection(title = stringResource(R.string.section_details), key = "inspector_details") {
            Text(
                listOfNotNull(
                    "class=${node.className}",
                    node.id.takeIf { it.isNotBlank() }?.let { "id=$it" },
                    node.text.takeIf { it.isNotBlank() }?.let { "text=$it" },
                    node.desc.takeIf { it.isNotBlank() }?.let { "desc=$it" },
                    "bounds=${node.bounds.asAutoJs()}",
                    "depth=${node.depth} index=${node.indexInParent}",
                    "path=" + tree.path(node).joinToString(" › ") { it.shortClass },
                ).joinToString("\n"),
                style = StudioMono.code, color = StudioColors.Muted,
            )
        }
        script?.let { s ->
            PrimaryButton(
                text = stringResource(R.string.inspector_add_blocks),
                onClick = { onAppendBlocks(s.blocks) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
