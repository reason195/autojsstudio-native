package autojs6.mobile.studio.core.ai

import autojs6.mobile.studio.core.net.NetErrorKind
import autojs6.mobile.studio.core.net.RetryableFailure
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

@Serializable
enum class AiProviderKind {
    @SerialName("openai-compatible")
    OPENAI_COMPATIBLE,

    @SerialName("local-openai-compatible")
    LOCAL_OPENAI_COMPATIBLE,
}

@Serializable
data class AiServiceProfile(
    val id: String,
    val name: String,
    val provider: AiProviderKind,
    val baseUrl: String,
    val model: String,
)

@Serializable
data class AiServiceIndex(
    val profiles: List<AiServiceProfile> = emptyList(),
    val defaultProfileId: String? = null,
)

data class AiServiceCredentials(
    val profile: AiServiceProfile,
    val apiKey: String,
)

data class ChatToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

data class ChatMessage(
    val role: String,
    val content: String?,
    val toolCalls: JsonArray? = null,
    val toolCallId: String? = null,
)

data class ChatCompletion(
    val content: String,
    val toolCalls: List<ChatToolCall>,
)

data class AgentToolCallLog(
    val id: String,
    val name: String,
    val argumentsText: String,
    val arguments: JsonElement? = null,
    val status: AgentToolStatus = AgentToolStatus.RUNNING,
    val resultText: String? = null,
    val error: String? = null,
)

enum class AgentToolStatus { RUNNING, OK, ERROR }

sealed interface AgentEvent {
    data class Assistant(val content: String) : AgentEvent
    data class Tool(val call: AgentToolCallLog) : AgentEvent
    data class Notice(val message: String) : AgentEvent
    data class Failure(val message: String) : AgentEvent
}

class AiServiceNotConfiguredException :
    IllegalStateException("尚未配置 AI 服务。请先在 AI 设置中添加服务并设为默认。")

class AiValidationException(message: String) : IllegalArgumentException(message)

class AiRequestException(
    message: String,
    override val kind: NetErrorKind = NetErrorKind.UNKNOWN,
    val status: Int? = null,
    override val retryAfterMs: Long? = null,
) : IllegalStateException(message), RetryableFailure
