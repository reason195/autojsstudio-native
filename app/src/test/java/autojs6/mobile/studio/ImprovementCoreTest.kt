package autojs6.mobile.studio

import autojs6.mobile.studio.core.block.BlockPath
import autojs6.mobile.studio.core.block.BlockPathStep
import autojs6.mobile.studio.core.block.BlockSlot
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.block.ProjectDiff
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.fix.QuickFix
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.ProjectTemplates
import autojs6.mobile.studio.core.model.SampleProject
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import autojs6.mobile.studio.core.model.newBlankProject
import autojs6.mobile.studio.core.model.stringParam
import autojs6.mobile.studio.core.run.RunTools
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImprovementCoreTest {

    @Test
    fun insertMoveReplaceAndFlattenWorkOnNestedBlocks() {
        val blank = newBlankProject("p1", "测试")
        val (withIf, ifBlock) = BlockTreeOps.addBlock(blank, BlockPath(), BlockType.IF)
        val bodyPath = BlockPath(steps = listOf(BlockPathStep(ifBlock.id, BlockSlot.BODY)))
        val (withSleep, sleepBlock) = BlockTreeOps.addBlock(withIf, bodyPath, BlockType.SLEEP)

        val inserted = BlockTreeOps.insertBlocks(
            withSleep,
            BlockPath(),
            null,
            listOf(Block(id = "tmpl-a", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(10)))),
        )
        assertEquals(3, BlockTreeOps.countProjectBlocks(inserted))
        assertEquals(BlockTreeOps.collectIds(inserted).size, BlockTreeOps.countProjectBlocks(inserted))
        assertTrue(inserted.root.none { it.id == "tmpl-a" })

        val reordered = BlockTreeOps.moveBlockTo(inserted, BlockPath(), 1, 0)
        assertNotEqualsTypeOrder(inserted, reordered)

        val flat = BlockTreeOps.flatten(reordered)
        assertEquals(3, flat.size)
        assertNotNull(BlockTreeOps.findById(reordered, sleepBlock.id))
        val ref = BlockTreeOps.findById(reordered, sleepBlock.id)!!
        val replaced = BlockTreeOps.replaceBlock(
            reordered,
            ref.path,
            ref.index,
            ref.block.copy(params = mapOf("ms" to jsonNumber(999))),
        )
        val replacedRef = BlockTreeOps.findById(replaced, sleepBlock.id)!!
        assertEquals("999", replacedRef.block.params["ms"]?.toString())
    }

    private fun assertNotEqualsTypeOrder(before: Project, after: Project) {
        assertEquals(listOf(BlockType.IF, BlockType.SLEEP), before.root.map { it.type })
        assertEquals(listOf(BlockType.SLEEP, BlockType.IF), after.root.map { it.type })
    }

    @Test
    fun projectDiffSummarizesAddRemoveModifyAndReorder() {
        val old = Project(
            id = "diff",
            name = "diff",
            root = listOf(
                Block("a", BlockType.SLEEP, params = mapOf("ms" to jsonNumber(1000))),
                Block("b", BlockType.BACK),
            ),
        )
        val new = Project(
            id = "diff",
            name = "diff",
            root = listOf(
                Block("b", BlockType.BACK),
                Block("a", BlockType.SLEEP, params = mapOf("ms" to jsonNumber(2000))),
                Block("c", BlockType.HOME),
            ),
        )
        val summary = ProjectDiff.summarize(old, new)
        assertEquals(1, summary.added)
        assertEquals(0, summary.removed)
        assertEquals(1, summary.modified)
        assertTrue(summary.reordered)
        assertTrue(summary.hasChanges)

        val unchanged = ProjectDiff.summarize(old, old)
        assertFalse(unchanged.hasChanges)
        assertEquals("积木无变化", unchanged.text)
    }

    @Test
    fun quickFixFillsEmptyCatchWithConsoleWarn() {
        val project = Project(
            id = "fix",
            name = "fix",
            root = listOf(
                Block(
                    id = "guard",
                    type = BlockType.TRY_CATCH,
                    params = mapOf("error" to jsonText("err")),
                    body = listOf(Block("ok", BlockType.BACK)),
                    catchBlocks = emptyList(),
                ),
            ),
        )
        val generated = CodeGen.generate(project)
        val diagnostics = Diagnose.diagnose(generated.code, DevicePlugins())
        val emptyCatch = diagnostics.firstOrNull { it.code == Diagnose.Codes.EMPTY_CATCH }
        assertNotNull(emptyCatch)
        assertTrue(QuickFix.canFix(emptyCatch!!))

        val fixed = QuickFix.apply(project, emptyCatch, generated.lineBlocks).getOrThrow()
        val guard = fixed.root.first()
        assertEquals(1, guard.catchBlocks.orEmpty().size)
        val warn = guard.catchBlocks.orEmpty().first()
        assertEquals(BlockType.RAW_JS, warn.type)
        assertEquals("console.warn(err);", warn.stringParam("code"))
        assertTrue(CodeGen.generateCode(fixed).contains("console.warn(err);"))
    }

    @Test
    fun runToolsPicksPriorityToolAndBuildsSchemaArgs() {
        val schema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("script", buildJsonObject { put("type", "string") })
                put("filename", buildJsonObject { put("type", "string") })
            })
        }
        val generic = McpTool("execute_script", "run", JsonObject(emptyMap()))
        val preferred = McpTool("run_script", "execute script", schema)
        assertEquals("run_script", RunTools.pick(listOf(generic, preferred))?.name)
        assertNull(RunTools.pick(listOf(McpTool("tap", "click", JsonObject(emptyMap())))))

        val args = RunTools.buildArgs(preferred, "sleep(1);", "demo.js")
        assertEquals("sleep(1);", args["script"]?.toString()?.trim('"'))
        assertEquals("demo.js", args["filename"]?.toString()?.trim('"'))
    }

    @Test
    fun builtInTemplatesAreValidUniqueAndGeneratable() {
        assertEquals(5, ProjectTemplates.all.size)
        assertEquals(5, ProjectTemplates.all.map { it.id }.toSet().size)
        ProjectTemplates.all.forEach { template ->
            assertEquals(template.project.id, template.id)
            val count = BlockTreeOps.countProjectBlocks(template.project)
            assertTrue(count > 0)
            assertEquals(count, BlockTreeOps.collectIds(template.project).size)
            assertTrue(CodeGen.generateCode(template.project).contains("async function main()"))
            assertEquals(template, ProjectTemplates.byId(template.id))
        }
        assertNull(ProjectTemplates.byId("missing"))
    }

    @Test
    fun generatedCodeMapsLinesToOwningBlocks() {
        val project = SampleProject.project
        val generated = CodeGen.generate(project)
        assertEquals(CodeGen.generateCode(project), generated.code)
        val codeLines = generated.code.removeSuffix("\n").split("\n")
        assertEquals(codeLines.size, generated.lineBlocks.size)

        val waitLine = codeLines.indexOfFirst { it.contains("auto.waitFor();") } + 1
        assertEquals("accessibility", generated.blockIdAt(waitLine))
        val sleepLine = codeLines.indexOfFirst { it.contains("sleep(15000);") } + 1
        assertEquals("wait-view", generated.blockIdAt(sleepLine))
        assertNull(generated.blockIdAt(null))
        assertNull(generated.blockIdAt(9999))
        val ids = BlockTreeOps.collectIds(project)
        generated.lineBlocks.filterNotNull().forEach { assertTrue(it in ids) }
    }
}
