package autojs6.mobile.studio.core.fix

import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonText
import autojs6.mobile.studio.core.model.stringParam

/**
 * One-tap fixes for diagnostics that can be resolved deterministically inside
 * the Block DSL. Everything else stays a manual instruction.
 */
object QuickFix {

    fun canFix(diagnostic: Diagnostic): Boolean = diagnostic.code == Diagnose.Codes.EMPTY_CATCH

    fun apply(project: Project, diagnostic: Diagnostic, lineBlocks: List<String?> = emptyList()): Result<Project> =
        runCatching {
            when (diagnostic.code) {
                Diagnose.Codes.EMPTY_CATCH -> fixEmptyCatch(project, diagnostic, lineBlocks)
                else -> throw IllegalArgumentException("该诊断需要手动修复。")
            }
        }

    private fun fixEmptyCatch(project: Project, diagnostic: Diagnostic, lineBlocks: List<String?>): Project {
        val ownId = diagnostic.line?.let { lineBlocks.getOrNull(it - 1) }
        val candidate = ownId
            ?.let { BlockTreeOps.findById(project, it) }
            ?.takeIf { it.block.type == BlockType.TRY_CATCH && it.block.catchBlocks.isNullOrEmpty() }
            ?: BlockTreeOps.flatten(project).firstOrNull {
                it.block.type == BlockType.TRY_CATCH && it.block.catchBlocks.isNullOrEmpty()
            }
            ?: throw IllegalArgumentException("未找到空的 catch 积木（问题可能来自原始 JS 片段）。")

        val rawVar = candidate.block.stringParam("error", "error").trim().ifEmpty { "error" }
        val errorVar = rawVar.replace(Regex("[^A-Za-z0-9_$]"), "_").let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }
        val warn = Block(
            id = BlockTreeOps.uniqueBlockId(project, "rawJs"),
            type = BlockType.RAW_JS,
            params = mapOf("code" to jsonText("console.warn($errorVar);")),
        )
        return BlockTreeOps.replaceBlock(
            project,
            candidate.path,
            candidate.index,
            candidate.block.copy(catchBlocks = listOf(warn)),
        )
    }
}
