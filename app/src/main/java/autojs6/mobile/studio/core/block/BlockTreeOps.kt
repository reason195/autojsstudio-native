package autojs6.mobile.studio.core.block

import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import autojs6.mobile.studio.core.model.stringParam
import kotlinx.serialization.json.JsonElement

data class BlockPathStep(val blockId: String, val slot: BlockSlot)

/**
 * A list position inside the active project. [moduleIndex] is null for the
 * root flow and otherwise indexes [Project.modules].
 */
data class BlockPath(
    val moduleIndex: Int? = null,
    val steps: List<BlockPathStep> = emptyList(),
) {
    fun child(step: BlockPathStep): BlockPath = copy(steps = steps + step)

    fun label(): String = if (steps.isEmpty()) {
        if (moduleIndex == null) "主流程" else "模块 ${moduleIndex + 1}"
    } else {
        steps.joinToString(" / ") { "${it.blockId}.${it.slot.wireName}" }
    }
}

object BlockTreeOps {

    fun countBlocks(blocks: List<Block>): Int =
        blocks.sumOf { 1 + countBlocks(it.body.orEmpty()) + countBlocks(it.elseBlocks.orEmpty()) + countBlocks(it.catchBlocks.orEmpty()) }

    fun countProjectBlocks(project: Project): Int =
        countBlocks(project.root) + project.modules.sumOf { countBlocks(it.blocks) }

    fun collectIds(project: Project): Set<String> {
        val ids = mutableSetOf<String>()
        fun visit(blocks: List<Block>) {
            blocks.forEach { block ->
                ids += block.id
                visit(block.body.orEmpty())
                visit(block.elseBlocks.orEmpty())
                visit(block.catchBlocks.orEmpty())
            }
        }
        visit(project.root)
        project.modules.forEach { visit(it.blocks) }
        return ids
    }

    private fun freshId(existing: Set<String>, prefix: String): String {
        val base = prefix
            .replace(Regex("[^A-Za-z0-9_-]"), "")
            .trimStart { !it.isLetter() && it != '_' }
            .ifEmpty { "block" }
            .take(26)
        var index = 1
        while (existing.contains("$base-$index")) index += 1
        return "$base-$index".take(40)
    }

    fun uniqueBlockId(project: Project, prefix: String): String =
        freshId(collectIds(project), prefix)

    fun defaultParams(type: BlockType): Map<String, JsonElement> = when (type) {
        BlockType.SLEEP -> mapOf("ms" to jsonNumber(1000))
        BlockType.INTENT -> mapOf("url" to jsonText("https://example.com"))
        BlockType.CLICK_SELECTOR -> mapOf("text" to jsonText("签到"), "timeout" to jsonNumber(3000))
        BlockType.LONG_CLICK_SELECTOR, BlockType.WAIT_FOR_SELECTOR ->
            mapOf("text" to jsonText("确定"), "timeout" to jsonNumber(3000))
        BlockType.SET_TEXT_SELECTOR ->
            mapOf("input" to jsonText(""), "className" to jsonText("android.widget.EditText"), "timeout" to jsonNumber(3000))
        BlockType.CLICK_POINT -> mapOf("x" to jsonNumber(540), "y" to jsonNumber(1200), "longPressMs" to jsonNumber(0))
        BlockType.SWIPE -> mapOf(
            "x1" to jsonNumber(500),
            "y1" to jsonNumber(1500),
            "x2" to jsonNumber(500),
            "y2" to jsonNumber(600),
            "duration" to jsonNumber(450),
        )
        BlockType.IF -> mapOf("condition" to jsonText("ready"))
        BlockType.FOR_OF -> mapOf("item" to jsonText("item"), "list" to jsonText("[\"a\", \"b\"]"))
        BlockType.WHILE_GUARD -> mapOf(
            "condition" to jsonText("!done"),
            "max" to jsonNumber(10),
            "interval" to jsonNumber(500),
        )
        BlockType.TRY_CATCH -> mapOf("error" to jsonText("error"))
        else -> emptyMap()
    }

