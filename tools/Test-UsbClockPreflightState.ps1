$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'UsbClockSafety.ps1')
. (Join-Path $PSScriptRoot 'UsbClockPreflightState.ps1')
$standby="Output thread 0x1, name Test:`n  Standby: yes`n  Output devices: 0x4000000 (AUDIO_DEVICE_OUT_USB_HEADSET)`n"
$paused="MEDIA SESSION SERVICE (dumpsys media_session):`n  package=dev.kyeq.poc`n  state=PlaybackState {state=PAUSED(2), position=1}`n"
$processes="PID NAME`n13935 dev.kyeq.poc`n"
$policy="Available output devices (1):`n  1. Port ID: 4661; USB; {AUDIO_DEVICE_OUT_USB_HEADSET, @:card=1;device=0}`n  USB-Audio - iBasso DC07 Pro`nAvailable input devices (0):`n"
$speaker=$standby.Replace('AUDIO_DEVICE_OUT_USB_HEADSET','AUDIO_DEVICE_OUT_SPEAKER')
$cases=@(
    @{audio=$standby;sessions=$paused;safe=$true},
    @{audio=$standby.Replace('yes','no');sessions=$paused;safe=$false},
    @{audio=$standby;sessions=$paused.Replace('PAUSED(2)','PLAYING(3)');safe=$false},
    @{audio=$standby;sessions=$paused.Replace('PAUSED(2)','BUFFERING(6)');safe=$false},
    @{audio=$standby;sessions=$paused.Replace('PAUSED(2)','STOPPED(1)');safe=$true},
    @{audio=$standby;sessions='permission denied';safe=$false},
    @{audio=$standby;sessions=$paused.Replace('PlaybackState {state=PAUSED(2), position=1}','null');safe=$false},
    @{audio=$standby.Replace('AUDIO_DEVICE_OUT_USB_HEADSET','AUDIO_DEVICE_OUT_SPEAKER');sessions=$paused;safe=$false},
    @{audio=$standby;sessions="MEDIA SESSION SERVICE (dumpsys media_session):`nNo sessions";safe=$true},
    @{audio=$standby;sessions=$paused.Replace('dev.kyeq.poc','com.extreamsd.usbaudioplayerpro').Replace('PAUSED(2)','PLAYING(3)');safe=$false},
    @{audio=$speaker;sessions=$paused;policy=$policy;safe=$true},
    @{audio=$speaker.Replace('yes','no');sessions=$paused;policy=$policy;safe=$false},
    @{audio=$speaker;sessions=$paused;policy=$policy.Replace('Available output devices (1):','Supported profile devices:');safe=$false},
    @{audio=$speaker;sessions=$paused;policy=$policy.Replace('iBasso DC07 Pro','Other USB device');safe=$false}
)
foreach($case in $cases) {
    $state=Get-UsbClockStoppedState $case.audio $case.sessions $processes $case.policy
    if($state.safe -ne $case.safe) {throw "Wrong stopped-state verdict: $($state | ConvertTo-Json -Depth 4 -Compress)"}
    if($state.kyEqPids -notcontains 13935) {throw 'Player PID not retained'}
    if($state.uappUsbReleasedVerifiedByThisCheck) {throw 'MediaSession absence cannot prove UAPP USB release'}
}
Write-Output "$($cases.Count) offline stopped-playback checks passed. No ADB or USB access."
