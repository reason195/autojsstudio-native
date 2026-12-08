# 真正 Android 原生能力实施方案（归档）

> **归档说明（2026-12-08）：** 本文是迁移前的方案调研，部分内容描述 Expo/React Native 原型路径，不代表当前独立原生工程的实现方式；当前实现见仓库根目录 `README.md`。

本文回答四个能力的落地方式：屏幕拾取、悬浮窗、SAF、Rhino 运行时。它们都不是 React Native/Expo 的 JS 层能直接提供的，必须在 Android 应用进程里实现原生代码、声明权限、处理系统授权，并在目标 Android 版本上真机验证。

## 结论

推荐保留现有 Expo 工作台 UI，新增一个**本地 Expo 原生模块 + 前台服务**，把原生能力封装成 MCP 工具（`screen_*`、`overlay_*`、`saf_*`、`script_*`）。现有应用已经会自动连接 MCP Bridge，因此不需要重写 UI 或 AI 助手，只要把本地服务的地址加入连接预设即可。

另一种方案是迁移到 bare React Native 或完整 Kotlin/Compose 应用，能力实现相同，但路由、密钥存储、构建链都要重做。除非准备长期维护原生工程，否则不建议一步到位重写。

Expo Go 无法加载本地原生模块；必须使用 `expo prebuild` + development build / EAS / 本地 Gradle。当前仓库已经使用 config plugin 和 CI APK，接入路径是可行的。

## 能力与系统授权对应

| 能力 | 核心 API | 需要的系统授权 | 关键限制 |
| --- | --- | --- | --- |
| 屏幕截图 / 取色 / 框选 | `MediaProjection` + `ImageReader` + `VirtualDisplay` | 每次会话的屏幕捕获同意；Android 14+ 前台服务类型 `mediaProjection` | 每次同意只能创建一次虚拟显示；锁屏、状态栏停止按钮会终止会话 |
| 控件树拾取 | `AccessibilityService` + `AccessibilityNodeInfo` | 用户在系统设置中启用无障碍服务 | 不能静默授权；Play 分发需按自动化用途申报 |
| 悬浮窗 | `WindowManager` + `TYPE_APPLICATION_OVERLAY` | `SYSTEM_ALERT_WINDOW` 特殊权限 | 需引导用户到系统设置；长期驻留通常要前台服务 |
| SAF 文件访问 | `ACTION_OPEN_DOCUMENT_TREE` + `DocumentFile` | 用户通过系统文件选择器授权目录 | Android 11+ 不能选存储根目录/Download/Android/data；不要用 `MANAGE_EXTERNAL_STORAGE` 绕过 |
| Rhino 脚本 | 嵌入式 Rhino JAR + 宿主对象 | 无系统权限，但脚本本身可读写文件/网络 | 这是远程代码执行能力，必须沙箱、限时、限权、隔离进程 |

## 1. 屏幕拾取

屏幕拾取由三条独立管线组成，不要混为一个权限：

1. **截图管线**：`MediaProjection` 捕获屏幕，`ImageReader` 接收 RGBA 帧。
2. **交互管线**：全屏透明悬浮窗接收触摸，完成取色点或 ROI 框选。
3. **控件管线**：无障碍服务读取当前窗口节点，做控件高亮和选择器生成。

### 1.1 截图管线

```kotlin
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        val manager = getSystemService(MediaProjectionManager::class.java)
        val resultCode = intent?.getIntExtra("resultCode", 0) ?: 0
        val data: Intent = intent?.getParcelableExtra("data") ?: return START_NOT_STICKY
        projection = manager.getMediaProjection(resultCode, data)
        val metrics = windowManager.maximumWindowMetrics
        val width = metrics.bounds.width()
        val height = metrics.bounds.height()
        val density = resources.configuration.densityDpi
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection?.createVirtualDisplay(
            "studio-capture", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface, null, null,
        )
        return START_STICKY
    }
}
```

要点：

