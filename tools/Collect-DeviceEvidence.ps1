param(
    [string]$Adb = "D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe",
    [string]$Serial = ""
)
$ErrorActionPreference = "Stop"
$env:ANDROID_USER_HOME = "D:\kyEQ-build\android-user-home"
[IO.Directory]::CreateDirectory($env:ANDROID_USER_HOME) | Out-Null
if (-not (Test-Path -LiteralPath $Adb)) { throw "ADB missing. Supply -Adb with the installed executable path." }
$evidenceRoot = "D:\kyEQ-build\verification"
$folder = Join-Path $evidenceRoot (Get-Date -Format "yyyyMMdd-HHmmss")
[IO.Directory]::CreateDirectory($folder) | Out-Null
$deviceArgs = @()
if ($Serial) { $deviceArgs = @("-s", $Serial) }
$commands = @{
    "device.txt" = @("shell", "getprop")
    "audio-flinger.txt" = @("shell", "dumpsys", "media.audio_flinger")
    "audio-policy.txt" = @("shell", "dumpsys", "media.audio_policy")
    "media-sessions.txt" = @("shell", "dumpsys", "media_session")
    "kyeq-logcat.txt" = @("logcat", "-d", "-s", "kyEQ-PoC:I", "*:S")
}
foreach ($entry in $commands.GetEnumerator()) {
    $output = & $Adb @deviceArgs @($entry.Value) 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed while collecting $($entry.Key)" }
    [IO.File]::WriteAllLines((Join-Path $folder $entry.Key), [string[]]$output)
}
Write-Output "Saved device evidence to $folder"
