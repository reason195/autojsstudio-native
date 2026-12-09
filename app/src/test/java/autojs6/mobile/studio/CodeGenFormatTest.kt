package autojs6.mobile.studio

import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.SampleProject
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeGenFormatTest {

    private fun project(vararg blocks: Block, name: String = "fmt") =
        Project(id = "fmt", name = name, root = blocks.toList())

    @Test
    fun outputIsDeterministicAndHasNoTrailingWhitespace() {
        val first = CodeGen.generateCode(SampleProject.project)
        assertEquals(first, CodeGen.generateCode(SampleProject.project))
        first.lines().forEach { assertEquals("trailing whitespace: '$it'", it.trimEnd(), it) }
        assertFalse(first.contains("{\n\n"))
    }

    @Test
    fun headerContainsSingleLineProjectName() {
        val code = CodeGen.generateCode(project(name = "a\nb"))
        assertTrue(code.contains("// Project: a b\n"))
    }

    @Test
    fun emptyBodiesRenderWithoutBlankLines() {
        val code = CodeGen.generateCode(
            project(Block(id = "i", type = BlockType.IF, params = mapOf("condition" to jsonText("x")), body = emptyList())),
        )
        assertTrue(code.contains("  if (x) {\n  }\n"))
    }

    @Test
    fun nestedBlocksIndentByTwoSpacesPerLevel() {
        val code = CodeGen.generateCode(
            project(
                Block(
                    id = "t",
                    type = BlockType.TRY_CATCH,
                    body = listOf(Block(id = "s", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(1)))),
                ),
            ),
        )
        assertTrue(code.contains("  try {\n    sleep(1);\n  } catch (error) {\n  }\n"))
    }

    @Test
    fun nonFiniteNumbersFallBackToDefaults() {
        val code = CodeGen.generateCode(
            project(
                Block(id = "a", type = BlockType.SLEEP, params = mapOf("ms" to jsonText("NaN"))),
                Block(id = "b", type = BlockType.SLEEP, params = mapOf("ms" to jsonText("Infinity"))),
            ),
        )
        assertFalse(code.contains("NaN"))
        assertFalse(code.contains("Infinity"))
        assertTrue(code.contains("sleep(500);"))
    }

    @Test
    fun blankRawJsEmitsNothing() {
        val code = CodeGen.generateCode(project(Block(id = "r", type = BlockType.RAW_JS, params = mapOf("code" to jsonText("  ")))))
        assertTrue(code.contains("async function main() {\n}\n"))
    }
}
