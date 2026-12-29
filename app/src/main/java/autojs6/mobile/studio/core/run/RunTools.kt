package autojs6.mobile.studio.core.run

import autojs6.mobile.studio.core.mcp.McpTool
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Detects the "run a script" tool exposed by an AutoJs6 MCP bridge. */
object RunTools {

    private val NAME_PRIORITY = listOf(
        "run_script", "execute_script", "exec_script", "script_run", "run_code",
        "execute_code", "eval_script", "run", "execute", "eval",
    )

    fun pick(tools: List<McpTool>): McpTool? {
        NAME_PRIORITY.forEach { name ->
            tools.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }
        }
        return tools.firstOrNull { tool ->
            val name = tool.name.lowercase()
            ("run" in name || "exec" in name || "eval" in name) &&
                ("script" in name || "code" in name || "js" in name || "javascript" in name)
        } ?: tools.firstOrNull { tool ->
            val name = tool.name.lowercase()
            val desc = tool.description.lowercase()
            (name == "run" || name == "execute" || name == "eval") ||
                (("运行" in tool.description || "执行" in tool.description) &&
                    ("脚本" in tool.description || "script" in desc || "code" in desc))
        }
    }

    /** Maps the script source and filename onto the tool's declared input schema. */
    fun buildArgs(tool: McpTool, code: String, filename: String): JsonObject {
        val properties = (tool.inputSchema["properties"] as? JsonObject)?.keys.orEmpty()
        return buildJsonObject {
            val codeKey = listOf("code", "script", "source", "sourceCode", "content", "js", "text")
                .firstOrNull { it in properties }
            if (codeKey != null) {
                put(codeKey, JsonPrimitive(code))
            } else {
                put("code", JsonPrimitive(code))
            }
            if (properties.isNotEmpty()) {
                val nameKey = listOf("filename", "fileName", "name", "path", "file")
                    .firstOrNull { it in properties }
                if (nameKey != null) put(nameKey, JsonPrimitive(filename))
            }
        }
    }
}
