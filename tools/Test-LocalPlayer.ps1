param([string]$EmulatorSerial = "emulator-5554")
$ErrorActionPreference = "Stop"
if ($EmulatorSerial -notmatch '^emulator-\d+$') { throw 'Use a dedicated emulator; this script grants permissions and changes test state.' }
$adb = 'D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$buildOutput = 'D:\kyEQ-build\output'
& $adb -s $EmulatorSerial install -r "$buildOutput\app\outputs\apk\debug\app-debug.apk"
if ($LASTEXITCODE -ne 0) { throw 'App install failed' }
& $adb -s $EmulatorSerial install -r "$buildOutput\app\outputs\apk\androidTest\debug\app-debug-androidTest.apk"
if ($LASTEXITCODE -ne 0) { throw 'Test install failed' }
& $adb -s $EmulatorSerial shell pm grant dev.kyeq.poc android.permission.POST_NOTIFICATIONS
# Generate/push/scan tools/Generate-PlayerFixtures.py outputs before running this script.
$result = & $adb -s $EmulatorSerial shell am instrument -w -e notClass 'dev.kyeq.poc.feature.player.FolderRestartTest,dev.kyeq.poc.feature.player.LibraryCacheRestartTest,dev.kyeq.poc.feature.player.LibraryScanPerformanceTest,dev.kyeq.poc.feature.player.UsbMixerPlaybackTest' dev.kyeq.poc.test/androidx.test.runner.AndroidJUnitRunner
$result | Tee-Object -FilePath "$buildOutput\phase5-instrumentation.txt"
if (($result -join "`n") -notmatch 'OK \(\d+ tests\)') { throw 'Instrumentation failed; see phase5-instrumentation.txt' }
