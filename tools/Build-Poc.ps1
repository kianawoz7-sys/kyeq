param(
    [string]$Sdk = "D:\Backup Android Studio\Android-SDK\Sdk",
    [string]$Jdk = "D:\Android studio\jbr",
    [string[]]$Tasks = @(":app:assembleDebug", ":app:testDebugUnitTest", ":app:lintDebug")
)
$ErrorActionPreference = "Stop"
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$buildRoot = "D:\kyEQ-build"
foreach ($folder in @("tmp", "gradle-user-home", "project-cache", "android-user-home", "kotlin", "output")) {
    [IO.Directory]::CreateDirectory((Join-Path $buildRoot $folder)) | Out-Null
}
if (-not (Test-Path -LiteralPath (Join-Path $Jdk "bin\java.exe"))) { throw "JDK missing: $Jdk" }
if (-not (Test-Path -LiteralPath (Join-Path $Sdk "platforms\android-35\android.jar"))) { throw "Android SDK 35 missing: $Sdk" }
$env:JAVA_HOME = $Jdk
$env:ANDROID_HOME = $Sdk
$env:ANDROID_SDK_ROOT = $Sdk
$env:ANDROID_USER_HOME = Join-Path $buildRoot "android-user-home"
$env:GRADLE_USER_HOME = Join-Path $buildRoot "gradle-user-home"
$env:TEMP = Join-Path $buildRoot "tmp"
$env:TMP = $env:TEMP
$env:JAVA_OPTS = "-Djava.io.tmpdir=D:/kyEQ-build/tmp"
$localPropsPath = Join-Path $projectRoot "local.properties"
$existingLines = if (Test-Path -LiteralPath $localPropsPath) {
    Get-Content -LiteralPath $localPropsPath | Where-Object { $_ -notmatch '^\s*sdk\.dir\s*=' }
} else { @() }
$newLines = @("sdk.dir=" + $Sdk.Replace("\", "/")) + $existingLines
[IO.File]::WriteAllText($localPropsPath, ($newLines -join [Environment]::NewLine) + [Environment]::NewLine, [Text.UTF8Encoding]::new($false))
Push-Location -LiteralPath $projectRoot
try {
    & .\gradlew.bat @Tasks --project-cache-dir "D:\kyEQ-build\project-cache" "-Pkyeq.buildRoot=D:/kyEQ-build/output" --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE" }
} finally { Pop-Location }
Write-Output "APK: D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk"
