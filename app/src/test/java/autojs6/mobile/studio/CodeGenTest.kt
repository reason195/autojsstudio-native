package autojs6.mobile.studio

import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.SampleProject
import autojs6.mobile.studio.core.model.TARGET_AUTOJS_VERSION
import autojs6.mobile.studio.core.model.TARGET_RUNTIME
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeGenTest {

    @Test
    fun sampleProjectGeneratesExpectedAutoJs6Source() {
        val code = CodeGen.generateCode(SampleProject.project)

        assertTrue(code.startsWith("\"use strict\";"))
        assertTrue(code.contains("// Generated for AutoJs6 6.8.0+ / Rhino 2.0.0-SNAPSHOT"))
        assertTrue(code.contains("auto.waitFor();"))
        assertTrue(code.contains("text(\"签到\").findOne(5000)"))
        assertTrue(code.contains("ocr.rapid.recognizeText(image_read_timer)"))
        assertTrue(code.contains("sleep(15000);"))
        assertTrue(code.contains("desc(\"关闭\").findOne(2000)"))
        assertTrue(code.contains("main().catch((error) => console.error(error));"))
    }

    @Test
    fun whileGuardClampsMaxAndInterval() {
        val project = Project(
            id = "clamp",
            name = "clamp",
            targetVersion = TARGET_AUTOJS_VERSION,
            runtime = TARGET_RUNTIME,
            root = listOf(
                Block(
                    id = "guard",
                    type = BlockType.WHILE_GUARD,
                    params = mapOf(
                        "condition" to jsonText("!done"),
                        "max" to jsonNumber(500),
                        "interval" to jsonNumber(10),
                    ),
                    body = emptyList(),
                ),
            ),
        )

        val code = CodeGen.generateCode(project)
        assertTrue(code.contains("guard_guard < 100"))
        assertTrue(code.contains("sleep(100);"))
    }

    @Test
    fun stringsAreEscapedAsJsonLiterals() {
        val project = Project(
            id = "escape",
            name = "escape",
            root = listOf(
                Block(
                    id = "open",
                    type = BlockType.INTENT,
                    params = mapOf("url" to jsonText("https://example.com/?q=\"x\"\nline")),
                ),
            ),
        )

        val code = CodeGen.generateCode(project)
        assertTrue(code.contains("\\\"x\\\""))
        assertTrue(code.contains("\\n"))
        assertFalse(code.contains("\"https://example.com/?q=\"x\"\nline\""))
    }

    @Test
    fun modulesRenderAsFunctions() {
        val project = Project(
            id = "modules",
            name = "modules",
            modules = listOf(
                autojs6.mobile.studio.core.model.ProjectModule(
                    name = "helper",
                    params = listOf("a", "b"),
                    blocks = listOf(Block(id = "s", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(200)))),
                ),
            ),
        )

        val code = CodeGen.generateCode(project)
        assertTrue(code.contains("function helper(a, b) {"))
        assertTrue(code.contains("sleep(200);"))
    }
}
