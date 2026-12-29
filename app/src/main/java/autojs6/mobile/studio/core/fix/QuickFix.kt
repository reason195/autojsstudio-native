package autojs6.mobile.studio.core.fix

import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.model.Block
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.Diagnostic
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.core.model.jsonNumber
import autojs6.mobile.studio.core.model.jsonText
import autojs6.mobile.studio.core.model.longParam
import autojs6.mobile.studio.core.model.stringParam

/**
 * One-tap fixes for diagnostics that can be resolved deterministically inside
 * the Block DSL. Everything else stays a manual instruction.
 *
 * 支持三类确定性修复：
 * - EMPTY_CATCH：给空 catch 补 console.warn(error);
 * - UNBOUNDED_LOOP：恒真 WHILE_GUARD 补有界 max/interval；原始 JS 的 while(true)/for(;;) 改写为有界 for（只改循环头，不动 body）
 * - FIND_ONE_NO_TIMEOUT：选择器块补默认超时 3000ms；原始 JS 的 .findOne() 改为 .findOne(3000)
 */
object QuickFix {

    const val DEFAULT_FIND_TIMEOUT_MS = 3000L
    const val DEFAULT_GUARD_MAX = 10L
    const val DEFAULT_GUARD_INTERVAL_MS = 500L

    fun canFix(diagnostic: Diagnostic): Boolean = when (diagnostic.code) {
        Diagnose.Codes.EMPTY_CATCH,
        Diagnose.Codes.UNBOUNDED_LOOP,
        Diagnose.Codes.FIND_ONE_NO_TIMEOUT,
        -> true
        else -> false
    }

    fun apply(project: Project, diagnostic: Diagnostic, lineBlocks: List<String?> = emptyList()): Result<Project> =
        runCatching {
            when (diagnostic.code) {
                Diagnose.Codes.EMPTY_CATCH -> fixEmptyCatch(project, diagnostic, lineBlocks)
                Diagnose.Codes.UNBOUNDED_LOOP -> fixUnboundedLoop(project, diagnostic, lineBlocks)
                Diagnose.Codes.FIND_ONE_NO_TIMEOUT -> fixFindOneTimeout(project, diagnostic, lineBlocks)
                else -> throw IllegalArgumentException("该诊断需要手动修复。")
            }
        }

    private fun findCandidate(
        project: Project,
        diagnostic: Diagnostic,
        lineBlocks: List<String?>,
    ): BlockTreeOps.BlockRef? {
        val ownId = diagnostic.line?.let { line ->
            lineBlocks.getOrNull(line - 1)
                ?: (1..6).firstNotNullOfOrNull { delta ->
                    lineBlocks.getOrNull(line - 1 - delta) ?: lineBlocks.getOrNull(line - 1 + delta)
                }
        }
        return ownId?.let { BlockTreeOps.findById(project, it) }
    }

