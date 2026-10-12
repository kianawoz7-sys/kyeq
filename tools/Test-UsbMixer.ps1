param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [switch]$PlaybackMatrix
)
$ErrorActionPreference='Stop'
$env:TEMP='D:\kyEQ-build\tmp'; $env:TMP=$env:TEMP
$adb='D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$output='D:\kyEQ-build\verification\phase6-usb'
[IO.Directory]::CreateDirectory($output) | Out-Null
function Invoke-Probe([string]$Method,[string[]]$Extra=@()) {
    $serverBefore=(& $adb -s $Serial shell pidof audioserver | Out-String).Trim()
    $result=& $adb -s $Serial shell am instrument -w -r -e class $Method @Extra dev.kyeq.poc.test/androidx.test.runner.AndroidJUnitRunner
    $suffix=if($Extra.Count -gt 0) {'-'+($Extra -join '-').Replace('-e-','')} else {''}
    $stem=$Method.Split('#')[-1]+$suffix
    Start-Sleep -Milliseconds 1000 # Include asynchronous output standby/cleanup in the verdict.
    $serverAfter=(& $adb -s $Serial shell pidof audioserver | Out-String).Trim()
    # Playback assertions run before cleanup. A vendor crash during clear/standby must fail the test too.
    $stable=$serverBefore.Length -gt 0 -and $serverBefore -eq $serverAfter
    @($result,"audioserver before=$serverBefore after=$serverAfter stable=$stable") |
        Set-Content -LiteralPath (Join-Path $output ($stem+'.txt'))
    if(-not $stable) {
        & $adb -s $Serial logcat -b crash -d > (Join-Path $output ($stem+'-crash.txt'))
        Write-Warning 'Audioserver restarted or disappeared during the probe/cleanup. Playback alone is not a pass.'
    }
    return (($result -join "`n") -match 'OK \(1 test\)' -and $stable)
}
function Save-Report([string]$Name) {
    $json=& $adb -s $Serial shell run-as dev.kyeq.poc cat "files/$Name"
    if($LASTEXITCODE -ne 0) {throw "Report unavailable: $Name"}
    $json | Set-Content -LiteralPath (Join-Path $output $Name)
    return ($json -join "`n" | ConvertFrom-Json)
}
# Install the correctly signed app/test APK first. This tool never uninstalls or replaces app data.
if(-not (Invoke-Probe 'dev.kyeq.poc.feature.player.UsbMixerCapabilityTest#exportActualPublicMixerCapabilities')) {
    throw 'Capability probe failed; inspect the saved instrumentation log.'
}
$capabilities=Save-Report 'usb-mixer-capabilities.json'
$capabilities.outputs | Where-Object {$_.type -in @(11,12,22)} | ForEach-Object {
    [pscustomobject]@{Name=$_.productName;Id=$_.id;Mixers=$_.supportedMixers.Count;
        BitPerfect=(@($_.supportedMixers | Where-Object bitPerfect).Count)}
} | Format-Table -AutoSize
if($PlaybackMatrix) {
    :matrix foreach($native in @('false','true')) {
        foreach($rate in @(44100,48000,96000)) {
            $mode=if($native -eq 'true') {'NATIVE_RATE'} else {'ANDROID'}
            $passed=Invoke-Probe 'dev.kyeq.poc.feature.player.UsbMixerPlaybackTest#playRequestedRateThroughExistingService' @('-e','rate',"$rate",'-e','native',$native)
            $report=Save-Report "usb-$rate-$mode.json"
            $a=$report.lastAttempt
            [pscustomobject]@{Passed=$passed;Mode=$mode;Source=$a.source.sampleRate;Output=$a.playbackFormat.sampleRate;
                Encoding=$a.playbackFormat.encoding;Set=$a.setResult;Readback=$a.preferredReadback.format.sampleRate;
                Routed=$a.actualRoutedDevice.name;DacDisplay='Manual observation pending'} | Format-List
            if(-not $passed) {Write-Warning 'Playback probe failed. Evidence retained; matrix stopped for review.'; break matrix}
        }
    }
}
Write-Output "Evidence: $output"
