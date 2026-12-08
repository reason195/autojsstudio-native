# AutoJs6 Mobile Studio — 原生 Android 工程

这是 **AutoJs6 Mobile Studio** 的独立 **Kotlin + Jetpack Compose** Android 应用，包名 `autojs6.mobile.studio`。本仓库不依赖 Expo、React Native、Metro 或 Node.js 服务端，自身提供项目库、积木编辑、代码生成、静态诊断、BYOK AI 和 MCP 客户端，并实现真正的系统能力：无障碍控件服务、MediaProjection 屏幕捕获、悬浮窗取色/框选、SAF 目录授权。

> **验证边界：**本工程已在 Android SDK 35 环境中通过 `compileDebugKotlin`、23 项 JVM 单元测试、`lintDebug` 与 `assembleDebug`，生成 11 MB debug APK，并在一台魅族 17 Pro（Android 13）完成安装/启动、无障碍/截屏/悬浮窗状态、1080×2340 截屏、MCP 45 工具和 AI 改写的基础验收。**悬浮取色/框选最终映射、SAF 写入、AI 工具循环等细节仍需复测**；构建成功不等于 AutoJs6/Rhino 兼容或 Play 审核通过。

## 快速开始

环境：JDK 17、Android SDK Platform 35、Build-Tools 35。Gradle Wrapper 已包含在仓库中。

```bash
# 方式一：Android Studio 直接打开本仓库根目录并 Sync
# 方式二：命令行
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:compileDebugKotlin
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

如本机没有配置 `ANDROID_HOME`，在项目根目录创建 `local.properties`：

```properties
sdk.dir=/path/to/android-sdk
```

版本矩阵：AGP 8.7.3、Gradle 8.9、Kotlin 2.0.21、Compose BOM 2024.12.01、compileSdk/targetSdk 35、minSdk 24。

### 设备上导入测试 AI / MCP 提供方（仅 debug）

`dev-providers.json` 从应用私有目录读取，只能在 debug 构建中生效。AI 配置与 Key 会写入 Android Keystore 加密存储；MCP token 只在当前会话内存中使用，不写入偏好、项目或日志。

1. 复制 `dev-providers.example.json` 为 `dev-providers.local.json` 并填入真实值（该文件名已被 `.gitignore` 忽略）。
2. 推送到设备：

```bash
adb push dev-providers.local.json /data/local/tmp/dev-providers.json
adb shell run-as autojs6.mobile.studio cp /data/local/tmp/dev-providers.json files/dev-providers.json
adb shell run-as autojs6.mobile.studio chmod 600 files/dev-providers.json
adb shell am force-stop autojs6.mobile.studio
adb shell am start -n autojs6.mobile.studio/.MainActivity
```

3. 启动后：AI 设置会列出导入的服务（标记默认项）；设备页出现“测试 Bridge 预设”，默认项自动连接。

测试结束后删除明文种子文件：

```bash
adb shell run-as autojs6.mobile.studio rm files/dev-providers.json
```

> 仅用于授权测试设备。不要把真实 key/token 提交到仓库或公开分发 APK。

## 已实现能力

| 模块 | 原生实现 | 关键边界 |
| --- | --- | --- |
| 项目库 | `filesDir/studio/projects.json` + 最近一次备份、schemaVersion、启动校验 | 全部留在本机，无账号/云同步 |
| 积木编辑 | 根流程与 `body/else/catch` 嵌套槽位；增删、复制、排序、类型化参数表单 | 模块函数只读展示；视觉/插件积木保持只读 |
| 代码生成 | AutoJs6 6.8+ / Rhino 2.0 代码模板 | 只生成文本，不执行 |
| 静态诊断 | const 重赋值、无 break 恒真循环、插件缺失/未知、截图未回收、eval/new Function | 文本级规则，不是 Rhino AST 或类型检查 |
| BYOK AI | Android Keystore AES-256/GCM 加密保存配置与 Key；OpenAI 兼容 `/chat/completions`、`/models` | 严格 Block schema；拒绝 rawJs；失败不替换草稿；可撤销 |
| MCP 客户端 | OkHttp Streamable HTTP；现代 `2026-07-28` 与旧版 `initialize/session`；JSON/SSE；x-mcp-header | token 只在内存；HTTP 明文需显式允许 |
| AI 设备助手 | 原生工具 + 远程 MCP 工具合并；自动工具调用循环、轮次/次数上限、停止与完整日志 | 默认高风险自动执行，可关闭；无 Rhino 运行时 |
| 无障碍 | 控件树 dump/find、点击（可点击节点优先，坐标回退）、设置文本、滚动、返回/桌面、手势 | 用户必须在系统设置手动启用；Play 分发需按政策申报 |
| 屏幕捕获 | 前台 `mediaProjection` 服务、ImageReader/VirtualDisplay、PNG 截图、取色、区域裁剪 | 每次授权只创建一个虚拟显示；锁屏/停止按钮会结束会话 |
| 悬浮窗 | `TYPE_APPLICATION_OVERLAY` 悬浮球 + 取色/框选拾取层；`specialUse` 前台服务 | 需要 `SYSTEM_ALERT_WINDOW` 特殊授权；框选图写入应用缓存 |
| SAF | `ACTION_OPEN_DOCUMENT_TREE` + 持久化 URI grant；列出/读/写/删除文本文件；脚本导出 | 不使用 `MANAGE_EXTERNAL_STORAGE`；Android 11+ 不能选存储根目录 |

## 目录

```text
app/src/main/java/autojs6/mobile/studio/
    core/model/           Project / Block / DevicePlugins / Diagnostic
    core/codegen/         CodeGen.kt
    core/diagnose/        Diagnose.kt
    core/block/           积木元数据与树操作
    core/store/           项目库、原子保存与备份、Keystore 加密存储
    core/ai/              BYOK 配置、严格 schema、OpenAI 兼容客户端
    core/mcp/             MCP 客户端、设备信息解析、工具调用 agent
    native/accessibility/ StudioAccessibilityService
    native/capture/       ScreenCaptureService + CaptureBridge
    native/overlay/       OverlayService + PickerOverlayView
    native/saf/           SafWorkspace
    native/               NativeToolRegistry（14 个本机 MCP 风格工具）
    ui/                   Compose 主题、屏幕、对话框、ViewModel
  app/src/test/           代码生成、schema、积木树、项目库单元测试
