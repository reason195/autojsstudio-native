package autojs6.mobile.studio

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import autojs6.mobile.studio.native.capture.ScreenCaptureService
import autojs6.mobile.studio.ui.StudioRoot
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.state.StudioEffect
import autojs6.mobile.studio.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: StudioViewModel = viewModel()
            val context = androidx.compose.ui.platform.LocalContext.current

            val captureLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                val data = result.data
                if (result.resultCode == Activity.RESULT_OK && data != null) {
                    ScreenCaptureService.start(context, result.resultCode, data)
                    viewModel.onProjectionStarted()
                } else {
                    viewModel.reportError(IllegalStateException("未授权屏幕捕获。"))
                }
            }

            val safLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                uri?.let(viewModel::attachSaf)
            }

            val composeScope = rememberCoroutineScope()
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    composeScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val resolver = context.contentResolver
                                val reader = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                                    ?: throw IllegalStateException("无法读取所选文件。")
                                reader.use { input ->
                                    val buffer = CharArray(8192)
                                    val out = StringBuilder()
                                    var total = 0
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        total += read
                                        if (total > 2_000_000) {
                                            throw IllegalArgumentException("导入文件过大（超过 2 MB）。")
                                        }
                                        out.append(buffer, 0, read)
                                    }
                                    out.toString()
                                }
                            }
                        }
                        result.onSuccess(viewModel::importProjectJson)
                            .onFailure { error ->
                                viewModel.reportError(
                                    IllegalStateException("导入失败：${error.message ?: "读取文件失败"}", error),
                                )
                            }
                    }
                }
            }

            val notificationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val requestCapture = {
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                captureLauncher.launch(manager.createScreenCaptureIntent())
            }
            val openSettings: (Intent, String) -> Unit = { intent, label ->
                runCatching { context.startActivity(intent) }
                    .onFailure { viewModel.reportError(IllegalStateException("无法打开$label：${it.message}")) }
            }
            val openAccessibility = { openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "无障碍设置") }
            val openOverlay = {
                openSettings(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    "悬浮窗权限设置",
                )
            }

            // 单向数据流：ViewModel 发出一次性副作用，Activity 负责启动系统界面
            LaunchedEffect(viewModel) {
                viewModel.effects.collect { effect ->
                    when (effect) {
                        StudioEffect.RequestScreenCapture -> requestCapture()
                        StudioEffect.PickSafFolder -> safLauncher.launch(null)
                        StudioEffect.OpenAccessibilitySettings -> openAccessibility()
                        StudioEffect.OpenOverlaySettings -> openOverlay()
                    }
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshNativeStatus()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            StudioTheme {
                StudioRoot(
                    viewModel = viewModel,
                    onRequestCapture = requestCapture,
                    onPickSaf = { safLauncher.launch(null) },
                    onOpenAccessibility = openAccessibility,
                    onOpenOverlayPermission = openOverlay,
                    onImportJson = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                )
            }
        }
    }
}