- Android 14+ 必须在 `getMediaProjection()` 前启动 `foregroundServiceType="mediaProjection"` 的前台服务，并声明 `FOREGROUND_SERVICE_MEDIA_PROJECTION`。
- 每次 `createScreenCaptureIntent()` 的同意只能用于一次 `createVirtualDisplay()`；再次截图要重新征得同意。不要缓存或复用 token。
- 注册 `MediaProjection.Callback.onStop()`，在锁屏、用户点状态栏停止、系统回收时释放 `VirtualDisplay`/`ImageReader`。
- 取帧用 `reader.acquireLatestImage()`，读完立即 `close()`；不要在主线程做 YUV/RGBA 转换。
- 分辨率按 `WindowManager.getMaximumWindowMetrics()` 计算，不要用已废弃的 `Display.getRealMetrics()`；旋转、分屏、折叠屏要监听尺寸变化并重建虚拟显示。
- 返回给 JS/MCP 的图像应限制尺寸和体积；大图写临时文件并返回 URI，不要直接塞进 JSON。

### 1.2 取色与 ROI 框选

全屏透明悬浮窗覆盖屏幕，触摸坐标就是屏幕坐标。取色时把当前帧按坐标采样；框选时记录起点/终点，裁剪对应矩形。

```kotlin
val params = WindowManager.LayoutParams(
    MATCH_PARENT, MATCH_PARENT,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
    PixelFormat.TRANSLUCENT,
)
windowManager.addView(pickerView, params)
```

实现细节：

- 取色放大镜：在触点附近绘制一块放大的 `Bitmap`，显示十六进制颜色和坐标。
- 框选：拖动时绘制边框和尺寸；确认后裁剪；支持取消和重新框选。
- 坐标映射要处理状态栏、导航栏、刘海/挖孔、显示缩放和旋转；统一使用屏幕物理像素与 `WindowMetrics`。
- 悬浮窗本身不要遮挡要拾取的内容；取色时用 `FLAG_NOT_TOUCH_MODAL`/透明区域，框选时再切到可触摸模式。
- 截图管线未启动时，先走 `MediaProjection` 同意流程，再显示拾取层。

### 1.3 控件树拾取

AccessibilityService 读取 `rootInActiveWindow`，遍历 `AccessibilityNodeInfo`，把 `boundsInScreen`、`text`、`contentDescription`、`viewIdResourceName`、`className` 组合成可点击选择器。

```kotlin
class StudioAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 按需读取当前窗口，不要无条件订阅所有事件。
    }

    override fun onInterrupt() = Unit

    fun pickNodeAt(x: Int, y: Int): NodeSnapshot? {
        val root = rootInActiveWindow ?: return null
        return findDeepestNodeAt(root, x, y)?.let { node ->
            val rect = Rect()
            node.getBoundsInScreen(rect)
            NodeSnapshot(
                text = node.text?.toString(),
                desc = node.contentDescription?.toString(),
                viewId = node.viewIdResourceName,
                className = node.className?.toString(),
                bounds = rect,
            )
        }
    }
}
```

要点：

- 服务声明使用 `android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"` 和 `res/xml` 配置，不能用 `<uses-permission>`。
- 只请求产品实际需要的事件类型；不要声明 `isAccessibilityTool="true"` 来规避审核，除非应用真的是辅助工具。
- 通过无障碍做自动化并通过 Google Play 分发时，需要按 Play 的 AccessibilityService 政策做申报、显著披露和肯定式同意；个人侧载与 Play 分发的合规要求不同。
- 控件树可能很大，返回给 AI 前要截断、脱敏，并提供 `ui_find` 按文本/ID/坐标查找，而不是每次 dump 全树。

### 1.4 建议的 MCP 工具

```text
screen_capture(scale?, region?) -> { uri | base64, width, height }
screen_pick_color(x, y) -> { hex, r, g, b, x, y }
screen_pick_region() -> { x, y, width, height, imageUri }
ui_dump(maxDepth?, maxNodes?) -> { nodes: [...] }
ui_find(text?, viewId?, className?, bounds?) -> { matches: [...] }
ui_click_node(selector) -> { ok }
```

这样现有的 AI 设备助手可以直接“先截图/找控件，再点击”，不需要新增一套 AI 协议。

## 2. 悬浮窗

悬浮窗是特殊权限 + WindowManager + 可选前台服务的组合，不是普通 `View`。

### 2.1 权限流程

```kotlin
if (!Settings.canDrawOverlays(context)) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )
    activity.startActivity(intent)
}
```

返回应用后必须重新检查 `Settings.canDrawOverlays()`；用户可能拒绝。权限被撤销时，已添加的悬浮窗会被系统移除，代码要捕获异常并更新 UI 状态。

### 2.2 添加悬浮窗

