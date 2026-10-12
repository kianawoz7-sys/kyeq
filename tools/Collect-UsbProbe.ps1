param([Parameter(Mandatory=$true)][string]$Serial,[switch]$Launch)
$ErrorActionPreference='Stop'
$adbTool='D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$evidenceDir=Join-Path 'D:\kyEQ-build\phase7a\evidence' (Get-Date -Format 'yyyyMMdd-HHmmss')
[IO.Directory]::CreateDirectory($evidenceDir) | Out-Null
if($Launch) {
    & $adbTool -s $Serial shell am start -n dev.kyeq.usbprobe/.ProbeActivity
    if($LASTEXITCODE -ne 0) {throw 'Install the separate probe APK first.'}
    Write-Output 'On the phone: select DC07 Pro, Request USB access & probe, approve the Android USB dialog, then Export JSON or run this command again without -Launch.'
    exit 0
}
# Collection only: never starts playback, claims interfaces or grants USB permission via ADB.
& $adbTool -s $Serial shell run-as dev.kyeq.usbprobe cat files/direct-usb-probe.json > (Join-Path $evidenceDir 'direct-usb-probe.json')
if($LASTEXITCODE -ne 0) {throw 'No probe JSON. Run the phone probe and grant USB access first.'}
$report=Get-Content -LiteralPath (Join-Path $evidenceDir 'direct-usb-probe.json') -Raw | ConvertFrom-Json
if($report.descriptorBytes -gt 0) {
    & $adbTool -s $Serial exec-out run-as dev.kyeq.usbprobe cat files/direct-usb-descriptors.bin > (Join-Path $evidenceDir 'descriptors.bin')
    if($LASTEXITCODE -ne 0) {throw 'Descriptor bytes missing for this report.'}
}
& $adbTool -s $Serial shell dumpsys usb > (Join-Path $evidenceDir 'usb-system.txt')
& $adbTool -s $Serial shell pidof audioserver > (Join-Path $evidenceDir 'audioserver-pid.txt')
[pscustomobject]@{ProbeTime=[DateTimeOffset]::FromUnixTimeMilliseconds($report.timeMs).ToLocalTime();Device=$report.device.product;Closed=$report.connectionClosed;
    Preflight=$report.rootlessIoctlPreflight;IsoStreamingVerified=$report.isoStreamingVerified;
    BitPerfectVerified=$report.bitPerfectVerified;Error=$report.error} | Format-List
Write-Output "Evidence: $evidenceDir"
