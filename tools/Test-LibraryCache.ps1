param([string]$EmulatorSerial = 'emulator-5554', [switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
if ($EmulatorSerial -notmatch '^emulator-\d+$') { throw 'Use a dedicated emulator; these proofs mutate only synthetic fixture data.' }
$adb = 'D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$python = 'C:\Users\Lenovo\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'
$output = 'D:\kyEQ-build\output'
if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot 'Build-Poc.ps1') -Tasks @(':app:testDebugUnitTest', ':app:assembleDebug', ':app:assembleDebugAndroidTest', ':app:lintDebug')
}
& $python (Join-Path $PSScriptRoot 'Generate-FolderFixtures.py')
if ($LASTEXITCODE -ne 0) { throw 'Folder fixture generation failed' }
& $python (Join-Path $PSScriptRoot 'Generate-LibraryCacheFixtures.py')
if ($LASTEXITCODE -ne 0) { throw '120-song fixture generation failed' }
& $adb -s $EmulatorSerial shell mkdir -p /sdcard/Music /sdcard/Download/kyEQ-FolderProofSources
& $adb -s $EmulatorSerial push 'D:\kyEQ-build\verification\library-cache-fixtures\kyEQ-CacheProof' /sdcard/Music/
if ($LASTEXITCODE -ne 0) { throw 'Library fixture push failed' }
& $adb -s $EmulatorSerial push 'D:\kyEQ-build\verification\folder-fixtures\sources\.' /sdcard/Download/kyEQ-FolderProofSources/
if ($LASTEXITCODE -ne 0) { throw 'Changed metadata fixture push failed' }
& $adb -s $EmulatorSerial install -r "$output\app\outputs\apk\debug\app-debug.apk"
if ($LASTEXITCODE -ne 0) { throw 'App install failed' }
& $adb -s $EmulatorSerial install -r "$output\app\outputs\apk\androidTest\debug\app-debug-androidTest.apk"
if ($LASTEXITCODE -ne 0) { throw 'Test install failed' }
& $adb -s $EmulatorSerial shell pm grant dev.kyeq.poc android.permission.POST_NOTIFICATIONS
function Invoke-LibraryProof([string]$TestClass, [int]$Count, [string]$LogName) {
    & $adb -s $EmulatorSerial shell am force-stop dev.kyeq.poc
    $result = & $adb -s $EmulatorSerial shell am instrument -w -e class $TestClass dev.kyeq.poc.test/androidx.test.runner.AndroidJUnitRunner
    $result | Tee-Object -FilePath (Join-Path $output $LogName)
    if (($result -join "`n") -notmatch "OK \($Count tests?\)") { throw "Library proof failed: $TestClass" }
}
Invoke-LibraryProof 'dev.kyeq.poc.feature.player.LibraryIndexStoreTest' 4 'library-index-store-tests.txt'
Invoke-LibraryProof 'dev.kyeq.poc.feature.player.LibraryScanPerformanceTest' 2 'library-incremental-performance.txt'
Invoke-LibraryProof 'dev.kyeq.poc.feature.player.LibraryCacheRestartTest#prepareCached120SongIndex' 1 'library-cache-process-prepare.txt'
& $adb -s $EmulatorSerial shell am force-stop dev.kyeq.poc
$cold = & $adb -s $EmulatorSerial shell am start -W -n dev.kyeq.poc/.MainActivity
$cold | Tee-Object -FilePath (Join-Path $output 'library-cold-activity-start.txt')
Invoke-LibraryProof 'dev.kyeq.poc.feature.player.LibraryCacheRestartTest#coldReopenLoadsPersistentIndexWithoutAnyScanAndResumeStaysIdle' 1 'library-cache-process-restore.txt'
$benchmarkLines = foreach ($log in @('library-incremental-performance.txt', 'library-cache-process-restore.txt')) {
    foreach ($line in Get-Content -LiteralPath (Join-Path $output $log)) {
        if ($line -match 'KYEQ_LIBRARY_BENCHMARK (\{.*\})') { $Matches[1] | ConvertFrom-Json }
    }
}
$benchmarkLines | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $output 'library-cache-benchmarks.json')
