package autojs6.mobile.studio

import autojs6.mobile.studio.core.ai.AiSchemaValidator
import autojs6.mobile.studio.core.block.BlockMetadataCatalog
import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeGenSelectorBlocksTest {

    private fun gen(vararg blocks: Block) = CodeGen.generateCode(Project(id = "p", name = "p", root = blocks.toList()))

    @Test
    fun classNameDepthIndexSelector() {
        val code = gen(
            Block("c", BlockType.CLICK_SELECTOR, mapOf(
                "className" to jsonText("android.widget.Button"),
                "depth" to jsonNumber(5),
                "indexInParent" to jsonNumber(2),
                "timeout" to jsonNumber(1000),
            )),
        )
        assertTrue(code, code.contains("className(\"android.widget.Button\").depth(5).indexInParent(2).findOne(1000)"))
    }

    @Test
    fun longClickAndSetTextAndWait() {
        val code = gen(
            Block("l", BlockType.LONG_CLICK_SELECTOR, mapOf("id" to jsonText("btn"))),
            Block("s", BlockType.SET_TEXT_SELECTOR, mapOf("text" to jsonText("搜索"), "input" to jsonText("a\"b"))),
            Block("w", BlockType.WAIT_FOR_SELECTOR, mapOf("desc" to jsonText("ok"), "timeout" to jsonNumber(500))),
        )
        assertTrue(code.contains("const node_l = id(\"btn\").findOne(3000);\n  if (node_l) node_l.longClick();"))
        assertTrue(code.contains("node_s.setText(\"a\\\"b\");"))
        assertTrue(code.contains("if (!desc(\"ok\").findOne(500)) {"))
        assertTrue(code.contains("throw new Error("))
    }

    @Test
    fun clickPointClickOrPress() {
        val code = gen(
            Block("a", BlockType.CLICK_POINT, mapOf("x" to jsonNumber(10), "y" to jsonNumber(20))),
            Block("b", BlockType.CLICK_POINT, mapOf("x" to jsonNumber(1), "y" to jsonNumber(2), "longPressMs" to jsonNumber(800))),
        )
        assertTrue(code.contains("click(10, 20);"))
        assertTrue(code.contains("press(1, 2, 800);"))
    }

    @Test
    fun newTypesAreEditableWithDefaultsAndRoundTrip() {
        val types = listOf(BlockType.LONG_CLICK_SELECTOR, BlockType.SET_TEXT_SELECTOR, BlockType.WAIT_FOR_SELECTOR, BlockType.CLICK_POINT)
        types.forEach {
            assertTrue(BlockMetadataCatalog.isEditable(it))
            assertTrue(BlockTreeOps.defaultParams(it).isNotEmpty())
            assertEquals(it, BlockType.fromWireName(it.wireName))
        }
        val block = Block("x", BlockType.SET_TEXT_SELECTOR, mapOf("input" to jsonText("hi")))
        val encoded = Json.encodeToString(Block.serializer(), block)
        assertTrue(encoded.contains("\"setTextSelector\""))
        assertEquals(block, Json.decodeFromString(Block.serializer(), encoded))
    }

    @Test
    fun aiValidatorAcceptsNewSelectorParams() {
        val project = Json.parseToJsonElement(
            """{"id":"p","name":"p","targetVersion":"6.8.0+","runtime":"Rhino 2.0.0-SNAPSHOT","modules":[],
            "root":[{"id":"a","type":"setTextSelector","params":{"className":"android.widget.EditText","depth":3,"input":"x"}},
            {"id":"b","type":"clickPoint","params":{"x":1,"y":2,"longPressMs":600}}]}""",
        ).jsonObject
        assertEquals(2, AiSchemaValidator.validateProject(project).root.size)
    }
}