```kotlin
val params = WindowManager.LayoutParams(
    WindowManager.LayoutParams.WRAP_CONTENT,
    WindowManager.LayoutParams.WRAP_CONTENT,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = Gravity.TOP or Gravity.START
    x = 24
    y = 240
}

windowManager.addView(overlayView, params)
```

要点：

- `TYPE_APPLICATION_OVERLAY` 是 API 26+ 的正确类型；旧 `TYPE_PHONE` 已不适用。
- 可拖动：在 `OnTouchListener` 里更新 `params.x/y` 并 `updateViewLayout`；拖动和点击手势要区分。
- 需要输入时再加 `FLAG_NOT_FOCUSABLE` 的反向设置；不要让浮窗遮挡系统导航和状态栏。
- 长期驻留用前台服务，通知必须可见；Android 14+ 要声明 `foregroundServiceType`。仅浮窗场景常用 `specialUse`，但需要 Play 审核理由；不要为了常驻滥用 `dataSync`。
- 退出应用、切换用户、权限撤销、服务被系统杀死后要能恢复或干净停止。
- 浮窗适合放“开始/停止拾取”“当前坐标/颜色”“最近一条脚本状态”，不要复制整个工作台。

## 3. SAF 文件访问

SAF 是唯一不需要广泛存储权限、又能让用户选择脚本目录的正规方案。

### 3.1 选择目录并持久化授权

```kotlin
private val pickTree = registerForActivityResult(
    ActivityResultContracts.StartActivityForResult(),
) { result ->
    if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
    val data = result.data ?: return@registerForActivityResult
    val uri = data.data ?: return@registerForActivityResult
    val mask = Intent.FLAG_GRANT_READ_URI_PERMISSION or
        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val flags = data.flags and mask
    if (flags != 0) {
        contentResolver.takePersistableUriPermission(uri, flags)
        // 保存 uri.toString() 与 flags；不要保存真实文件路径。
    }
}

fun pickWorkspace() {
    pickTree.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
}
```

### 3.2 读写

```kotlin
val root = DocumentFile.fromTreeUri(context, savedTreeUri) ?: return
val file = root.findFile("checkin.js") ?: root.createFile("text/javascript", "checkin.js")
contentResolver.openOutputStream(file.uri)?.use { it.write(code.toByteArray()) }
val text = contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
```

要点：

- 目录授权后可以递归列出、创建、重命名、删除、读写；但每次操作都可能因权限被撤销抛 `SecurityException`，要给出重新授权入口。
- Android 11+ 对存储根目录、`Download`、`Android/data`、`Android/obb` 有选择限制；不要假设用户一定能选 `/sdcard/脚本`。可以让用户选择 `Documents/AutoJsStudio` 这类子目录。
- 不要用 `MANAGE_EXTERNAL_STORAGE` 绕过；该权限受 Google Play 严格限制，且不适合普通脚本工作区。
- 单个文件导出/导入用 `ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`。
- 把 SAF 抽象成“工作区文档”模型（显示名、MIME、lastModified、URI），不要把 `content://` URI 伪装成本地路径；AI 和脚本层需要路径时，用逻辑路径映射。
- 如果要兼容 AutoJs6 默认的 `/sdcard/脚本`，优先让 AutoJs6 自己管理该目录，或让用户把工作区指向 SAF 可授权的子目录；不要承诺任意绝对路径都可访问。

## 4. Rhino 运行时

这是四个能力里最重、风险最高的一个。先明确：**只嵌入 Rhino JAR 不等于得到 AutoJs6**。AutoJs6 的价值在于 patched Rhino、宿主全局对象、无障碍/UI/图像/插件/线程模型，以及大量兼容性处理。

### 4.1 两种现实方案

**方案 A：调用已安装的 AutoJs6（推荐）**

- 通过 AutoJs6 MCP 的 `script_run_file`/`script_catalog` 或 Intent 执行脚本。
- 由 AutoJs6 提供 Rhino、插件、无障碍、文件权限和错误栈。
- 成本最低，兼容性最好；缺点是依赖另一个应用和它的 Bridge。

**方案 B：自建 Rhino 宿主**

- 引入 Rhino JAR（Mozilla Rhino 或 AutoJs6 的 patched fork）。
- 实现自己的宿主对象：`console`、`setTimeout`、`events`、`threads`、`ui`、`app`、`files`、`http`、`images`、`device`、`floaty`、`dialogs`、`storages` 等。
- 只实现你实际生成的 Block 所需的 API，不要承诺完整 AutoJs6 兼容。
- 适合把“脚本运行时”作为产品核心、且愿意长期维护的团队。

