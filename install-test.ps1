#requires -Version 5.1
<#
  AutoJs6 Mobile Studio — Windows 安装与启动取证脚本

  用法：
    1. 手机开启“开发者选项 → USB 调试”，USB 连接电脑并在手机上点“允许”。
    2. 在 PowerShell 中执行：
         cd I:\Github\autojsstudio-native
         powershell -ExecutionPolicy Bypass -File .\install-test.ps1 -OpenPermissionSettings
    3. 脚本会安装 APK、启动应用、抓取截图/logcat/包信息到 install-test-artifacts/。

  可选参数：
    -Apk <path>              指定 APK，默认同目录 autojsstudio-native-debug.apk
    -OpenPermissionSettings  安装后打开无障碍与悬浮窗设置页
#>
[CmdletBinding()]
param(
    [string]$Apk = (Join-Path $PSScriptRoot "autojsstudio-native-debug.apk"),
    [switch]$OpenPermissionSettings
)

$ErrorActionPreference = "Stop"
$Package = "autojs6.mobile.studio"

function Find-Adb {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:ANDROID_HOME) { $candidates.Add((Join-Path $env:ANDROID_HOME "platform-tools\adb.exe")) }
    if ($env:ANDROID_SDK_ROOT) { $candidates.Add((Join-Path $env:ANDROID_SDK_ROOT "platform-tools\adb.exe")) }
    if ($env:LOCALAPPDATA) { $candidates.Add((Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe")) }
    $command = Get-Command adb -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { return $candidate }
    }
    throw "找不到 adb.exe。请安装 Android SDK Platform-Tools，或把 platform-tools 加入 PATH。"
}

if (-not (Test-Path $Apk)) {
    throw "找不到 APK：$Apk。请先构建 :app:assembleDebug，或把 APK 放到脚本同目录。"
}

$adb = Find-Adb
Write-Host "使用 adb: $adb" -ForegroundColor DarkGray

$deviceLines = @(& $adb devices) | Select-Object -Skip 1 | Where-Object { $_ -match "\sdevice(\s|$)" }
if (-not $deviceLines -or $deviceLines.Count -eq 0) {
    Write-Host "当前 adb 设备：" -ForegroundColor Yellow
    & $adb devices -l
    throw "没有已授权的 Android 设备。请连接 USB、开启 USB 调试，并在手机上允许此电脑的调试授权。"
}

$serial = ($deviceLines[0] -split "\s+")[0]
$adbArgs = @("-s", $serial)
Write-Host "目标设备: $serial" -ForegroundColor Cyan

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$out = Join-Path $PSScriptRoot "install-test-artifacts\$stamp"
New-Item -ItemType Directory -Force -Path $out | Out-Null

Write-Host "安装 APK..." -ForegroundColor Cyan
& $adb @adbArgs install -r -d $Apk
if ($LASTEXITCODE -ne 0) { throw "APK 安装失败（adb exit $LASTEXITCODE）。" }

$sdkText = ((& $adb @adbArgs shell getprop ro.build.version.sdk) -join "").Trim()
if ($sdkText -match "^\d+$" -and [int]$sdkText -ge 33) {
    & $adb @adbArgs shell pm grant $Package android.permission.POST_NOTIFICATIONS 2>$null
}

Write-Host "启动应用并抓取启动证据..." -ForegroundColor Cyan
& $adb @adbArgs logcat -c
& $adb @adbArgs shell am force-stop $Package
& $adb @adbArgs shell am start -W -n "$Package/.MainActivity" | Tee-Object -FilePath (Join-Path $out "launch.txt")
Start-Sleep -Seconds 4

& $adb @adbArgs shell screencap -p /sdcard/autojsstudio-launch.png
& $adb @adbArgs pull /sdcard/autojsstudio-launch.png (Join-Path $out "launch.png") | Out-Null
& $adb @adbArgs shell rm /sdcard/autojsstudio-launch.png

(& $adb @adbArgs shell "getprop ro.product.manufacturer; getprop ro.product.model; getprop ro.build.version.release; getprop ro.build.version.sdk") |
    Out-File -Encoding utf8 (Join-Path $out "device.txt")
(& $adb @adbArgs shell dumpsys package $Package) |
    Out-File -Encoding utf8 (Join-Path $out "package.txt")
(& $adb @adbArgs logcat -d -v time) |
    Out-File -Encoding utf8 (Join-Path $out "logcat.txt")

$crashPath = Join-Path $out "crash-check.txt"
Select-String -Path (Join-Path $out "logcat.txt") -Pattern "FATAL EXCEPTION|AndroidRuntime.*$Package|Process: $Package" |
    Out-File -Encoding utf8 $crashPath
$hasCrash = (Get-Item $crashPath).Length -gt 0
if ($hasCrash) {
    Write-Host "检测到可能的崩溃日志，见 $crashPath" -ForegroundColor Red
} else {
    Write-Host "未在 logcat 中发现 FATAL EXCEPTION。" -ForegroundColor Green
}

if ($OpenPermissionSettings) {
    Write-Host "打开无障碍设置（请手动启用 AutoJs6 Studio 控件服务）..." -ForegroundColor Yellow
    & $adb @adbArgs shell am start -a android.settings.ACCESSIBILITY_SETTINGS
    Start-Sleep -Seconds 2
    Write-Host "打开悬浮窗权限设置..." -ForegroundColor Yellow
    & $adb @adbArgs shell am start -a android.settings.action.MANAGE_OVERLAY_PERMISSION -d "package:$Package"
}

Write-Host ""
Write-Host "安装/启动取证完成：" -ForegroundColor Green
Write-Host "  $out"
Write-Host "  launch.png   首屏截图"
Write-Host "  logcat.txt   完整日志"
Write-Host "  package.txt  权限与组件信息"
Write-Host ""
Write-Host "后续请按 INSTALL_TEST.md 完成无障碍、截屏、悬浮窗、SAF、AI/MCP 验收。" -ForegroundColor Cyan
if ($hasCrash) { exit 2 }
