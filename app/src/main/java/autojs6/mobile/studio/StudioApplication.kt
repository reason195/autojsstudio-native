package autojs6.mobile.studio

import android.app.Application
import android.content.Context
import autojs6.mobile.studio.core.ai.AiClient
import autojs6.mobile.studio.core.ai.AiServiceRepository
import autojs6.mobile.studio.core.dev.DevSeed
import autojs6.mobile.studio.core.dev.DevSeedLoader
import autojs6.mobile.studio.core.store.ProjectRepository
import autojs6.mobile.studio.core.store.SecureStore
import autojs6.mobile.studio.native.NativeToolRegistry
import autojs6.mobile.studio.native.saf.SafWorkspace

class StudioApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferences = StudioPreferences(appContext)
    val secureStore = SecureStore(appContext)
    val projectRepository = ProjectRepository(appContext)
    val aiServiceRepository = AiServiceRepository(secureStore)
    val aiClient = AiClient()
    val safWorkspace = SafWorkspace(appContext)
    val nativeTools = NativeToolRegistry(appContext, safWorkspace)
    val devSeed: DevSeed? = DevSeedLoader.load(appContext)
}

class StudioPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("studio_prefs", Context.MODE_PRIVATE)

    var mcpEndpoint: String
        get() = prefs.getString("mcp.endpoint", "").orEmpty()
        set(value) = prefs.edit().putString("mcp.endpoint", value).apply()

    var autoExecute: Boolean
        get() = prefs.getBoolean("agent.autoExecute", true)
        set(value) = prefs.edit().putBoolean("agent.autoExecute", value).apply()

    var lastPrompt: String
        get() = prefs.getString("studio.prompt", "").orEmpty()
        set(value) = prefs.edit().putString("studio.prompt", value).apply()
}