    fun createBlock(project: Project, type: BlockType): Block {
        require(BlockMetadataCatalog.isEditable(type)) { "积木 ${type.wireName} 不是可编辑类型。" }
        val block = Block(
            id = uniqueBlockId(project, type.wireName),
            type = type,
            params = defaultParams(type),
        )
        return when (type) {
            BlockType.IF -> block.copy(body = emptyList(), elseBlocks = emptyList())
            BlockType.FOR_OF, BlockType.WHILE_GUARD -> block.copy(body = emptyList())
            BlockType.TRY_CATCH -> block.copy(body = emptyList(), catchBlocks = emptyList())
            else -> block
        }
    }

    fun cloneBlockWithFreshIds(project: Project, source: Block): Block {
        val existing = collectIds(project).toMutableSet()
        fun clone(node: Block): Block {
            val id = freshId(existing, node.id.ifBlank { node.type.wireName })
            existing += id
            return Block(
                id = id,
                type = node.type,
                params = node.params.toMap(),
                body = node.body?.map(::clone),
                elseBlocks = node.elseBlocks?.map(::clone),
                catchBlocks = node.catchBlocks?.map(::clone),
            )
        }
        return clone(source)
    }

    private fun Block.slot(slot: BlockSlot): List<Block> = when (slot) {
        BlockSlot.BODY -> body.orEmpty()
        BlockSlot.ELSE -> elseBlocks.orEmpty()
        BlockSlot.CATCH -> catchBlocks.orEmpty()
    }

    private fun Block.withSlot(slot: BlockSlot, value: List<Block>): Block = when (slot) {
        BlockSlot.BODY -> copy(body = value)
        BlockSlot.ELSE -> copy(elseBlocks = value)
        BlockSlot.CATCH -> copy(catchBlocks = value)
    }

    private fun updateSlotList(
        blocks: List<Block>,
        steps: List<BlockPathStep>,
        transform: (List<Block>) -> List<Block>,
    ): List<Block> {
        if (steps.isEmpty()) return transform(blocks)
        val step = steps.first()
        var found = false
        val updated = blocks.map { block ->
            if (block.id != step.blockId) {
                block
            } else {
                found = true
                val next = updateSlotList(block.slot(step.slot), steps.drop(1), transform)
                block.withSlot(step.slot, next)
            }
        }
        if (!found) throw IllegalArgumentException("未找到目标积木槽位：${step.blockId}.${step.slot.wireName}")
        return updated
    }

    fun getBlocks(project: Project, path: BlockPath): List<Block> {
        var current = if (path.moduleIndex == null) {
            project.root
        } else {
            project.modules.getOrNull(path.moduleIndex)?.blocks
                ?: throw IllegalArgumentException("模块索引无效：${path.moduleIndex}")
        }
        for (step in path.steps) {
            val container = current.firstOrNull { it.id == step.blockId }
                ?: throw IllegalArgumentException("未找到积木：${step.blockId}")
            current = container.slot(step.slot)
        }
        return current
    }

    fun mutateBlocks(
        project: Project,
        path: BlockPath,
        transform: (List<Block>) -> List<Block>,
    ): Project {
        if (path.moduleIndex == null) {
            return project.copy(root = updateSlotList(project.root, path.steps, transform))
        }
        val index = path.moduleIndex
        if (project.modules.getOrNull(index) == null) {
            throw IllegalArgumentException("模块索引无效：$index")
        }
        return project.copy(
            modules = project.modules.mapIndexed { moduleIndex, module ->
                if (moduleIndex != index) module
                else module.copy(blocks = updateSlotList(module.blocks, path.steps, transform))
            },
        )
    }

