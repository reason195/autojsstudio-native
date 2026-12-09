package autojs6.mobile.studio.core.inspector

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Remote (MCP / AutoJs6 bridge) inspector protocol helpers. Pure logic only;
 * the actual call goes through McpHolder.call(tool, args).
 *
 * Mirrors autojs6-studio: `ui_dump(format=json, maxNodes<=400, maxDepth<=32, visibleOnly=true)`.
 */
object RemoteInspector {
    const val DUMP_TOOL = "ui_dump"
    const val MAX_NODES = 400
    const val MAX_DEPTH = 32
    /** Candidate screenshot tools on the bridge, tried in order (first one present wins). */
    val SCREENSHOT_TOOLS = listOf("screen_capture", "capture_screen", "screenshot", "images_capture")

    fun dumpArgs(maxNodes: Int = MAX_NODES, maxDepth: Int = MAX_DEPTH, visibleOnly: Boolean = true): JsonObject = buildJsonObject {
        put("format", "json")
        put("maxNodes", maxNodes.coerceIn(1, MAX_NODES))
        put("maxDepth", maxDepth.coerceIn(1, MAX_DEPTH))
        put("visibleOnly", visibleOnly)
    }

    /** Picks the dump tool name among the tools the server advertised (exact, then suffix match). */
    fun pickDumpTool(available: Collection<String>): String? =
        available.firstOrNull { it == DUMP_TOOL } ?: available.firstOrNull { it.endsWith("_$DUMP_TOOL") || it.endsWith(".$DUMP_TOOL") }

    fun pickScreenshotTool(available: Collection<String>): String? =
        SCREENSHOT_TOOLS.firstOrNull { it in available }
}
