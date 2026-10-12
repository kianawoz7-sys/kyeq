param()
$ErrorActionPreference='Stop'
& (Join-Path $PSScriptRoot 'Build-Poc.ps1') -Tasks @(
    ':usbprobe:assembleDebug', ':usbprobe:assembleDebugAndroidTest',
    ':usbprobe:testDebugUnitTest', ':usbprobe:lintDebug', ':app:testDebugUnitTest'
)
$apk='D:\kyEQ-build\output\kyEQ-0.7.0-usb-capability-probe.apk'
Copy-Item -LiteralPath 'D:\kyEQ-build\output\usbprobe\outputs\apk\debug\usbprobe-debug.apk' -Destination $apk
Write-Output "Standalone probe APK (dev.kyeq.usbprobe): $apk"
