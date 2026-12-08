package autojs6.mobile.studio

import autojs6.mobile.studio.core.ai.AiSchemaValidator
import autojs6.mobile.studio.core.ai.AiValidationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AiSchemaValidatorTest {

    private fun validJson(
        root: String = """[{"id":"wait","type":"waitForAccessibility"}]""",
        summary: String = "已生成流程",
        extraProject: String = "",
    ): String = """
        {
          "project": {
            "id": "flow-1",
            "name": "测试项目",
            "targetVersion": "6.8.0+",
            "runtime": "Rhino 2.0.0-SNAPSHOT",
            "root": $root,
            "modules": []$extraProject
          },
          "summary": "$summary"
        }
    """.trimIndent()

    @Test
    fun acceptsValidRewrite() {
        val result = AiSchemaValidator.parseRewrite(validJson())
        assertEquals("flow-1", result.project.id)
        assertEquals(1, result.project.root.size)
        assertEquals("已生成流程", result.summary)
    }

    @Test
    fun acceptsMarkdownFence() {
        val result = AiSchemaValidator.parseRewrite("```json\n${validJson()}\n```")
        assertEquals("测试项目", result.project.name)
    }

    @Test
    fun rejectsRawJs() {
        val json = validJson(root = """[{"id":"raw","type":"rawJs","params":{"code":"console.log(1)"}}]""")
        expectFailure(json, "不支持或不允许")
    }

    @Test
    fun rejectsUnsafeConditionFunctionCall() {
        val json = validJson(
            root = """[{"id":"cond","type":"if","params":{"condition":"doSomething()"}}]""",
        )
        expectFailure(json, "condition")
    }

    @Test
    fun rejectsUnknownParameter() {
        val json = validJson(
            root = """[{"id":"s","type":"sleep","params":{"ms":1000,"evil":"x"}}]""",
        )
        expectFailure(json, "不支持参数")
    }

    @Test
    fun rejectsDuplicateIds() {
        val json = validJson(
            root = """[{"id":"dup","type":"sleep"},{"id":"dup","type":"back"}]""",
        )
        expectFailure(json, "唯一")
    }

    @Test
    fun rejectsNonScalarLoopList() {
        val json = validJson(
            root = """[{"id":"f","type":"forOf","params":{"item":"item","list":"[{},{}]"}}]""",
        )
        expectFailure(json, "forOf.list")
    }

    @Test
    fun acceptsScalarLoopList() {
        val json = validJson(
            root = """[{"id":"f","type":"forOf","params":{"item":"item","list":"[\"a\", 2, true]"}}]""",
        )
        val result = AiSchemaValidator.parseRewrite(json)
        assertEquals(1, result.project.root.size)
    }

    @Test
    fun acceptsNullOptionalSlotsAndParams() {
        val json = validJson(
            root = """[
              {"id":"cond","type":"if","params":{"condition":"ready"},"body":null,"else":null,"catch":null},
              {"id":"s","type":"sleep","params":null}
            ]""",
        )
        val result = AiSchemaValidator.parseRewrite(json)
        assertEquals(2, result.project.root.size)
        assertTrue(result.project.root.first().body == null)
    }

    @Test
    fun rejectsUnknownTopLevelField() {
        val json = validJson(extraProject = ",\n\"debug\": true")
        expectFailure(json, "不支持的字段")
    }

    @Test
    fun rejectsOversizedSummary() {
        val json = validJson(summary = "x".repeat(241))
        expectFailure(json, "summary")
    }

    private fun expectFailure(json: String, messagePart: String) {
        try {
            AiSchemaValidator.parseRewrite(json)
            fail("Expected AiValidationException")
        } catch (error: AiValidationException) {
            assertTrue(
                "Expected '${error.message}' to contain '$messagePart'",
                error.message.orEmpty().contains(messagePart),
            )
        }
    }
}