    fun addBlock(project: Project, path: BlockPath, type: BlockType, atIndex: Int? = null): Pair<Project, Block> {
        val block = createBlock(project, type)
        val next = mutateBlocks(project, path) { blocks ->
            val index = (atIndex ?: blocks.size).coerceIn(0, blocks.size)
            blocks.toMutableList().apply { add(index, block) }
        }
        return next to block
    }

    fun duplicateBlock(project: Project, path: BlockPath, index: Int): Pair<Project, Block> {
        val blocks = getBlocks(project, path)
        val source = blocks.getOrNull(index) ?: throw IndexOutOfBoundsException("积木索引无效：$index")
        val clone = cloneBlockWithFreshIds(project, source)
        val next = mutateBlocks(project, path) { list ->
            list.toMutableList().apply { add((index + 1).coerceIn(0, size), clone) }
        }
        return next to clone
    }

    fun deleteBlock(project: Project, path: BlockPath, index: Int): Project {
        val blocks = getBlocks(project, path)
        if (blocks.getOrNull(index) == null) throw IndexOutOfBoundsException("积木索引无效：$index")
        return mutateBlocks(project, path) { list ->
            list.toMutableList().apply { removeAt(index) }
        }
    }

    fun moveBlock(project: Project, path: BlockPath, index: Int, delta: Int): Project {
        val blocks = getBlocks(project, path)
        val target = index + delta
        if (blocks.getOrNull(index) == null) throw IndexOutOfBoundsException("积木索引无效：$index")
        if (target !in blocks.indices) return project
        return mutateBlocks(project, path) { list ->
            list.toMutableList().apply {
                val item = removeAt(index)
                add(target, item)
            }
        }
    }

    /** A block located by its path and index inside the active project. */
    data class BlockRef(
        val path: BlockPath,
        val index: Int,
        val block: Block,
        val depth: Int = 0,
    )

    /** Depth-first list of every block in the project (root flow first, then modules). */
    fun flatten(project: Project): List<BlockRef> {
        val out = mutableListOf<BlockRef>()
        fun visit(path: BlockPath, blocks: List<Block>, depth: Int) {
            blocks.forEachIndexed { index, block ->
                out += BlockRef(path, index, block, depth)
                BlockSlot.entries.forEach { slot ->
                    val children = when (slot) {
                        BlockSlot.BODY -> block.body
                        BlockSlot.ELSE -> block.elseBlocks
                        BlockSlot.CATCH -> block.catchBlocks
                    }
                    if (!children.isNullOrEmpty()) {
                        visit(path.child(BlockPathStep(block.id, slot)), children, depth + 1)
                    }
                }
            }
        }
        visit(BlockPath(), project.root, 0)
        project.modules.forEachIndexed { moduleIndex, module ->
            visit(BlockPath(moduleIndex = moduleIndex), module.blocks, 0)
        }
        return out
    }

    fun findById(project: Project, blockId: String): BlockRef? =
        flatten(project).firstOrNull { it.block.id == blockId }

    /** Inserts [source] blocks at [index], cloning them so every block id is unique. */
    fun insertBlocks(project: Project, path: BlockPath, index: Int?, source: List<Block>): Project {
        if (source.isEmpty()) return project
        val existing = collectIds(project).toMutableSet()
        fun clone(node: Block): Block {
            val id = freshId(existing, node.id.ifBlank { node.type.wireName })
            existing += id
            return Block(
                id = id,
                type = node.type,
                params = node.params.toMap(),
                body = node.body?.map(::clone),
                elseBlocks = node.elseBlocks?.map(::clone),
                catchBlocks = node.catchBlocks?.map(::clone),
            )
        }
        val clones = source.map(::clone)
        return mutateBlocks(project, path) { blocks ->
            val at = (index ?: blocks.size).coerceIn(0, blocks.size)
            blocks.toMutableList().apply { addAll(at, clones) }
        }
    }

