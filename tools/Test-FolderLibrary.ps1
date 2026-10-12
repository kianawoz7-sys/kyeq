param([string]$EmulatorSerial = 'emulator-5554')
$ErrorActionPreference = 'Stop'
if ($EmulatorSerial -notmatch '^emulator-\d+$') { throw 'Use a dedicated emulator; fixture tests change only emulator test data.' }
$adb = 'D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$python = 'C:\Users\Lenovo\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'
$output = 'D:\kyEQ-build\output'
& (Join-Path $PSScriptRoot 'Build-Poc.ps1') -Tasks @(':app:assembleDebug', ':app:assembleDebugAndroidTest', ':app:testDebugUnitTest', ':app:lintDebug')
& $python (Join-Path $PSScriptRoot 'Generate-FolderFixtures.py')
if ($LASTEXITCODE -ne 0) { throw 'Fixture generation failed' }
& $adb -s $EmulatorSerial shell mkdir -p /sdcard/Music /sdcard/Download/kyEQ-FolderProofSources
& $adb -s $EmulatorSerial push 'D:\kyEQ-build\verification\player-fixtures\.' /sdcard/Music/kyEQ-Proof/
& $adb -s $EmulatorSerial push 'D:\kyEQ-build\verification\folder-fixtures\kyEQ-FolderProof' /sdcard/Music/
& $adb -s $EmulatorSerial push 'D:\kyEQ-build\verification\folder-fixtures\kyEQ-Unselected' /sdcard/Music/
& $adb -s $EmulatorSerial push 'D:\kyEQ-build\verification\folder-fixtures\sources\.' /sdcard/Download/kyEQ-FolderProofSources/
if ($LASTEXITCODE -ne 0) { throw 'Fixture push failed' }
& (Join-Path $PSScriptRoot 'Test-LocalPlayer.ps1') -EmulatorSerial $EmulatorSerial
# Legacy queue proof temporarily grants broad read access; restoration below uses SAF alone.
$api = [int](& $adb -s $EmulatorSerial shell getprop ro.build.version.sdk)
$legacyPermission = if ($api -ge 33) { 'android.permission.READ_MEDIA_AUDIO' } else { 'android.permission.READ_EXTERNAL_STORAGE' }
& $adb -s $EmulatorSerial shell pm revoke dev.kyeq.poc $legacyPermission
function Invoke-Proof([string]$TestClass, [string]$LogName) {
    & $adb -s $EmulatorSerial shell am force-stop dev.kyeq.poc
    $result = & $adb -s $EmulatorSerial shell am instrument -w -e class $TestClass dev.kyeq.poc.test/androidx.test.runner.AndroidJUnitRunner
    $result | Tee-Object -FilePath (Join-Path $output $LogName)
    if (($result -join "`n") -notmatch 'OK \(1 test\)') { throw "Proof failed: $TestClass" }
}
Invoke-Proof 'dev.kyeq.poc.feature.player.PlayerRestoreTest' 'folders-player-process-restore.txt'
Invoke-Proof 'dev.kyeq.poc.feature.player.FolderRestartTest#prepareFolderOptions' 'folders-process-prepare.txt'
Invoke-Proof 'dev.kyeq.poc.feature.player.FolderRestartTest#restoreFolderOptionsAndPermissionsAfterProcessDeath' 'folders-process-restore.txt'
