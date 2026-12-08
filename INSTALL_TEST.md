# 安装与真机验收清单

目标：在授权 Android 设备上安装 `autojsstudio-native-debug.apk`，逐项验证 Kotlin/Compose 工作台与原生系统能力。**以下步骤需在连接手机的电脑上执行。**

## 0. 前置条件

- Android 7.0（API 24）及以上，建议 Android 13–15 真机。
- 手机开启开发者选项与 USB 调试；连接电脑后允许调试授权。
- 电脑有 `adb`（Android SDK Platform-Tools）或可运行本项目 `./gradlew` 的 Android Studio。
- 只使用测试设备；无障碍与悬浮窗会授予较高权限。

## 1. 一键安装与启动取证

Windows PowerShell：

```powershell
cd I:\Github\autojsstudio-native
powershell -ExecutionPolicy Bypass -File .\install-test.ps1 -OpenPermissionSettings
```

macOS / Linux：

```bash
cd autojsstudio-native
chmod +x install-test.sh
./install-test.sh
```

脚本会：

1. 检查已授权设备并安装 APK（`-r -d`）。
2. Android 13+ 尝试授予通知权限。
3. 强制停止后冷启动，等待首屏。
4. 抓取 `launch.png`、完整 `logcat.txt`、`package.txt`、设备信息到 `install-test-artifacts/<时间>/`。
5. 检测 `FATAL EXCEPTION`；可选用 `-OpenPermissionSettings` 打开无障碍与悬浮窗设置页。

手动等价命令：

```bash
adb install -r -d autojsstudio-native-debug.apk
adb shell am start -W -n autojs6.mobile.studio/.MainActivity
```

预期：首屏显示「AUTOJS6 / MOBILE STUDIO」、五个底部标签（生成 / 积木 / 诊断 / AI / 设备）、示例项目「频道签到与弹窗处理」和代码预览；无崩溃。

## 1.5 导入测试 AI / MCP 提供方（可选）

复制 `dev-providers.example.json` 为 `dev-providers.local.json`，填入服务地址、模型、Key 与 MCP token，然后：

```bash
adb push dev-providers.local.json /data/local/tmp/dev-providers.json
adb shell run-as autojs6.mobile.studio cp /data/local/tmp/dev-providers.json files/dev-providers.json
adb shell run-as autojs6.mobile.studio chmod 600 files/dev-providers.json
adb shell am force-stop autojs6.mobile.studio
adb shell am start -n autojs6.mobile.studio/.MainActivity
```

预期：AI 设置列出导入的服务；设备页出现“测试 Bridge 预设”，默认项自动连接。MCP token 只在内存中使用；测试结束删除 `files/dev-providers.json`。不要提交真实凭证。

## 2. 权限准备

| 权限 | 操作 | 检查 |
| --- | --- | --- |
| 通知 | 首次启动系统弹窗允许，或 `adb shell pm grant autojs6.mobile.studio android.permission.POST_NOTIFICATIONS` | 设置 → 应用 → 通知 |
| 无障碍 | 设备页「无障碍控件服务」→ 系统设置 → 已下载的应用 → AutoJs6 Studio 控件服务 → 启用 | 设备页状态变「已启用」 |
| 悬浮窗 | 设备页「悬浮控制台」→ 授权 → 允许显示在其他应用上层 | 返回应用后状态变「已授权，未启动」 |
| 屏幕捕获 | 设备页「屏幕捕获」→ 授权 → 系统 MediaProjection 同意框 | 状态「运行中」，通知栏出现捕获通知 |
| SAF | 设备页「SAF 工作区」→ 选择目录 → 选择一个可写目录（如 Documents/脚本） | 显示目录名；「刷新文件」可列出文件 |

adb 辅助打开设置：

```bash
adb shell am start -a android.settings.ACCESSIBILITY_SETTINGS
adb shell am start -a android.settings.action.MANAGE_OVERLAY_PERMISSION -d package:autojs6.mobile.studio
```

## 3. 功能验收

### A. 项目库与持久化

1. 顶部“当前项目” → 新建空白项目 → 重命名 → 复制 → 删除副本。
2. 添加一个积木并修改参数。
3. 从最近任务划掉应用，重新打开。

预期：项目列表、当前项目与积木修改均恢复；损坏文件时提示备份恢复，首启不出现“项目库无法读取”的错误。

### B. 积木编辑与代码一致性

1. 进入「积木」→ 添加「延时等待」→ 参数改为 2500 ms。
2. 添加「条件分支」，在其 `body` 槽位添加「返回上一页」。
3. 上移/下移/复制/删除积木。
4. 回到「生成」查看代码预览与诊断计数。

预期：代码中对应 `sleep(2500);`、`if (...) { back(); }` 立即更新；积木 ID 唯一；只读积木仍可移动/删除但不能编辑参数。

### C. 诊断

1. 不连接 Bridge 时查看诊断页。

