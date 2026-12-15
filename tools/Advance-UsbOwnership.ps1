param(
    [Parameter(Mandatory=$true)][string]$Serial,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-zA-Z0-9-]{1,64}$')][string]$RunId,
    [Parameter(Mandatory=$true)][ValidateSet('claim_control','claim_stream','read_clock','switch_clock','restore_clock','release','restore','finish','abort')][string]$Command,
    [ValidateSet('Ownership','Clock')][string]$Experiment='Ownership'
)
$ErrorActionPreference='Stop'
$adbTool='D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
if($Command -eq 'abort') {
    & $adbTool -s $Serial shell "run-as dev.kyeq.usbprobe sh -c 'echo EXPLICIT_HOST_ABORT > files/ownership-$RunId.abort'"
    exit $LASTEXITCODE
}
$phaseRoot=if($Experiment -eq 'Clock') {'D:\kyEQ-build\phase7e'} else {'D:\kyEQ-build\phase7c'}
$monitorPath=Join-Path (Join-Path $phaseRoot $RunId) 'monitor.json'
$monitor=Get-Content -LiteralPath $monitorPath -Raw | ConvertFrom-Json
if(!$monitor.stable -or $monitor.experiment -ne $Experiment -or [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()-$monitor.timeMs -gt 5000) {
    throw 'HAL monitor is not fresh/healthy; command refused.'
}
if($Command -eq 'finish' -and ($monitor.stage -ne 'RESTORED' -or
    [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()-$monitor.stageSinceMs -lt 5000)) {
    throw 'The five-second post-reconnect HAL observation window has not passed.'
}
$processList=& $adbTool -s $Serial shell ps -A -o PID,NAME
if($LASTEXITCODE -ne 0 -or !($processList -match "^\s*$($monitor.expectedAudioserver)\s+audioserver\s*$") -or
    !($processList -match "^\s*$($monitor.expectedHal)\s+android\.hardware\.audio\.service\.mediatek\s*$")) {
    & $adbTool -s $Serial shell "run-as dev.kyeq.usbprobe sh -c 'echo AUDIO_PROCESS_CHANGED > files/ownership-$RunId.abort'"
    throw 'Audio process changed; safety abort signalled.'
}
$raw=& $adbTool -s $Serial shell run-as dev.kyeq.usbprobe cat "files/ownership-$RunId.json"
if($LASTEXITCODE -ne 0) {throw 'Trial journal unavailable'}
$report=($raw -join "`n") | ConvertFrom-Json
$expected=@{claim_control='PREPARED';claim_stream='CONTROL_OWNED';read_clock='BOTH_OWNED';release='CLOCK_READ_HOLD';restore='RELEASED';finish='RESTORED'}
if($Experiment -eq 'Clock') {
    if($report.experiment -ne '7E_CLOCK_ONLY') {throw 'Wrong trial journal'}
    $expected['switch_clock']='CLOCK_READY'; $expected['restore_clock']='CLOCK_SWITCHED'; $expected['release']='CLOCK_RESTORED'
    if($Command -ne 'finish') {
        . (Join-Path $PSScriptRoot 'UsbClockSafety.ps1')
        $flinger=& $adbTool -s $Serial shell dumpsys media.audio_flinger
        if($LASTEXITCODE -ne 0) {throw 'Audio dump unavailable; command refused'}
        $quiescence=Get-UsbAudioQuiescence ($flinger -join "`n")
        if(!$quiescence.safe) {
            & $adbTool -s $Serial shell "run-as dev.kyeq.usbprobe sh -c 'echo ANDROID_USB_PLAYBACK_DETECTED > files/ownership-$RunId.abort'"
            throw $quiescence.reason
        }
    }
} elseif($Command -in @('switch_clock','restore_clock')) {throw 'Clock commands require the Clock experiment'}
if($report.stage -ne $expected[$Command]) {throw "Command $Command refused in stage $($report.stage)"}
& $adbTool -s $Serial shell "run-as dev.kyeq.usbprobe sh -c 'echo $Command > files/ownership-$RunId.command'"
if($LASTEXITCODE -ne 0) {throw 'Gate write failed'}
Write-Output "Gate sent: $Command (run $RunId). No automatic retry."