许可证：AutoJs6 仓库当前为 MPL-2.0，Rhino 也是 MPL-2.0。MPL 是文件级 copyleft，允许与闭源代码组合，但修改过的 MPL 文件需要按 MPL 发布，并保留版权/许可声明。发布前要让法务确认插件、JAR 来源和 NOTICE 合规。

### 4.2 最小执行器

```kotlin
class RhinoRunner {
    fun run(code: String, timeoutMs: Long): String {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            context.languageVersion = Context.VERSION_ES6
            context.instructionObserverThreshold = 10_000
            // 只允许白名单 Java 类；禁止 Runtime/ProcessBuilder/反射入口。
            Context.setClassShutter { className -> className in allowedClasses }
            val scope = context.initStandardObjects()
            ScriptableObject.putProperty(scope, "console", StudioConsole())
            ScriptableObject.putProperty(scope, "device", StudioDeviceApi(...))
            return Context.toString(context.evaluateString(scope, code, "studio.js", 1, null))
        } catch (error: RhinoException) {
            return buildString {
                appendLine(error.details())
                appendLine(error.scriptStackTrace)
            }
        } finally {
            Context.exit()
        }
    }
}
```

要点：

- 在独立线程执行，绝不能阻塞主线程；`ui`/`toast`/`floaty` 等 API 通过 `Handler(Looper.getMainLooper())` 切回主线程。
- 用自定义 `ContextFactory.observeInstructionCount` 或 `Thread.interrupt` 实现超时/停止；捕获 `RhinoException` 并保留脚本行号。
- `ClassShutter` 是全局的，设置前要确认不会影响其他 Context；白名单之外一律拒绝。仅靠 `ClassShutter` 不足以防住所有逃逸，最好把脚本放在独立进程（`android:process=":script"`）并限制其文件/网络能力。
- 不要在脚本层暴露 API Key、Bridge token、应用内部数据库；宿主对象只暴露必要方法。
- 限制脚本长度、内存、并发和递归深度；记录审计日志；默认禁止 `eval` 动态加载远程代码，除非用户明确开启。
- 线程/事件/定时器/UI 生命周期要跟随脚本会话，停止时取消所有回调，避免泄漏。
- Rhino 是纯 Java，打包简单，但 DEX 体积、启动耗时和 ProGuard keep 规则要验证；多 dex 配置也要检查。

### 4.3 建议的 MCP 工具

```text
script_run(code, timeoutMs?) -> { ok, output, error? }
script_run_file(uri, timeoutMs?) -> { ok, output, error? }
script_stop(runId) -> { ok }
script_catalog() -> { blocks: [...] }
```

执行前仍然要展示完整脚本和目标路径；当前产品已经取消逐次确认，但脚本执行至少要有“停止”和审计日志。

## 5. 接入现有 Expo 工程

### 5.1 目录

```text
modules/studio-native/
  expo-module.config.json
  index.ts
  android/build.gradle
  android/src/main/AndroidManifest.xml
  android/src/main/java/.../StudioNativeModule.kt
  android/src/main/java/.../CaptureService.kt
  android/src/main/java/.../OverlayService.kt
  android/src/main/java/.../StudioAccessibilityService.kt
  android/src/main/java/.../SafWorkspace.kt
  android/src/main/java/.../RhinoRunner.kt
  android/src/main/res/xml/studio_accessibility_service.xml
```

### 5.2 模块骨架

```kotlin
class StudioNativeModule : Module() {
    override fun definition() = ModuleDefinition {
        Name("StudioNative")

        AsyncFunction("hasOverlayPermission") {
            Settings.canDrawOverlays(appContext.reactContext)
        }
        AsyncFunction("requestOverlayPermission") {
            // 通过当前 Activity 或专用透明 Activity 启动系统设置页
        }
        AsyncFunction("pickWorkspace") {
            // ActivityResultContracts.OpenDocumentTree
        }
        AsyncFunction("captureScreen") { scale: Double? ->
            // 启动 MediaProjection 同意流程，返回临时图片 URI
        }
        AsyncFunction("runScript") { code: String, timeoutMs: Int? ->
            // 在脚本线程执行，返回输出/错误
        }
    }
}
```

### 5.3 本地 MCP 服务

