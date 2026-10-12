# kyEQ Phase 2 - exact real-device smoke test

Use 0.3.0-foundation, version code 4, on the previously validated INFINIX X6739 / Android 14. This is a short regression of the foundation refactor, not another 10-range feasibility study or a long stability test.

APK: D:/kyEQ-build/output/app/outputs/apk/debug/app-debug.apk

Install as an update of dev.kyeq.poc. Keep app data. This retains the prototype's granted notification access; the new settings store starts Flat on first use. Do not claim a pass from host tests alone.

## Spotify + internal/default

1. Select internal speaker/headphone output manually in Android/Spotify. Connected inventory in kyEQ is not proof of the active route. Keep normal safe listening level and stop other equalizers for an unambiguous check.
2. Open kyEQ. The initial screen must be Phase 2 foundation. It must not show Heard change/No change, phase-1 vectors or a Parametric tab.
3. If needed choose Enable media access and grant kyEQ notification-listener access. Choose Start audio and accept the notification permission prompt if shown.
4. Leave DP preferred selected. Start/restart a Spotify track after the audio service starts so a fresh PLAYER_BROADCAST OPEN is emitted. If needed use Spotify's Equalizer entry to open kyEQ.
5. Expect a positive session ID, source PLAYER_BROADCAST, actual DynamicsProcessing engine, control true and ten spectral ranges. Long-press kyEQ to open hidden diagnostics: check actual two channels on this phone, ten real PreEQ ranges per channel, actual cutoffs/gains/input and implementation UUID. JSON export must include those readbacks and any preferred-engine failure.
6. Press Android Back to return. Load Flat, then set 1 kHz to +6 using six plus presses; leave all other gains zero. Expected automatic and actual DP input gain: -9 dB. Check audible change manually. This is a regression of the user-proven response, not automatic acoustic verification.
7. Toggle EQ to bypass and back ON. The ten stored gains must remain unchanged; actual effect enabled must follow the switch. Bypass bypasses the input attenuation too, so it is not a level-matched reference.
8. Enter preset name Foundation Smoke and Save current. Load Flat (all zero, input 0 dB), then load Foundation Smoke (+6 at 1 kHz, input -9). Enter a new name and use Rename. Built-ins cannot be renamed or deleted.
9. Turn EQ OFF, choose Stop & release, force-stop kyEQ through Android Settings and reopen it. The gain, renamed preset, preferred backend and bypass setting must survive. Choose Start audio, restart Spotify playback and check the reacquired positive session receives the saved gains with effect disabled. Turn EQ ON.
10. Verify metadata/artwork. Test Previous, Pause/Play, Next, and the seek slider when duration and ACTION_SEEK_TO are available. Disabled controls mean unsupported/absent player action, not fake commands.
11. Choose Native. The old DP must release before native attaches to the same current positive session. Expect the actual five native centers on this phone: 60/230/910/3.6k/14k. Only those native controls should appear; input preamp is unavailable and ten-range presets must be explicitly labelled stored, not applied. Change one actual native band.
12. Choose DP preferred again. Ten stored gains and headroom must restore on the same live session. Enter diagnostics, temporarily apply an isolated +6 test or native override, then press Back: production gains/backend/bypass must restore.
13. Delete the custom preset, stop/reopen the app and confirm the deletion persists. An edited current configuration may remain after deleting its preset identity.
14. Stop Spotify playback fully and restart it, or close/reopen Spotify. Check fresh OPEN/session reacquisition. When the player emits CLOSE, the old effect should release; an old session's CLOSE must not release a subsequently attached different session. Inspect event history/JSON rather than assuming pause always destroys an audio session.

## YouTube Music and switching

15. While the service runs, start YouTube Music and make it the active player. Metadata/source must switch and the audio engine must use its positive broadcast session, releasing Spotify's old attachment first.
16. Repeat Flat -> 1 kHz +6 -> bypass/enable, preset load, and supported transport/seek checks. Expected input gain -9 for the isolated +6 setting.
17. Switch YouTube Music -> Spotify -> YouTube Music. Check player ownership, session IDs, saved gains, automatic DP choice and no stale CLOSE release.
18. Return kyEQ to background, lock/unlock briefly and return. The visible foreground service should maintain the current session. Stop & release must disable/release processing and remove the service's active state.

## Short external-route follow-up

The session orchestration and automatic apply/selection changed materially, so repeat short representative smoke checks; a long physical matrix is not required here.

| Player | Route | Check |
|---|---|---|
| Spotify | Bluetooth | Fresh/current positive session; actual DP/control/channels; representative 62/1k/8k setting and bypass |
| Spotify | USB - iBasso DC07 Pro | Same short checks; confirm actual listening route manually |
| YouTube Music | Bluetooth | Same short checks and player switching |
| YouTube Music | USB - iBasso DC07 Pro | Same short checks and player switching |

No need to repeat all ten nominal ranges, 30-minute stability, precise latency, repeated stress loops or external capture now. Do not confuse connected-device inventory with confirmed audio routing.

## Record

For each required app record PASS/FAIL/INCONCLUSIVE, route used, app version, metadata/transport result, backend/positive session/source/control, gains/input restore, preset persistence and any error. Export JSON through hidden diagnostics after an error or unexpected fallback.

Expected-DP-unavailable testing on the INFINIX phone is not artificially forced into the public effect. Host tests inject creation failures, wrong band/channel/architecture/control, partial writes and native failures. A different unsupported OEM should expose its actual native capability and explicit DP failure without crashing.

Stop after this smoke/foundation review. Do not proceed to production UI without the user's instruction.