    private fun fixEmptyCatch(project: Project, diagnostic: Diagnostic, lineBlocks: List<String?>): Project {
        val candidate = findCandidate(project, diagnostic, lineBlocks)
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
            params = mapOf("code" to jsonText("console.warn($errorVar);"))
        )
        return BlockTreeOps.replaceBlock(
            project,
            candidate.path,
            candidate.index,
            candidate.block.copy(catchBlocks = listOf(warn)),
        )
    }

    private val unboundedLoopPattern = Regex("\\bwhile\\s*\\(\\s*(?:true|1)\\s*\\)\\s*\\{|\\bfor\\s*\\(\\s*;\\s*;\\s*\\)\\s*\\{")

    private fun fixUnboundedLoop(project: Project, diagnostic: Diagnostic, lineBlocks: List<String?>): Project {
        val located = findCandidate(project, diagnostic, lineBlocks)
        // 原始 JS：while(true) { / for(;;) { 改写为有界 for 循环头（不动 body）。
        located?.takeIf { it.block.type == BlockType.RAW_JS && unboundedLoopPattern.containsMatchIn(it.block.stringParam("code")) }?.let { ref ->
            return replaceRawJs(project, ref) { code -> boundLoopsIn(code) }
        }
        val guard = located?.takeIf { it.block.type == BlockType.WHILE_GUARD && isAlwaysTrue(it.block.stringParam("condition")) }
            ?: BlockTreeOps.flatten(project).firstOrNull {
                it.block.type == BlockType.WHILE_GUARD && isAlwaysTrue(it.block.stringParam("condition"))
            }
        if (guard != null) {
            val current = guard.block
            val max = current.longParam("max", DEFAULT_GUARD_MAX).takeIf { it in 1..100 } ?: DEFAULT_GUARD_MAX
            val interval = current.longParam("interval", DEFAULT_GUARD_INTERVAL_MS).coerceAtLeast(100)
            val params = current.params.toMutableMap().apply {
                this["condition"] = jsonText("true")
                this["max"] = jsonNumber(max)
                this["interval"] = jsonNumber(interval)
            }
            return BlockTreeOps.replaceBlock(project, guard.path, guard.index, current.copy(params = params))
        }
        // 兜底：任意原始 JS 中含恒真循环模式。
        BlockTreeOps.flatten(project).firstOrNull {
            it.block.type == BlockType.RAW_JS && unboundedLoopPattern.containsMatchIn(it.block.stringParam("code"))
        }?.let { ref -> return replaceRawJs(project, ref) { code -> boundLoopsIn(code) } }
        throw IllegalArgumentException("未找到可修复的恒真循环（问题可能来自原始 JS 片段）。")
    }

    private fun boundLoopsIn(code: String): String {
        var n = 0
        return unboundedLoopPattern.replace(code) {
            val v = "_guard${n++}"
            "for (let $v = 0; $v < $DEFAULT_GUARD_MAX; $v++) {"
        }
    }

    private fun replaceRawJs(project: Project, ref: BlockTreeOps.BlockRef, transform: (String) -> String): Project {
        val code = ref.block.stringParam("code")
        val params = ref.block.params.toMutableMap().apply { this["code"] = jsonText(transform(code)) }
        return BlockTreeOps.replaceBlock(project, ref.path, ref.index, ref.block.copy(params = params))
    }

    private fun isAlwaysTrue(condition: String): Boolean {
        val trimmed = condition.trim()
        return trimmed == "true" || trimmed == "1" || trimmed == "!!true"
    }

    private val selectorTypes = setOf(
        BlockType.CLICK_SELECTOR,
        BlockType.LONG_CLICK_SELECTOR,
        BlockType.SET_TEXT_SELECTOR,
        BlockType.WAIT_FOR_SELECTOR,
    )

    private val emptyFindOne = Regex("\\.findOne\\s*\\(\\s*\\)")

    private fun fixFindOneTimeout(project: Project, diagnostic: Diagnostic, lineBlocks: List<String?>): Project {
        fun needsTimeout(block: Block): Boolean =
            block.type in selectorTypes &&
                block.stringParam("timeout").trim().toDoubleOrNull()?.takeIf { it.isFinite() } == null

        val located = findCandidate(project, diagnostic, lineBlocks)
        if (located != null && needsTimeout(located.block)) {
            val params = located.block.params.toMutableMap().apply { this["timeout"] = jsonNumber(DEFAULT_FIND_TIMEOUT_MS) }
            return BlockTreeOps.replaceBlock(project, located.path, located.index, located.block.copy(params = params))
        }
        if (located?.block?.type == BlockType.RAW_JS && emptyFindOne.containsMatchIn(located.block.stringParam("code"))) {
            return replaceRawJs(project, located) { code -> emptyFindOne.replace(code, ".findOne($DEFAULT_FIND_TIMEOUT_MS)") }
        }
        BlockTreeOps.flatten(project).firstOrNull { needsTimeout(it.block) }?.let { ref ->
            val params = ref.block.params.toMutableMap().apply { this["timeout"] = jsonNumber(DEFAULT_FIND_TIMEOUT_MS) }
            return BlockTreeOps.replaceBlock(project, ref.path, ref.index, ref.block.copy(params = params))
        }
        BlockTreeOps.flatten(project).firstOrNull {
            it.block.type == BlockType.RAW_JS && emptyFindOne.containsMatchIn(it.block.stringParam("code"))
        }?.let { ref -> return replaceRawJs(project, ref) { code -> emptyFindOne.replace(code, ".findOne($DEFAULT_FIND_TIMEOUT_MS)") } }
        throw IllegalArgumentException("未找到可修复的 findOne()（问题可能来自原始 JS 片段）。")
    }
}
