# Read-only observation policy. Does not change the existing USB/ownership safety guards.
function Get-UsbClockStoppedState([string]$AudioDump,[string]$SessionDump,[string]$ProcessDump,[string]$PolicyDump='') {
    $quiet=Get-UsbAudioQuiescence $AudioDump
    # Stop may release every USB stream. Absence is accepted only with the actual
    # DC07 available-device record AND all remaining output threads in standby.
    $available=[regex]::Match($PolicyDump,'(?ms)^\s*Available output devices[^\r\n]*\r?\n(?<devices>.*?)(?=^\s*Available input devices|\z)')
    $dc07Available=$available.Success -and $available.Groups['devices'].Value -match 'iBasso DC07 Pro' -and
        $available.Groups['devices'].Value -match '(?m)^\s*\d+\.\s+Port ID:\s+\d+;.*AUDIO_DEVICE_OUT_USB_(HEADSET|DEVICE).*card=\d+;device=\d+'
    $outputSections=[regex]::Matches($AudioDump,'(?ms)^Output thread [^\r\n]+\r?\n(?<body>.*?)(?=^Output thread |\z)')
    $allStandby=$outputSections.Count -gt 0
    foreach($output in $outputSections) {
        $header=($output.Groups['body'].Value -split '\r?\n' | Select-Object -First 25) -join "`n"
        if($header -notmatch '(?m)^\s*Standby:\s+yes\s*$') {$allStandby=$false}
    }
    $players=@()
    $sections=[regex]::Matches($SessionDump,'(?ms)^\s*package=(?<package>[^\r\n]+)\r?\n(?<body>.*?)(?=^\s*package=|\z)')
    foreach($section in $sections) {
        $package=$section.Groups['package'].Value.Trim()
        if($package -notin @('dev.kyeq.poc','com.extreamsd.usbaudioplayerpro')) {continue}
        $body=$section.Groups['body'].Value
        $state=[regex]::Match($body,'state=PlaybackState\s*\{state=(?:[A-Z_]+\()?(?<code>\d+)')
        $code=if($state.Success) {[int]$state.Groups['code'].Value} else {$null}
        $players += [pscustomobject]@{package=$package;state=$code}
    }
    $playerPids=@([regex]::Matches($ProcessDump,'(?m)^\s*(\d+)\s+dev\.kyeq\.poc\s*$') | ForEach-Object {[int]$_.Groups[1].Value})
    $sessionReadable=$SessionDump -match 'MEDIA SESSION SERVICE|MediaSessionService|Session stack|Sessions Stack'
    $reason=if(!$quiet.safe) {$quiet.reason}
        elseif($quiet.usbThreads -lt 1 -and (!$dc07Available -or !$allStandby)) {'NO_VERIFIED_IDLE_USB_BASELINE'}
        elseif(!$sessionReadable) {'MEDIA_SESSION_DUMP_UNRECOGNIZED'}
        elseif($players | Where-Object {$null -eq $_.state -or $_.state -notin @(0,1,2)}) {'PLAYER_NOT_STOPPED_OR_STATE_UNKNOWN'}
        else {'STOPPED_BASELINE_OBSERVED'}
    [pscustomobject]@{safe=($reason -eq 'STOPPED_BASELINE_OBSERVED');reason=$reason;usbThreads=$quiet.usbThreads;
        baselineKind=$(if($quiet.usbThreads -gt 0) {'USB_OUTPUT_STANDBY'} else {'NO_USB_STREAM_ALL_OUTPUTS_STANDBY'});
        dc07AvailableInPolicy=$dc07Available;allOutputsStandby=$allStandby;
        players=$players;kyEqPids=$playerPids;uappUsbReleasedVerifiedByThisCheck=$false}
}