预期：插件状态为「未知」，引用 `ocr`/`flow` 等积木会提示 `PLUGIN_UNKNOWN`，而不是误报缺失；页面明确说明不是 Rhino AST。

### D. 本机原生工具（不依赖 Bridge）

在「设备」页的「本机工具」列表中逐个点击调用。参数为 JSON 对象。

| 工具 | 参数 | 预期 |
| --- | --- | --- |
| `native_device_info` | `{}` | 返回设备型号、Android/SDK、本应用版本、无障碍/截屏/悬浮窗/SAF 状态 |
| `native_ui_dump` | `{"maxDepth":8,"maxNodes":40}` | 未启用无障碍时返回明确错误；启用后返回当前窗口节点 |
| `native_ui_find` | `{"text":"设置"}` | 返回匹配节点、bounds、clickable 等；无匹配返回空数组 |
| `native_screen_capture` | `{"scale":0.5}` | 返回缓存 PNG 路径与宽高；未授权时错误 |
| `native_screen_pick_color` | `{"x":100,"y":300}` | 返回 `#RRGGBB` 与坐标；越界时提示范围 |
| `native_screen_crop` | `{"x":0,"y":0,"width":300,"height":200}` | 保存裁剪 PNG 并返回路径 |
| `native_saf_list` | `{}` | 未选择目录时明确错误；选择后返回文件名/大小 |
| `native_saf_read` | `{"name":"hello.js"}` | 读取上一步写入的文件 |
| `native_saf_write` | `{"name":"hello.js","content":"console.log('hi')"}` | 返回 URI；在系统文件中可见 |

无障碍点击/输入建议先用 `native_ui_dump` 找到安全目标（例如本应用内的按钮），再调用：

```json
{"text":"积木"}
```

```json
{"viewId":"...","text":"新的文本"}
```

### E. 悬浮窗取色/框选

1. 启动悬浮控制台；拖动悬浮球，确认可移动且点击展开菜单。
2. 先授权屏幕捕获，再点「取色」，点击屏幕任意位置。

预期：剪贴板得到 `#RRGGBB`，Toast 显示坐标；取消按钮可退出。
3. 点「框选」，拖出矩形。

预期：缓存目录生成 PNG，路径复制到剪贴板，Toast 显示尺寸。
4. 在系统设置撤销悬浮窗权限后返回应用。

预期：设备页显示缺少权限；如服务仍在运行，可点“停止”。

### F. SAF 导出

1. 选择 SAF 目录。
2. 「生成」→「导出 / 保存」→ 保存到工作区。
3. 用系统文件管理器打开该目录。

预期：生成 `<项目名>.js`，内容与代码预览一致；不会触发 MCP 或脚本执行。

### G. AI BYOK

1. 顶部「AI」→ 添加 OpenAI 兼容服务（名称、HTTPS 基础地址、模型、API Key）。
2. 保存后可「从服务拉取模型」；设为默认。
3. 回到生成页提交改写。

预期：成功后项目替换且出现“撤销”；失败/超时/401 保留原项目并显示脱敏错误；重启后配置仍在，但界面不回显 Key。关闭网络后请求应失败而不是崩溃。

### H. MCP Bridge

1. 设备页填入 Bridge endpoint（例如 `http://192.168.1.10:9127/mcp`）与 token。
2. 连接并发现工具；查看模式/协议版本/工具数。
3. 调用只读工具（如 `device_info`、ProxyPin `get_proxy_status`）。

预期：连接只执行 `tools/list`，不自动执行写工具；工具列表可搜索；调用前可编辑 JSON，结果原样展示。HTTP + token 未勾选“允许 HTTP 明文”时应拒绝连接。

### I. AI 设备助手

1. 在「AI」页开启“自动执行工具”，输入低风险任务（如“读取设备信息并总结”）。
2. 观察工具日志与停止按钮。
3. 关闭“自动执行工具”后再执行。

预期：开启时模型可调用 native_ / 远程工具并记录参数/结果；关闭时只聊天，不提供工具；停止能中止循环。

## 4. 通过标准

- 冷启动无崩溃，首屏可用；`launch.png` 正常。
- 项目库在杀进程后恢复；积木编辑与代码预览一致。
- 五个权限流程均可拒绝、重试、撤销，且应用不崩溃。
- `native_device_info`、`native_ui_dump`、`native_screen_capture`、SAF 写入返回真实结果。
- AI 失败不破坏草稿；MCP 连接/发现不会执行写工具。

## 5. 取证与反馈

把 `install-test-artifacts/<时间>/` 整个目录（或至少 `launch.png`、`logcat.txt`、`crash-check.txt`）以及失败步骤、设备型号/Android 版本发回。若出现崩溃，先执行：

```bash
adb logcat -d > logcat-full.txt
adb shell dumpsys activity processes | grep autojs6
```

不要附带 API Key、MCP token、个人文件路径或含隐私的截图。
