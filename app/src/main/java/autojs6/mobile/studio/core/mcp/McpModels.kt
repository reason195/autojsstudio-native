package autojs6.mobile.studio.core.mcp

import autojs6.mobile.studio.core.net.NetErrorKind
import autojs6.mobile.studio.core.net.RetryableFailure
import kotlinx.serialization.json.JsonObject
import java.net.URI

const val CURRENT_MCP_PROTOCOL = "2026-07-28"
const val LEGACY_MCP_PROTOCOL = "2025-11-25"

enum class ProtocolMode { MODERN, LEGACY }

data class McpTool(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
)

data class McpToolsResult(
    val tools: List<McpTool>,
    val mode: ProtocolMode,
    val protocolVersion: String,
    val fallbackNotice: String? = null,
)

class McpException(
    message: String,
    val status: Int? = null,
    val rpcCode: Int? = null,
    override val kind: NetErrorKind = NetErrorKind.UNKNOWN,
    override val retryAfterMs: Long? = null,
) : IllegalStateException(message), RetryableFailure

object McpEndpoint {

    fun normalize(input: String): String {
        val value = input.trim()
        val uri = runCatching { URI(value) }.getOrNull()
            ?: throw McpException("请输入完整的 http:// 或 https:// MCP Bridge 地址。")
        if (uri.scheme != "http" && uri.scheme != "https") {
            throw McpException("Bridge 地址必须是有效的 HTTP(S) endpoint。")
        }
        if (uri.host.isNullOrBlank()) {
            throw McpException("Bridge 地址缺少主机名。")
        }
        if (uri.userInfo != null) {
            throw McpException("Bridge 地址中不能嵌入账号或密码。")
        }
        if (uri.fragment != null) {
            throw McpException("Bridge 地址不能包含 # 片段。")
        }
        return value.trimEnd('/')
    }

    fun securityWarning(endpoint: String, bearerToken: String): String? {
        val uri = runCatching { URI(endpoint) }.getOrNull() ?: return null
        if (uri.scheme != "http") return null
        return if (bearerToken.isNotBlank()) {
            "当前使用 HTTP 明文传输且配置了 Bearer token，凭证会以明文发送。请仅在可信本机或隔离局域网使用。"
        } else {
            "当前使用 HTTP 明文连接（推荐 HTTPS），请求与响应内容未经过传输层加密。"
        }
    }
}
