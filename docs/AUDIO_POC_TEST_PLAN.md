# Physical-device audio feasibility gate

Every initial matrix entry is NOT TESTED. Do not freeze the audio architecture or implement the production app until the required apps have demonstrated changes in their actual output.

## Record context

Device / manufacturer / model, Android version and API, kyEQ APK version, player version/package, local vs remote playback, player EQ and OEM effects, volume, normalization setting, physical route, DAC/headphone model, session source and ID, actual center frequency/gain range, and test date. Change only one variable at a time.

For UAPP explicitly record Android output vs its direct USB driver. Connected-device inventory in kyEQ is not evidence of which route the music actually uses.

## Separate gates

| Gate | Pass evidence | Failure or inconclusive |
|---|---|---|
| Metadata | Live title/artist and source correspond to the active track | Missing or stale metadata |
| Remote controls | Previous, play/pause, next and supported seek affect the target player | A command log alone is insufficient; unsupported actions stay disabled |
| Discovery | Fresh player OPEN or valid panel supplies current positive audio ID | No ID, session 0, guessed/manual ID, stale session |
| Native attach | Correct session selected, effect constructed, control true | Failure, control false, wrong session |
| Parameter command | +10 request and native band readback agree within advertised range | Native error or mismatch; smaller gain range must be recorded |
| Audible processing | Repeatable boost vs flat vs bypass difference from that player on that output | Only slider/readback changes, no audible difference, or ambiguous comparison |
| Lifecycle | New tracks/sessions, output changes and screen lock remain correct; stop releases | Stale attachment, routing breaks, effect persists after stop |

A manual ADB session may pass native attach and audible processing while automatic discovery remains failed. Do not merge these outcomes.

## A/B procedure

1. Disable competing equalizers for the baseline and use a safe low volume.
2. Start kyEQ first. Start a local target-player track with sufficient energy near 1 kHz.
3. Enable media access and verify the title separately from the audio-session field.
4. Confirm target package, session source, control, native implementation and actual band center.
5. Repeat flat → boost → bypass → boost → flat on the same passage. Keep route, volume and player settings fixed. Readback is a diagnostic only.
6. Capture the listening result and notes in the report. For an ambiguous track, repeat with another suitable track.
7. Prefer external output measurements if available: capture identical passages / stable source material via the physical output and compare frequency response. If the device only offers +6 dB, record +6 dB; do not describe it as a +10 dB result.
8. Pause / resume, next track, close / reopen player, switch supported output, lock screen for at least 5 minutes. Restart the probe after process death and confirm no stale session is silently reused.
9. Stop via kyEQ and its notification. Confirm the native effect is disabled/released and the sound returns to baseline.

## Routes and devices

Test wired / built-in Android output first, then Bluetooth and normal Android USB output where available. Repeat on API 29, a modern Android release and at least two OEM implementations before broad support claims. Remote casting is not a local Android audio path and should be marked out of scope.

## Honest outcome

- PASS: independently observed audible/measurement difference, current correct player session, and sufficient recorded context.
- FAIL: repeatable no change or required discovery/attach/control failure.
- INCONCLUSIVE: unstable stimulus, uncertain route/session, conflicting effects, or insufficient evidence.
- NOT TESTED: no physical run was performed.

A Heard change button is a manually supplied observation, not a measured pass. The reviewer fills the matrix from evidence. The architecture remains provisional until all required player rows pass; UAPP direct USB limitations must stay explicit.
