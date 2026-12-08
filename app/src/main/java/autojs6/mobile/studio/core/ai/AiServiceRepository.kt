package autojs6.mobile.studio.core.ai

import autojs6.mobile.studio.core.store.SecureStore
import kotlinx.serialization.json.Json
import java.net.URI
import java.util.UUID

class AiServiceRepository(private val secureStore: SecureStore) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun index(): AiServiceIndex {
        val raw = secureStore.get(INDEX_KEY) ?: return AiServiceIndex()
        return runCatching { json.decodeFromString(AiServiceIndex.serializer(), raw) }
            .getOrElse { AiServiceIndex() }
            .let { normalize(it) }
    }

    fun credentials(profileId: String): AiServiceCredentials? {
        val index = index()
        val profile = index.profiles.firstOrNull { it.id == profileId } ?: return null
        val key = secureStore.get(keyFor(profile.id)).orEmpty()
        if (profile.provider == AiProviderKind.OPENAI_COMPATIBLE && key.isBlank()) {
            throw IllegalStateException("“${profile.name}”没有可用的 API Key，请在 AI 设置中更新配置。")
        }
        return AiServiceCredentials(profile, key)
    }

    fun defaultCredentials(): AiServiceCredentials? {
        val index = index()
        val profileId = index.defaultProfileId ?: index.profiles.firstOrNull()?.id ?: return null
        return credentials(profileId)
    }

    fun save(
        existingId: String?,
        name: String,
        provider: AiProviderKind,
        baseUrl: String,
        model: String,
        apiKey: String,
        clearStoredKey: Boolean = false,
    ): AiServiceIndex {
        val cleanName = name.trim()
        val cleanModel = model.trim()
        require(cleanName.isNotEmpty()) { "请为这个服务填写名称。" }
        require(cleanModel.isNotEmpty()) { "请填写模型名称。" }
        val normalizedBaseUrl = normalizeBaseUrl(baseUrl, provider)

        val current = index()
        val existing = existingId?.let { id -> current.profiles.firstOrNull { it.id == id } }
        if (existingId != null && existing == null) {
            throw IllegalStateException("找不到要编辑的本机 AI 服务配置。")
        }
        val id = existing?.id ?: UUID.randomUUID().toString().take(30)
        val newKey = apiKey.trim()
        val oldKey = secureStore.get(keyFor(id)).orEmpty()
        val resultingKey = if (clearStoredKey) newKey else newKey.ifBlank { oldKey }
        if (provider == AiProviderKind.OPENAI_COMPATIBLE && resultingKey.isBlank()) {
            throw IllegalStateException("云端兼容服务需要 API Key；本地/局域网服务可不填写。")
        }

        when {
            newKey.isNotBlank() -> secureStore.put(keyFor(id), newKey)
            clearStoredKey -> secureStore.remove(keyFor(id))
        }

        val profile = AiServiceProfile(
            id = id,
            name = cleanName,
            provider = provider,
            baseUrl = normalizedBaseUrl,
            model = cleanModel,
        )
        val profiles = if (existing == null) {
            current.profiles + profile
        } else {
            current.profiles.map { if (it.id == id) profile else it }
        }
        val next = AiServiceIndex(
            profiles = profiles,
            defaultProfileId = current.defaultProfileId ?: id,
        )
        persist(next)
        return next
    }

    fun setDefault(profileId: String): AiServiceIndex {
        val current = index()
        require(current.profiles.any { it.id == profileId }) { "找不到要设为默认的 AI 服务。" }
        val next = current.copy(defaultProfileId = profileId)
        persist(next)
        return next
    }

    fun delete(profileId: String): AiServiceIndex {
        val current = index()
        if (current.profiles.none { it.id == profileId }) return current
        secureStore.remove(keyFor(profileId))
        val profiles = current.profiles.filterNot { it.id == profileId }
        val next = AiServiceIndex(
            profiles = profiles,
            defaultProfileId = if (current.defaultProfileId == profileId) {
                profiles.firstOrNull()?.id
            } else {
                current.defaultProfileId
            },
        )
        persist(next)
        return next
    }

    private fun persist(index: AiServiceIndex) {
        val normalized = normalize(index)
        secureStore.put(INDEX_KEY, json.encodeToString(AiServiceIndex.serializer(), normalized))
    }

    private fun normalize(index: AiServiceIndex): AiServiceIndex {
        val defaultId = index.defaultProfileId
            ?.takeIf { id -> index.profiles.any { it.id == id } }
            ?: index.profiles.firstOrNull()?.id
        return index.copy(defaultProfileId = defaultId)
    }

    private fun keyFor(profileId: String) = "ai.key.$profileId"

    companion object {
        private const val INDEX_KEY = "ai.index"
        private val HOST = Regex("^[A-Za-z0-9.-]+$")

        fun normalizeBaseUrl(raw: String, provider: AiProviderKind): String {
            val value = raw.trim().trimEnd('/')
            require(value.isNotEmpty()) { "请输入完整的 API 地址，例如 https://api.example.com/v1。" }
            val uri = runCatching { URI(value) }.getOrNull()
                ?: throw IllegalArgumentException("请输入完整的 API 地址，例如 https://api.example.com/v1。")
            require(uri.scheme == "http" || uri.scheme == "https") {
                "API 地址必须以 http:// 或 https:// 开头。"
            }
            val host = uri.host
            require(!host.isNullOrBlank() && HOST.matches(host)) {
                "API 地址的域名无效。"
            }
            require(uri.userInfo == null) { "API 地址中不要包含账号或密码。" }
            require(uri.fragment == null) { "API 地址中不要包含 # 片段。" }

            val localAllowed = provider == AiProviderKind.LOCAL_OPENAI_COMPATIBLE &&
                uri.scheme == "http" && isPrivateHost(host)
            require(uri.scheme == "https" || localAllowed) {
                "远程 API 必须使用 HTTPS；仅本地或局域网服务允许 HTTP。"
            }
            return value
        }

        private fun isPrivateHost(host: String): Boolean {
            val normalized = host.lowercase()
            if (normalized == "localhost" || normalized == "127.0.0.1" ||
                normalized == "10.0.2.2" || normalized.endsWith(".local")
            ) return true
            if (normalized.startsWith("10.") || normalized.startsWith("192.168.")) return true
            val match = Regex("^172\\.(\\d+)\\.").find(normalized) ?: return false
            return (match.groupValues[1].toIntOrNull() ?: return false) in 16..31
        }
    }
}
