# Pure parser, no device access. Used only by the explicitly selected Clock experiment.
function Get-UsbAudioQuiescence([string]$Dump) {
    $sections = [regex]::Matches($Dump, '(?ms)^Output thread [^\r\n]+\r?\n(?<body>.*?)(?=^Output thread |\z)')
    if ($sections.Count -eq 0) { return [pscustomobject]@{safe=$false;reason='AUDIO_DUMP_UNRECOGNIZED';usbThreads=0} }
    $usbThreads=0
    foreach ($section in $sections) {
        # Match only the current header, never historical track/route events further down.
        $body=$section.Groups['body'].Value
        $header=($body -split '\r?\n' | Select-Object -First 25) -join "`n"
        if ($header -match '(?m)^\s*Output devices:.*AUDIO_DEVICE_OUT_USB_') {
            $usbThreads++
            if ($header -notmatch '(?m)^\s*Standby:\s+yes\s*$') {
                return [pscustomobject]@{safe=$false;reason='ANDROID_USB_OUTPUT_NOT_STANDBY';usbThreads=$usbThreads}
            }
        }
    }
    return [pscustomobject]@{safe=$true;reason='NO_ACTIVE_ANDROID_USB_OUTPUT_OBSERVED';usbThreads=$usbThreads}
}
