param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-zA-Z0-9-]{1,64}$')][string]$RunId,
    [Parameter(Mandatory=$true)][switch]$StoppedPlaybackConfirmed,
    [Parameter(Mandatory=$true)][switch]$HandsOffConfirmed
)
$ErrorActionPreference='Stop'
$env:TEMP='D:\kyEQ-build\tmp'; $env:TMP=$env:TEMP
if(!$StoppedPlaybackConfirmed -or !$HandsOffConfirmed) {throw 'User must confirm Stop playback and no Play/media input'}
. (Join-Path $PSScriptRoot 'UsbClockSafety.ps1')
. (Join-Path $PSScriptRoot 'UsbClockPreflightState.ps1')
$adbTool='D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$observationDir=Join-Path (Join-Path 'D:\kyEQ-build\phase7e' $RunId) 'preflight'
if(Test-Path -LiteralPath $observationDir) {throw 'Observation already exists. Preserve it; no automatic rerun.'}
[IO.Directory]::CreateDirectory($observationDir) | Out-Null
$initialPids=$null
$initialService=$null
$samples=@()
try {
    # Nine snapshots two seconds apart: at least 16 seconds without input, no playback commands.
    for($sample=0;$sample -lt 9;$sample++) {
        if($sample -gt 0) {Start-Sleep -Seconds 2}
        $snapshots=@{}
        foreach($item in @(
            @{name='flinger';args=@('shell','dumpsys','media.audio_flinger')},
            @{name='sessions';args=@('shell','dumpsys','media_session')},
            @{name='policy';args=@('shell','dumpsys','media.audio_policy')},
            @{name='processes';args=@('shell','ps','-A','-o','PID,NAME')},
            @{name='services';args=@('shell','dumpsys','activity','services','dev.kyeq.poc')}
        )) {
            $raw=& $adbTool -s $Serial @($item.args) 2>&1
            if($LASTEXITCODE -ne 0) {throw "Cannot read $($item.name); stop observation"}
            $snapshots[$item.name]=$raw -join "`n"
            $raw | Set-Content -LiteralPath (Join-Path $observationDir "$sample-$($item.name).txt") -Encoding utf8
        }
        $state=Get-UsbClockStoppedState $snapshots.flinger $snapshots.sessions $snapshots.processes $snapshots.policy
        if($snapshots.services -notmatch 'ACTIVITY MANAGER SERVICES|ACTIVITY MANAGER RUNNING SERVICES') {
            throw 'SERVICE_DUMP_UNRECOGNIZED'
        }
        $service=@([regex]::Matches($snapshots.services,'(?m)^\s*\*\s*ServiceRecord\{[^\r\n]*LocalPlaybackService[^\r\n]*') |
            ForEach-Object {$_.Value.Trim()}) -join '|'
        $pids=$state.kyEqPids -join ','
        if($sample -eq 0) {$initialPids=$pids;$initialService=$service}
        $record=[ordered]@{sample=$sample;timeMs=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds();state=$state;
            localPlaybackServiceRecord=$service;processChanged=($pids -ne $initialPids);serviceRecordChanged=($service -ne $initialService)}
        $samples+=$record
        if(!$state.safe) {throw $state.reason}
        if($pids -ne $initialPids -or $service -ne $initialService) {throw 'PLAYER_PROCESS_OR_SERVICE_CHANGED_REVIEW_REQUIRED'}
    }
    [ordered]@{result='PASS_STOPPED_OBSERVATION';samples=$samples;physicalTrialAuthorized=$false;
        coldServiceRestartTested=$false;usbConnectionOpened=$false;mediaCommandsSent=0} |
        ConvertTo-Json -Depth 9 | Set-Content -LiteralPath (Join-Path $observationDir 'result.json') -Encoding utf8
    Write-Output 'Stopped observation passed. Keep hands off. Existing independent HAL/USB monitor and separate approval are still required.'
} catch {
    [ordered]@{result='FAIL_STOPPED_OBSERVATION';error=$_.Exception.Message;samples=$samples;physicalTrialAuthorized=$false;
        coldServiceRestartTested=$false;usbConnectionOpened=$false;mediaCommandsSent=0} |
        ConvertTo-Json -Depth 9 | Set-Content -LiteralPath (Join-Path $observationDir 'result.json') -Encoding utf8
    throw
}
