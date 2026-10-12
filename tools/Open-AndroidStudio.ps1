$ErrorActionPreference = "Stop"
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$studio = "D:\Android studio\bin\studio64.exe"
if (-not (Test-Path -LiteralPath $studio)) { throw "Android Studio not found: $studio" }
$env:JAVA_HOME = "D:\Android studio\jbr"
$env:ANDROID_HOME = "D:\Backup Android Studio\Android-SDK\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:ANDROID_USER_HOME = "D:\kyEQ-build\android-user-home"
$env:GRADLE_USER_HOME = "D:\kyEQ-build\gradle-user-home"
$env:TEMP = "D:\kyEQ-build\tmp"
$env:TMP = $env:TEMP
# Open the Gradle source project, not the cache/output directory.
Start-Process -FilePath $studio -ArgumentList ('"' + $projectRoot + '"') -WindowStyle Hidden
Write-Output "Opening Android source project: $projectRoot"