    /** Removes the block at [index] and returns the removed block alongside the new project. */
    fun removeBlock(project: Project, path: BlockPath, index: Int): Pair<Project, Block> {
        val blocks = getBlocks(project, path)
        val removed = blocks.getOrNull(index) ?: throw IndexOutOfBoundsException("积木索引无效：$index")
        val next = mutateBlocks(project, path) { list ->
            list.toMutableList().apply { removeAt(index) }
        }
        return next to removed
    }

    /** Moves a block to an arbitrary position inside the same list. */
    fun moveBlockTo(project: Project, path: BlockPath, fromIndex: Int, toIndex: Int): Project {
        val blocks = getBlocks(project, path)
        if (blocks.getOrNull(fromIndex) == null) throw IndexOutOfBoundsException("积木索引无效：$fromIndex")
        if (toIndex !in blocks.indices || toIndex == fromIndex) return project
        return mutateBlocks(project, path) { list ->
            list.toMutableList().apply {
                val item = removeAt(fromIndex)
                add(toIndex, item)
            }
        }
    }

    /** Replaces the block at [index] with a transform of itself. */
    fun replaceBlock(project: Project, path: BlockPath, index: Int, block: Block): Project {
        val blocks = getBlocks(project, path)
        if (blocks.getOrNull(index) == null) throw IndexOutOfBoundsException("积木索引无效：$index")
        return mutateBlocks(project, path) { list ->
            list.mapIndexed { i, current -> if (i == index) block else current }
        }
    }

    fun updateParams(project: Project, path: BlockPath, index: Int, params: Map<String, JsonElement>): Project {
        val blocks = getBlocks(project, path)
        if (blocks.getOrNull(index) == null) throw IndexOutOfBoundsException("积木索引无效：$index")
        return mutateBlocks(project, path) { list ->
            list.mapIndexed { i, block -> if (i == index) block.copy(params = params) else block }
        }
    }

    private fun selectorSummary(block: Block): String = listOf("id", "desc", "text", "className")
        .firstOrNull { block.stringParam(it).isNotBlank() }
        ?.let { "$it ${block.stringParam(it)}" } ?: "(未设置选择器)"

    fun describe(block: Block): Triple<String, String, Boolean> {
        val meta = BlockMetadataCatalog.of(block.type)
        val detail = when (block.type) {
            BlockType.SLEEP -> "${block.stringParam("ms", "500")} ms"
            BlockType.INTENT -> block.stringParam("url", "(未填写 URL)")
            BlockType.CLICK_SELECTOR -> when {
                block.stringParam("id").isNotBlank() -> "id ${block.stringParam("id")}"
                block.stringParam("desc").isNotBlank() -> "desc ${block.stringParam("desc")}"
                else -> "text ${block.stringParam("text", "签到")}"
            }
            BlockType.SWIPE ->
                "${block.stringParam("x1", "500")},${block.stringParam("y1", "1500")} → ${block.stringParam("x2", "500")},${block.stringParam("y2", "600")}"
            BlockType.IF -> "if ${block.stringParam("condition", "true")}"
            BlockType.FOR_OF -> "${block.stringParam("item", "item")} in ${block.stringParam("list", "[]")}"
            BlockType.WHILE_GUARD ->
                "${block.stringParam("condition", "false")} · max ${block.stringParam("max", "10")} · ${block.stringParam("interval", "500")}ms"
            BlockType.TRY_CATCH -> "catch ${block.stringParam("error", "error")}"
            BlockType.OCR -> "engine ${block.stringParam("engine", "rapid")}"
            BlockType.LONG_CLICK_SELECTOR, BlockType.WAIT_FOR_SELECTOR, BlockType.SET_TEXT_SELECTOR -> selectorSummary(block)
            BlockType.CLICK_POINT -> "${block.stringParam("x", "0")},${block.stringParam("y", "0")}"
            BlockType.RAW_JS -> "手动编辑片段 · ${block.stringParam("code").lineSequence().count()} 行"
            else -> meta.subtitle
        }
        return Triple(meta.title, detail, meta.editable)
    }
}