- 在应用进程内启动一个只绑定 `127.0.0.1` 的 HTTP 服务（NanoHTTPD/Ktor），端口随机，启动时生成一次性 Bearer token，只保存在内存。
- 暴露 `POST /mcp`，实现现有的 Streamable HTTP 子集：`tools/list`、`tools/call`。
- 把 endpoint 和 token 作为“本机 Bridge”预设写入连接界面；现有 `McpClient` 可以直接连接。
- 不要绑定 `0.0.0.0`，不要关闭鉴权，不要把 token 写日志；应用退到后台或用户停止时关闭服务。
- 如果不想引入 HTTP，也可以在 JS 层直接调用 Expo Module，然后为 AI 助手做一个本地 MCP 适配层；但复用现有 MCP 客户端更省事。

### 5.4 权限与前台服务

在 config plugin 或模块 Manifest 中按实际能力添加，不要一次全加：

```xml
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />

<service
    android:name=".CaptureService"
    android:foregroundServiceType="mediaProjection"
    android:exported="false" />

<service
    android:name=".OverlayService"
    android:foregroundServiceType="specialUse"
    android:exported="false">
    <property
        android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
        android:value="automation overlay controller" />
</service>
```

无障碍服务必须等真实类、XML 配置和用户启用流程都实现后再声明；不要只在 Manifest 里写一个不存在的类。

修改后执行：

```bash
npx expo prebuild --clean --platform android
```

然后检查**合并后的** `android/app/src/main/AndroidManifest.xml`，确认权限、服务类型、类名、`exported`、metadata 都正确，再做真机安装。

## 6. 建议实施顺序

1. **原生模块骨架 + 本地 MCP 服务**：先让 App 能连上 `127.0.0.1` 的本地 Bridge，暴露一个 `ping` 工具。
2. **SAF 工作区**：权限流程最简单、风险最低，先打通目录选择、列表、读写、重启恢复。
3. **悬浮窗**：权限引导、拖动、收起、停止；先不接截图。
4. **MediaProjection 截图 + 取色/ROI**：处理 Android 14 同意、前台服务、锁屏停止、旋转。
5. **AccessibilityService 控件拾取**：最后接，因为 Play 政策和审核成本最高。
6. **Rhino 运行时**：优先接 AutoJs6 MCP；只有确定要自建时才实现最小宿主。

每个阶段都要覆盖：授权拒绝、授权撤销、用户取消、服务被杀、重启恢复、旋转/分屏、Android 14/15 行为差异。

## 7. 风险与合规

- **Google Play**：无障碍自动化、悬浮窗、`MANAGE_EXTERNAL_STORAGE` 都是高风险权限/能力；个人侧载和 Play 分发的审核路径不同。不要用 `isAccessibilityTool` 或虚假理由规避申报。
- **安全**：屏幕捕获会接触敏感信息；脚本执行本质是 RCE；本地 MCP 服务必须 loopback + token + 可停止。不要把脚本能力暴露到局域网或公网。
- **隐私**：截图、控件文本、脚本内容可能包含账号/聊天/支付信息；默认脱敏、限制保留时间、提供清除入口。
- **维护**：AutoJs6 6.8.1 已进入最终维护阶段，patched Rhino 不会持续更新；自建宿主需要承担后续安全修复。
- **测试矩阵**：至少覆盖 Android 11/12/13/14/15、不同厂商 ROM、3-button/手势导航、刘海/折叠屏、权限撤销、后台限制。

## 8. 参考

- Android MediaProjection：<https://developer.android.com/media/grow/media-projection>
- Android 14 前台服务类型：<https://developer.android.com/about/versions/14/changes/fgs-types-required#media-projection>
- Android 前台服务类型总览：<https://developer.android.com/develop/background-work/services/fgs/service-types>
- 无障碍服务：<https://developer.android.com/guide/topics/ui/accessibility/service>
- Google Play AccessibilityService 政策：<https://support.google.com/googleplay/android-developer/answer/10964491>
- SAF：<https://developer.android.com/training/data-storage/shared/documents-files>
- `SYSTEM_ALERT_WINDOW`：<https://developer.android.com/reference/android/Manifest.permission#SYSTEM_ALERT_WINDOW>
- Expo 本地模块：<https://docs.expo.dev/modules/get-started/>
- Expo config plugin：<https://docs.expo.dev/config-plugins/introduction/>
- Rhino：<https://github.com/mozilla/rhino>
- AutoJs6：<https://github.com/SuperMonster003/AutoJs6>
