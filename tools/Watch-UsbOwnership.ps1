param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-zA-Z0-9-]{1,64}$')][string]$RunId,
    [Parameter(Mandatory=$true)][int]$AudioServerPid,
    [Parameter(Mandatory=$true)][int]$HalPid,
    [ValidateSet('Ownership','Clock')][string]$Experiment='Ownership'
)
$ErrorActionPreference='Stop'
$env:TEMP='D:\kyEQ-build\tmp'; $env:TMP=$env:TEMP
$adbTool='D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$phaseRoot=if($Experiment -eq 'Clock') {'D:\kyEQ-build\phase7e'} else {'D:\kyEQ-build\phase7c'}
$evidenceDir=Join-Path $phaseRoot $RunId
. (Join-Path $PSScriptRoot 'UsbClockSafety.ps1')
[IO.Directory]::CreateDirectory($evidenceDir) | Out-Null
$deadline=[DateTimeOffset]::UtcNow.AddMinutes(10)
$completeAt=$null
$lastStage=''
$stageSinceMs=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
function Publish-Monitor([bool]$Stable,[string]$Reason,[string]$Stage,[string[]]$Processes) {
    $state=[ordered]@{timeMs=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds();stable=$Stable;reason=$Reason;
        stage=$Stage;stageSinceMs=$stageSinceMs;expectedAudioserver=$AudioServerPid;expectedHal=$HalPid;processes=$Processes;experiment=$Experiment}
    $state | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $evidenceDir 'monitor.json') -Encoding utf8
}
function Signal-Abort([string]$Reason) {
    # Only this probe's private app file is written. No system files or USB ioctls.
    & $adbTool -s $Serial shell "run-as dev.kyeq.usbprobe sh -c 'echo $Reason > files/ownership-$RunId.abort'" | Out-Null
}
try {
    while([DateTimeOffset]::UtcNow -lt $deadline) {
        $processList=& $adbTool -s $Serial shell ps -A -o PID,NAME
        if($LASTEXITCODE -ne 0) {throw 'ADB_DISCONNECTED'}
        $audioRows=@($processList | Where-Object {$_ -match '^\s*\d+\s+(audioserver|android\.hardware\.audio\.service\.mediatek)\s*$'})
        $serverMatches=@($audioRows | Where-Object {$_ -match "^\s*$AudioServerPid\s+audioserver\s*$"}).Count -eq 1
        $halMatches=@($audioRows | Where-Object {$_ -match "^\s*$HalPid\s+android\.hardware\.audio\.service\.mediatek\s*$"}).Count -eq 1
        if(!$serverMatches -or !$halMatches -or $audioRows.Count -ne 2) {
            Publish-Monitor $false 'AUDIO_PROCESS_CHANGED' '' $audioRows
            Signal-Abort 'AUDIO_PROCESS_CHANGED'
            & $adbTool -s $Serial logcat -b crash -d | Set-Content -LiteralPath (Join-Path $evidenceDir 'crash-on-abort.txt') -Encoding utf8
            exit 2
        }
        $stage='WAITING_FOR_TEST'
        $raw=& $adbTool -s $Serial shell run-as dev.kyeq.usbprobe cat "files/ownership-$RunId.json" 2>$null
        if($LASTEXITCODE -eq 0) {
            $parsed=($raw -join "`n") | ConvertFrom-Json
            $stage=$parsed.stage
            $raw | Set-Content -LiteralPath (Join-Path $evidenceDir 'ownership.json') -Encoding utf8
            if($stage -notin @('COMPLETE','ABORTED') -and $parsed.pid -and
                !($processList -match "^\s*$($parsed.pid)\s+dev\.kyeq\.usbprobe\s*$")) {throw 'OWNERSHIP_WORKER_DIED'}
            if($Experiment -eq 'Clock' -and $parsed.experiment -ne '7E_CLOCK_ONLY') {throw 'WRONG_EXPERIMENT'}
        }
        if($Experiment -eq 'Clock' -and $stage -notin @('RESTORED','COMPLETE','ABORTED')) {
            $flinger=& $adbTool -s $Serial shell dumpsys media.audio_flinger
            if($LASTEXITCODE -ne 0) {throw 'AUDIO_DUMP_FAILED'}
            $quiescence=Get-UsbAudioQuiescence ($flinger -join "`n")
            if(!$quiescence.safe) {
                $flinger | Set-Content -LiteralPath (Join-Path $evidenceDir 'flinger-on-abort.txt') -Encoding utf8
                throw $quiescence.reason
            }
        }
        # Heartbeat is renewed only AFTER the relevant safety checks succeed.
        & $adbTool -s $Serial shell run-as dev.kyeq.usbprobe touch "files/ownership-$RunId.heartbeat" | Out-Null
        if($LASTEXITCODE -ne 0) {throw 'HEARTBEAT_WRITE_FAILED'}
        if($stage -ne $lastStage) {$lastStage=$stage; $stageSinceMs=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()}
        Publish-Monitor $true 'AUDIO_PROCESSES_UNCHANGED' $stage $audioRows
        if($stage -in @('COMPLETE','ABORTED')) {
            if($null -eq $completeAt) {$completeAt=[DateTimeOffset]::UtcNow}
            if(([DateTimeOffset]::UtcNow-$completeAt).TotalSeconds -ge 5) {exit 0}
        }
        Start-Sleep -Milliseconds 500
    }
    throw 'MONITOR_DEADLINE'
} catch {
    $reason=if($_.Exception.Message -match '^[A-Z_]+$') {$_.Exception.Message} else {'MONITOR_ERROR'}
    Publish-Monitor $false $reason '' @()
    Signal-Abort $reason
    Write-Error $_
    exit 2
}
