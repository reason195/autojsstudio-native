package autojs6.mobile.studio.core.block

import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.Project

/** Block-level summary of what changed between two versions of a project. */
object ProjectDiff {

    data class Summary(
        val added: Int,
        val removed: Int,
        val modified: Int,
        val reordered: Boolean,
        val text: String,
    ) {
        val hasChanges: Boolean get() = added > 0 || removed > 0 || modified > 0 || reordered
    }

    private fun signature(block: Block): Block = block.copy(body = null, elseBlocks = null, catchBlocks = null)

    fun summarize(old: Project, new: Project): Summary {
        val oldBlocks = BlockTreeOps.flatten(old)
        val newBlocks = BlockTreeOps.flatten(new)
        val oldById = oldBlocks.associate { it.block.id to it.block }
        val newById = newBlocks.associate { it.block.id to it.block }

        val added = newById.keys.count { it !in oldById }
        val removed = oldById.keys.count { it !in newById }
        val commonIds = oldById.keys.filter { it in newById }
        val modified = commonIds.count { id ->
            signature(oldById.getValue(id)) != signature(newById.getValue(id))
        }

        val oldOrder = oldBlocks.map { it.block.id }.filter { it in newById }
        val newOrder = newBlocks.map { it.block.id }.filter { it in oldById }
        val reordered = oldOrder != newOrder

        val parts = buildList {
            if (added > 0) add("新增 $added 块")
            if (removed > 0) add("删除 $removed 块")
            if (modified > 0) add("修改 $modified 块")
            if (reordered) add("调整顺序")
        }
        return Summary(added, removed, modified, reordered, parts.joinToString(" · ").ifEmpty { "积木无变化" })
    }
}
