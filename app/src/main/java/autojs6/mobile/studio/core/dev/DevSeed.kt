package autojs6.mobile.studio.core.dev

import android.content.Context
import autojs6.mobile.studio.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Debug-only test provider seeding. The JSON file is pushed to the app's
 * private files directory and never committed to the repository. Tokens stay
 * in memory for the session; they are not written to preferences or logs.
 */
@Serializable
data class DevAiProvider(
    val name: String,
    val provider: String = "openai-compatible",
    val baseUrl: String,
    val model: String,
    val apiKey: String,
    val default: Boolean = false,
)

@Serializable
data class DevMcpProvider(
    val name: String,
    val endpoint: String,
    val token: String = "",
    val default: Boolean = false,
)

@Serializable
data class DevSeed(
    val ai: List<DevAiProvider> = emptyList(),
    val mcp: List<DevMcpProvider> = emptyList(),
)

object DevSeedLoader {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): DevSeed? {
        if (!BuildConfig.DEBUG) return null
        val file = File(context.filesDir, "dev-providers.json")
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString(DevSeed.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }
}
