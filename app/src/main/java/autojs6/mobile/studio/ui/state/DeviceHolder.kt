package autojs6.mobile.studio.ui.state

import android.app.Application
import android.net.Uri
import android.provider.Settings
import autojs6.mobile.studio.AppContainer
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.core.model.Project
import autojs6.mobile.studio.native.accessibility.StudioAccessibilityService
import autojs6.mobile.studio.native.capture.CaptureBridge
import autojs6.mobile.studio.native.capture.ScreenCaptureService
import autojs6.mobile.studio.native.overlay.OverlayService
import autojs6.mobile.studio.native.saf.SafEntry
import autojs6.mobile.studio.ui.NativeStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** 本机能力：无障碍/截屏/悬浮窗状态、SAF 工作区、原生工具。 */
class DeviceHolder(
    private val scope: CoroutineScope,
    private val application: Application,
    private val container: AppContainer,
    private val feedback: FeedbackHolder,
    private val projects: ProjectHolder,
) {
    private val _state = MutableStateFlow(NativeStatus())
    val state: StateFlow<NativeStatus> = _state.asStateFlow()

    fun startPolling(intervalMs: Long = 1_500) {
        scope.launch {
            while (isActive) {
                refresh()
                delay(intervalMs)
            }
        }
    }

    fun refresh() {
        val status = NativeStatus(
            accessibility = StudioAccessibilityService.isConnected(),
            projection = CaptureBridge.isActive(),
            overlayPermission = Settings.canDrawOverlays(application),
            overlayRunning = OverlayService.isRunning(),
            safFolder = container.safWorkspace.displayName(),
        )
        if (_state.value != status) _state.value = status
    }

    // --- SAF
    fun attachSaf(uri: Uri) {
        runCatching { container.safWorkspace.attach(uri) }
            .onSuccess { attached ->
                refresh()
                feedback.notice(
                    if (attached) "已授权工作区：${container.safWorkspace.displayName() ?: uri}"
                    else "未能持久化该目录授权，请重新选择。",
                )
            }
            .onFailure(feedback::report)
    }

    fun detachSaf() {
        container.safWorkspace.detach()
        refresh()
        feedback.notice("已取消 SAF 工作区授权")
    }

    suspend fun safFiles(): Result<List<SafEntry>> = runCatching {
        withContext(Dispatchers.IO) { container.safWorkspace.list() }
    }

    suspend fun saveScript(): Result<String> = runCatching {
        val snapshot = projects.current
        val filename = scriptFilename(snapshot.project)
        val uri = withContext(Dispatchers.IO) { container.safWorkspace.write(filename, snapshot.code) }
        feedback.notice("已保存 $filename 到 SAF 工作区")
        uri
    }

    suspend fun exportLibrary(): Result<String> = runCatching {
        val library = projects.current.library
        val name = "autojsstudio-projects.json"
        val uri = withContext(Dispatchers.IO) {
            container.safWorkspace.write(name, container.projectRepository.exportProjectJson(library))
        }
        feedback.notice("已导出项目库 JSON")
        uri
    }

    fun scriptFilename(project: Project): String {
        val base = project.name
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "-")
            .trim('-')
            .take(48)
            .ifEmpty { "autojs6-script" }
        return "$base.js"
    }

    // --- overlay / capture
    fun startOverlay() {
        OverlayService.start(application)
        refresh()
        feedback.notice("悬浮控制台已启动，点击悬浮球可拾色/框选")
    }

    fun stopOverlay() {
        OverlayService.stop(application)
        refresh()
    }

    fun stopCapture() {
        ScreenCaptureService.stop(application)
        refresh()
    }

    fun onProjectionStarted() {
        refresh()
        feedback.notice("屏幕捕获已开始；可在悬浮球中使用取色/框选")
    }

    // --- native tools
    fun nativeTools(): List<McpTool> = container.nativeTools.tools()
    suspend fun executeNative(name: String, args: JsonObject): JsonElement = container.nativeTools.execute(name, args)
}
