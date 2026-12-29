package autojs6.mobile.studio

import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.fix.QuickFix
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import autojs6.mobile.studio.core.model.stringParam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickFixExtendedTest {

    private fun diagnose(project: Project) = Diagnose.diagnose(CodeGen.generateCode(project), DevicePlugins())

    @Test
    fun unboundedLoopFixBoundsRawJsLoop() {
        // 恒真循环诊断只来自原始 JS（WHILE_GUARD 生成的是带上限的 for），修复应改写循环头。
        val project = Project(
            id = "loop", name = "loop",
            root = listOf(
                Block(id = "raw", type = BlockType.RAW_JS, params = mapOf("code" to jsonText("while (true) {\\n  back();\\n}"))),
            ),
        )
        val diag = diagnose(project).first { it.code == Diagnose.Codes.UNBOUNDED_LOOP }
        assertTrue(QuickFix.canFix(diag))
        val generated = CodeGen.generate(project)
        val fixed = QuickFix.apply(project, diag, generated.lineBlocks).getOrThrow()
        val code = fixed.root.first().stringParam("code")
        assertTrue(code.contains("for (let _guard0 = 0; _guard0 < 10; _guard0++) {"))
        assertTrue(code.contains("back();"))
        assertTrue(diagnose(fixed).none { it.code == Diagnose.Codes.UNBOUNDED_LOOP })
    }

    @Test
    fun findOneTimeoutFixAddsDefaultTimeoutToRawJs() {
        // findOne() 无超时同样来自原始 JS（选择器积木默认带 3000），修复应补上超时参数。
        val project = Project(
            id = "sel", name = "sel",
            root = listOf(
                Block(id = "raw", type = BlockType.RAW_JS, params = mapOf("code" to jsonText("const n = text('签到').findOne();"))),
            ),
        )
        val diag = diagnose(project).first { it.code == Diagnose.Codes.FIND_ONE_NO_TIMEOUT }
        assertTrue(QuickFix.canFix(diag))
        val generated = CodeGen.generate(project)
        val fixed = QuickFix.apply(project, diag, generated.lineBlocks).getOrThrow()
        assertTrue(fixed.root.first().stringParam("code").contains(".findOne(3000)"))
        assertTrue(diagnose(fixed).none { it.code == Diagnose.Codes.FIND_ONE_NO_TIMEOUT })
    }

    @Test
    fun unsupportedDiagnosticStillReportedAsManual() {
        val project = Project(
            id = "raw", name = "raw",
            root = listOf(
                Block(id = "r", type = BlockType.RAW_JS, params = mapOf("code" to jsonText("eval('1')"))),
            ),
        )
        val diag = diagnose(project).first { it.code == Diagnose.Codes.DYNAMIC_EVAL }
        assertTrue(!QuickFix.canFix(diag))
        assertTrue(QuickFix.apply(project, diag, emptyList()).isFailure)
    }
}