```

## 权限与首次使用

1. **无障碍**：设备页 →「无障碍控件服务」→ 系统设置 → 已下载的应用 → AutoJs6 Mobile Studio 控件服务 → 启用。服务只按需读取当前窗口。
2. **屏幕捕获**：设备页 → 授权 → 系统 MediaProjection 同意框。Android 14+ 先启动 `mediaProjection` 前台服务，再创建虚拟显示。
3. **悬浮窗**：设备页 → 授权 → 系统“显示在其他应用上层”设置；返回后启动悬浮控制台。悬浮球拖动，点击展开「取色 / 框选 / 停止」。
4. **SAF**：设备页或导出对话框 → 选择目录 → 系统文件选择器。应用只持久化用户实际授予的 URI。
5. **通知**：Android 13+ 会请求通知权限，用于屏幕捕获/悬浮窗前台服务通知。

## 原生工具（供 AI 助手调用）

`native_device_info`、`native_ui_dump`、`native_ui_find`、`native_ui_click`、`native_ui_set_text`、`native_ui_scroll`、`native_ui_back`、`native_ui_home`、`native_screen_capture`、`native_screen_pick_color`、`native_screen_crop`、`native_saf_list`、`native_saf_read`、`native_saf_write`。

工具名带 `native_` 前缀，与远程 MCP 工具合并后交给模型。截图工具返回缓存文件路径与尺寸；图片不会直接塞进 JSON。

## 安全与隐私

- API Key 与 AI 配置写入 Android Keystore 加密的 `SharedPreferences`；不进入项目 JSON、日志、后端或 Gradle 构建产物。
- MCP Bearer token 只保存在 ViewModel 内存，不持久化。HTTP 明文 + token 需勾选显式允许。
- AI 改写系统提示把用户文本和项目内容当作数据；输出必须是严格 JSON Block DSL，白名单类型/参数，禁止 `rawJs`、函数调用条件、未知字段、重复 ID、超过 6 层/120 块。
- AI 设备助手默认自动执行工具，界面有红色风险提示、开关与停止按钮；每次调用记录名称、参数与结果。
- 项目库与 SAF 均在设备本地；应用不包含账号系统或云同步。

## 已知限制（必须如实保留）

- **不内嵌 Rhino / AutoJs6 引擎。** 脚本执行仍交给用户部署的 AutoJs6 MCP Bridge；本应用只做编辑、生成、诊断、原生 UI 操作与文件读写。
- **诊断不是 Rhino 兼容验证。** 诊断器只报告可从文本证明的模式，动态代码、宿主全局对象和真实运行错误可能漏报/误报。
- **模块函数只读。** 根流程与嵌套槽位可编辑；`Project.modules` 目前只展示。
- **截图不直接进入模型视觉通道。** AI 拿到的是文件路径、尺寸、取色结果；需要视觉理解时应使用设备侧插件或另行扩展。
- **屏幕捕获为按需轮询取帧。** 静态画面首次取帧可能等待约 1–2 秒；分辨率变化时重建虚拟显示。
- **悬浮窗使用 `specialUse` 前台服务。** Google Play 审核需要合理理由；无障碍自动化在 Play 分发还需按政策申报、披露与同意。
- **MCP 现代协议回退是自动的。** 连接失败时会尝试旧版 initialize/session，并在界面显示回退说明。
- **ProxyPin 没有专用图表 UI。** 通过 MCP 工具列表直接调用 `get_proxy_status`、流量/历史/重放/导出等工具，保留完整参数与结果。
- **部分真机能力仍待复测。** 基础安装、截屏、MCP 与 AI 改写已验证；无障碍点击/输入、Android 14 截屏前台服务、悬浮窗权限撤销、SAF 授权持久化与 AI 工具循环仍需逐项验证。

## 已验证 / 未验证

已执行（2026-12-08）：

- Tree-sitter Kotlin 语法解析：44 个 `.kt` 文件 0 语法错误。
- `./gradlew :app:compileDebugKotlin`：成功。
- `./gradlew :app:testDebugUnitTest`：23 项通过（4 个测试类）。
- `./gradlew :app:assembleDebug`：成功，debug APK 约 11 MB。
- `./gradlew :app:lintDebug`：成功，0 个 lint error（仅依赖版本、DrawAllocation 等 warning）。
- **魅族 17 Pro（Flyme，Android 13 / API 33）真机**：adb 安装、冷启动、首屏与五标签、项目库、积木/诊断/设备页正常。
- 通过 adb 写入测试 AI/MCP 提供方后：`native_device_info` 返回 `accessibility=true, screenCapture=true, overlayPermission=true, overlayRunning=true`；MediaProjection 创建 1080×2340 虚拟显示；`native_screen_capture` 返回真实 PNG 路径与尺寸。
- MCP 自动连接魅族 AutoJs6：现代协议返回 400 `Server not initialized`，自动回落到 legacy `2025-11-25`，发现 45 个工具。
- 本地 GLM-5.4 完成一次严格 AI 改写：生成 12 个积木 / 59 行代码，出现撤销入口；失败/截断时保留原项目。
- 悬浮球在其他应用（桌面）上层显示，面板可展开；取色曾返回真实颜色。

未执行 / 仍需复测：

- 最终版悬浮拾取层的坐标映射修复后，尚未完整复测取色/框选；Flyme 对 overlay 窗口有额外偏移，已改为“窗口位置 + 本地坐标”映射并延迟截图。
- SAF 目录选择与 `native_saf_write` 真机写入。
- AI 设备助手的自动工具调用循环（原生 + MCP 工具合并）。
- 无障碍服务在重装 APK 后会被系统关闭，需要用户重新启用；重装后的 `native_ui_dump` 未复测。
- 插件状态在魅族 Bridge 的 `device_info` 中未返回，界面显示“未知”而非缺失。
- Play 签名 AAB、上传证书登记、Play Console 审核。
- AutoJs6 6.8.x / Rhino 运行验证与插件兼容性。
