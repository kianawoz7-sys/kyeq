$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'UsbClockSafety.ps1')
$inactive="Output thread 0x1, name Test:`n  I/O handle: 21`n  Standby: yes`n  Output devices: 0x4000000 (AUDIO_DEVICE_OUT_USB_HEADSET)`n"
$active=$inactive.Replace('Standby: yes','Standby: no')
$cases=@(
    @{dump=$inactive;safe=$true},
    @{dump=$active;safe=$false},
    @{dump='';safe=$false},
    @{dump='permission denied';safe=$false},
    @{dump=$inactive.Replace('Standby: yes','Standby: unknown');safe=$false},
    @{dump=$inactive.Replace('AUDIO_DEVICE_OUT_USB_HEADSET','AUDIO_DEVICE_OUT_SPEAKER').Replace('Standby: yes','Standby: no');safe=$true},
    @{dump=$inactive+$active;safe=$false},
    @{dump=$inactive+"    historical event AUDIO_DEVICE_OUT_USB_HEADSET`n";safe=$true}
)
foreach($case in $cases) {
    $result=Get-UsbAudioQuiescence $case.dump
    if($result.safe -ne $case.safe) {throw "Unexpected parser result: $($result | ConvertTo-Json -Compress)"}
}
Write-Output "$($cases.Count) offline quiescence parser checks passed. No ADB or USB access."
