package autojs6.mobile.studio.core.mcp

import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import autojs6.mobile.studio.core.net.NetCalls
import autojs6.mobile.studio.core.net.NetErrorKind
import autojs6.mobile.studio.core.net.NetErrors
import autojs6.mobile.studio.core.net.RetryPolicy
import autojs6.mobile.studio.core.net.withRetry
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * MCP Streamable HTTP client used only by the controller. It talks to a Bridge
 * that the user has deployed and authorized; it does not contain or emulate
 * the AutoJs6 runtime.
 */
class McpClient(
    endpoint: String,
    private val bearerToken: String = "",
    private val http: OkHttpClient = defaultHttpClient(),
) {
    val endpoint: String = McpEndpoint.normalize(endpoint)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val requestId = AtomicInteger(1)

    private var legacyProtocolVersion: String? = null
    private var legacySessionId: String? = null

    private data class HeaderDescriptor(
        val path: List<String>,
        val headerName: String,
        val valueType: String,
    )

    suspend fun listTools(): McpToolsResult = withRetry(RetryPolicy.IDEMPOTENT) { NetCalls.cancellableIo {
        val modernFailure = runCatching { listToolsModern() }
        if (modernFailure.isSuccess) {
            return@cancellableIo modernFailure.getOrThrow()
        }
        val modernError = modernFailure.exceptionOrNull()
        val legacy = runCatching { listToolsLegacy() }
        if (legacy.isSuccess) {
            val notice = "现代 MCP 协议不可用（${modernError?.message ?: "未知错误"}），已回落到旧版 initialize/session 流程。"
            return@cancellableIo legacy.getOrThrow().copy(fallbackNotice = notice)
        }
        val legacyError = legacy.exceptionOrNull()
        throw McpException(
            "MCP 连接失败。现代协议：${modernError?.message ?: "未知错误"}；旧版协议：${legacyError?.message ?: "未知错误"}",
            kind = (legacyError as? McpException)?.kind ?: NetErrorKind.UNKNOWN,
        )
    } }

    private fun listToolsModern(): McpToolsResult {
        val id = requestId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", "tools/list")
            put("params", buildJsonObject {
                put("_meta", meta(CURRENT_MCP_PROTOCOL))
            })
        }
        val response = post(
            body = body.toString(),
            headers = mapOf(
                "MCP-Protocol-Version" to CURRENT_MCP_PROTOCOL,
                "Mcp-Method" to "tools/list",
            ),
        )
        val result = readResult(response, id)
        return McpToolsResult(
            tools = parseTools(result),
            mode = ProtocolMode.MODERN,
            protocolVersion = CURRENT_MCP_PROTOCOL,
        )
    }

    private fun listToolsLegacy(): McpToolsResult {
        initializeLegacy()
        notifyInitialized()
        val id = requestId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", "tools/list")
            put("params", buildJsonObject { })
        }
        val response = post(body.toString(), legacyHeaders(), id)
        val result = readResult(response, id)
        return McpToolsResult(
            tools = parseTools(result),
            mode = ProtocolMode.LEGACY,
            protocolVersion = legacyProtocolVersion ?: LEGACY_MCP_PROTOCOL,
        )
    }

    suspend fun callTool(
        tool: McpTool,
        args: JsonObject,
        mode: ProtocolMode,
        protocolVersion: String = CURRENT_MCP_PROTOCOL,
    ): JsonElement = withRetry(RetryPolicy.CONNECT_ONLY) { NetCalls.cancellableIo {
        val id = requestId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", "tools/call")
            put("params", buildJsonObject {
                put("name", tool.name)
                put("arguments", args)
                if (mode == ProtocolMode.MODERN) put("_meta", meta(protocolVersion))
            })
        }

        val headers = when (mode) {
            ProtocolMode.MODERN -> {
                val base = mutableMapOf(
                    "MCP-Protocol-Version" to protocolVersion,
                    "Mcp-Method" to "tools/call",
                    "Mcp-Name" to encodeHeaderValue(tool.name),
                )
                base.putAll(parameterHeaders(tool, args))
                base
            }
            ProtocolMode.LEGACY -> legacyHeaders().toMutableMap()
        }
        val response = post(body.toString(), headers, id)
        readResult(response, id)
    } }

    fun close() {
        runCatching { http.dispatcher.executorService.shutdown() }
    }

    private fun initializeLegacy() {
        if (legacyProtocolVersion != null) return
        val id = requestId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", "initialize")
            put("params", buildJsonObject {
                put("protocolVersion", LEGACY_MCP_PROTOCOL)
                put("capabilities", buildJsonObject { })
                put("clientInfo", buildJsonObject {
                    put("name", "AutoJs6MobileStudio")
                    put("version", "1.0.0")
                })
            })
        }
        val response = post(body.toString(), emptyMap(), id)
        val protocol = response.first["result"]?.jsonObject
            ?.get("protocolVersion")?.jsonPrimitive?.contentOrNull
            ?: throw McpException("Legacy initialize 响应缺少协商的 protocolVersion。")
        if (protocol !in setOf("2025-11-25", "2025-06-18", "2025-03-26")) {
            throw McpException("Bridge 协商了尚未支持的旧协议版本 $protocol。")
        }
        legacyProtocolVersion = protocol
        response.second["mcp-session-id"]?.let { legacySessionId = it }
    }

    private fun notifyInitialized() {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/initialized")
        }
        post(body.toString(), legacyHeaders(), null, expectBody = false)
    }

    private fun legacyHeaders(): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        legacyProtocolVersion?.let { headers["MCP-Protocol-Version"] = it }
        legacySessionId?.let { headers["MCP-Session-Id"] = it }
        return headers
    }

    private fun post(
        body: String,
        headers: Map<String, String>,
        id: Int? = null,
        expectBody: Boolean = true,
    ): Pair<JsonObject, Map<String, String>> {
        val builder = Request.Builder()
            .url(endpoint)
            .post(body.toRequestBody(mediaType))
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
        if (bearerToken.isNotBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        headers.forEach { (key, value) -> builder.header(key, value) }

        try {
            NetCalls.track(http.newCall(builder.build())).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw McpException(
                        statusMessage(response.code, text),
                        status = response.code,
                        kind = NetErrors.fromStatus(response.code),
                        retryAfterMs = NetErrors.parseRetryAfterMillis(response.header("Retry-After")),
                    )
                }
                val responseHeaders = mutableMapOf<String, String>()
                response.header("mcp-session-id")?.let { responseHeaders["mcp-session-id"] = it }
                if (!expectBody || text.isBlank()) {
                    return JsonObject(emptyMap()) to responseHeaders
                }
                val parsed = parseResponse(text, response.header("Content-Type").orEmpty(), id)
                return parsed to responseHeaders
            }
        } catch (error: IOException) {
            val kind = NetErrors.fromIo(error)
            val message = if (kind == NetErrorKind.TIMEOUT) {
                "MCP 请求超时，请检查 Bridge 是否在线且与手机网络互通。"
            } else {
                "无法连接 MCP Bridge：${error.message ?: "网络错误"}"
            }
            throw McpException(message, kind = kind)
        }
    }

    private fun readResult(
        response: Pair<JsonObject, Map<String, String>>,
        id: Int,
    ): JsonElement {
        val envelope = response.first
        val rpcError = envelope["error"] as? JsonObject
        if (rpcError != null) {
            val code = rpcError["code"]?.jsonPrimitive?.intOrNull
            val message = rpcError["message"]?.jsonPrimitive?.contentOrNull ?: "MCP JSON-RPC 错误"
            throw McpException(message, rpcCode = code)
        }
        return envelope["result"] ?: throw McpException("MCP 响应缺少 result（请求 id=$id）。")
    }

    private fun parseResponse(text: String, contentType: String, expectedId: Int?): JsonObject {
        if (contentType.contains("text/event-stream", ignoreCase = true)) {
            val events = mutableListOf<String>()
            val data = StringBuilder()
            text.lineSequence().forEach { line ->
                when {
                    line.startsWith("data:") -> data.append(line.removePrefix("data:").trim())
                    line.isBlank() && data.isNotEmpty() -> {
                        events += data.toString()
                        data.clear()
                    }
                }
            }
            if (data.isNotEmpty()) events += data.toString()
            for (event in events) {
                val parsed = runCatching { json.parseToJsonElement(event).jsonObject }.getOrNull()
                    ?: continue
                if (parsed.containsKey("result") || parsed.containsKey("error")) return parsed
            }
            throw McpException("MCP SSE 响应中没有可解析的 JSON-RPC 消息。")
        }

        val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw McpException("MCP 响应不是有效 JSON。")
        if (parsed["jsonrpc"] == null && parsed["result"] == null && parsed["error"] == null) {
            throw McpException("MCP 响应不是 JSON-RPC 消息。")
        }
        return parsed
    }

    private fun parseTools(result: JsonElement): List<McpTool> {
        val array = (result as? JsonObject)?.get("tools") as? JsonArray
            ?: throw McpException("tools/list 结果缺少 tools 数组。")
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val schema = obj["inputSchema"] as? JsonObject ?: return@mapNotNull null
            if (name.isEmpty()) return@mapNotNull null
            McpTool(
                name = name,
                description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                inputSchema = schema,
            )
        }
    }

    private fun meta(protocolVersion: String): JsonObject = buildJsonObject {
        put("io.modelcontextprotocol/protocolVersion", protocolVersion)
        put("io.modelcontextprotocol/clientInfo", buildJsonObject {
            put("name", "AutoJs6MobileStudio")
            put("version", "1.0.0")
        })
        put("io.modelcontextprotocol/clientCapabilities", buildJsonObject { })
    }

    private fun parameterHeaders(tool: McpTool, args: JsonObject): Map<String, String> {
        val descriptors = mutableListOf<HeaderDescriptor>()
        inspectHeaderExtensions(tool.inputSchema, emptyList(), descriptors)
        val result = mutableMapOf<String, String>()
        descriptors.forEach { descriptor ->
            val value = valueAt(args, descriptor.path)
            val text = when {
                value is JsonPrimitive && descriptor.valueType == "string" && value.isString ->
                    value.contentOrNull
                value is JsonPrimitive && descriptor.valueType == "integer" ->
                    value.intOrNull?.toString()
                value is JsonPrimitive && descriptor.valueType == "boolean" ->
                    value.contentOrNull
                else -> null
            }
            if (text != null) result[descriptor.headerName] = encodeHeaderValue(text)
        }
        return result
    }

    private fun inspectHeaderExtensions(
        schema: JsonElement,
        path: List<String>,
        out: MutableList<HeaderDescriptor>,
    ) {
        val obj = schema as? JsonObject ?: return
        val header = obj["x-mcp-header"]?.jsonPrimitive?.contentOrNull
        if (!header.isNullOrBlank()) {
            val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (type in setOf("string", "integer", "boolean")) {
                out += HeaderDescriptor(path, header, type)
            }
        }
        val properties = obj["properties"] as? JsonObject ?: return
        properties.forEach { (key, value) ->
            inspectHeaderExtensions(value, path + key, out)
        }
    }

    private fun valueAt(value: JsonElement, path: List<String>): JsonElement? {
        var current: JsonElement = value
        for (segment in path) {
            current = (current as? JsonObject)?.get(segment) ?: return null
        }
        return current
    }

    private fun encodeHeaderValue(value: String): String {
        val unsafe = value.any { it < ' ' || it > '~' } ||
            value.startsWith(" ") || value.endsWith(" ") ||
            (value.startsWith("=?base64?") && value.endsWith("?="))
        if (!unsafe) return value
        val bytes = value.toByteArray(Charsets.UTF_8)
        return "=?base64?${Base64.encodeToString(bytes, Base64.NO_WRAP)}?="
    }

    private fun statusMessage(status: Int, body: String): String {
        if (status == 401 || status == 403) return "MCP Bridge 拒绝了请求（HTTP $status），请检查 Bearer token 与配对状态。"
        if (status == 404) return "MCP endpoint 不存在（HTTP 404），请检查路径是否包含 /mcp。"
        val preview = body.take(180).replace(Regex("\\s+"), " ").trim()
        return if (preview.isEmpty()) {
            "MCP 请求失败（HTTP $status）。"
        } else {
            "MCP 请求失败（HTTP $status）：$preview"
        }
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
