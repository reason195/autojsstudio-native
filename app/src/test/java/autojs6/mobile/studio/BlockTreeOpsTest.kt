package autojs6.mobile.studio

import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockPathStep
import autojs6.mobile.studio.core.block.BlockSlot
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.newBlankProject
import autojs6.mobile.studio.core.model.jsonNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockTreeOpsTest {

    @Test
    fun addsBlocksAndNestedChildrenAtPath() {
        val blank = newBlankProject("p1", "空白")
        val (withWait, _) = BlockTreeOps.addBlock(blank, BlockPath(), BlockType.WAIT_FOR_ACCESSIBILITY)
        val (withIf, ifBlock) = BlockTreeOps.addBlock(withWait, BlockPath(), BlockType.IF)
        val bodyPath = BlockPath(steps = listOf(BlockPathStep(ifBlock.id, BlockSlot.BODY)))
        val (withSleep, sleepBlock) = BlockTreeOps.addBlock(withIf, bodyPath, BlockType.SLEEP)

        assertEquals(3, BlockTreeOps.countProjectBlocks(withSleep))
        val storedIf = withSleep.root.first { it.id == ifBlock.id }
        assertEquals(listOf(sleepBlock.id), storedIf.body.orEmpty().map { it.id })
    }

    @Test
    fun updatesParamsWithoutMutatingSourceProject() {
        val blank = newBlankProject("p1", "空白")
        val (project, block) = BlockTreeOps.addBlock(blank, BlockPath(), BlockType.SLEEP)
        val updated = BlockTreeOps.updateParams(
            project,
            BlockPath(),
            0,
            mapOf("ms" to jsonNumber(2500)),
        )

        assertEquals(1000, project.root.first().params["ms"]?.toString()?.toIntOrNull())
        assertEquals("2500", updated.root.first().params["ms"]?.toString())
        assertEquals(block.id, updated.root.first().id)
    }

    @Test
    fun duplicateCreatesFreshIdsEvenForNestedBlocks() {
        val blank = newBlankProject("p1", "空白")
        val (withIf, ifBlock) = BlockTreeOps.addBlock(blank, BlockPath(), BlockType.IF)
        val bodyPath = BlockPath(steps = listOf(BlockPathStep(ifBlock.id, BlockSlot.BODY)))
        val (withChild, _) = BlockTreeOps.addBlock(withIf, bodyPath, BlockType.SLEEP)

        val (duplicated, copy) = BlockTreeOps.duplicateBlock(withChild, BlockPath(), 0)
        assertEquals(4, BlockTreeOps.countProjectBlocks(duplicated))
        assertNotEquals(ifBlock.id, copy.id)
        val originalChildId = withChild.root.first().body.orEmpty().first().id
        val copiedChildId = copy.body.orEmpty().first().id
        assertNotEquals(originalChildId, copiedChildId)
        assertEquals(BlockTreeOps.collectIds(duplicated).size, BlockTreeOps.countProjectBlocks(duplicated))
    }

    @Test
    fun moveAndDeleteKeepOrdering() {
        val blank = newBlankProject("p1", "空白")
        val (a, _) = BlockTreeOps.addBlock(blank, BlockPath(), BlockType.SLEEP)
        val (b, _) = BlockTreeOps.addBlock(a, BlockPath(), BlockType.BACK)
        val (c, _) = BlockTreeOps.addBlock(b, BlockPath(), BlockType.HOME)

        val moved = BlockTreeOps.moveBlock(c, BlockPath(), 0, 1)
        assertEquals(BlockType.BACK, moved.root[0].type)
        assertEquals(BlockType.SLEEP, moved.root[1].type)

        val deleted = BlockTreeOps.deleteBlock(moved, BlockPath(), 1)
        assertEquals(2, deleted.root.size)
        assertTrue(deleted.root.none { it.type == BlockType.SLEEP })
    }

    @Test
    fun invalidPathIsRejected() {
        val blank = newBlankProject("p1", "空白")
        val bad = BlockPath(steps = listOf(BlockPathStep("missing", BlockSlot.BODY)))
        val result = runCatching { BlockTreeOps.addBlock(blank, bad, BlockType.SLEEP) }
        assertTrue(result.isFailure)
    }
}
