# Phase 7E — clarified attended retry, not executed

17 October 2026, Asia/Jakarta. **Prepared only. Fresh explicit approval is required for a new physical trial.** Prior approval is not reused to execute this retry.

## Review of the previous abort

The user now confirms that they manually restarted kyEQ music after it paused. This is consistent with the captured transition from PAUSED/item5 to PLAYING/item26, USB output21 becoming non-standby, and the monitor abort at14:53:13.400. Manual restart is therefore the likely explanation; the old capture did not independently identify the triggering input.

Keep the [original attended result](PHASE7E_ATTENDED_RESULT_20261017.md), raw run `D:/kyEQ-build/phase7e/clock-20261017-01/`, its abort file and all journals/hashes intact. The historical structured field `playbackRestartCause=NOT_ESTABLISHED` remains an accurate capture-time statement. [This later clarification](evidence/phase7e-retry-review/review.json) records the new user evidence separately. No reset, cleanup of old abort markers or new clock result is implied.

The prior worker never started: zero claims, clock transactions or PCM. That abort was a working safety guard, not evidence that the DAC rejects44100. The7C/7D no-replug lifecycle result remains **FAIL_REPLUG_REQUIRED**.

## Did the player service restart playback itself?

Source and saved evidence were inspected without modifying or launching the player:

| Checked area | Finding |
|---|---|
| `LocalPlaybackService.onCreate` | Restores queue/index/position/shuffle/repeat; no `play()` call during restore. Its periodic500ms loop publishes state, checks route and saves position; it does not initiate playback |
| `SavedPlayback` / `PlaybackPersistence` | No persisted autoplay / playWhenReady field |
| `Media3PlayerController.connect` and UI resume | Connect/bind only; no automatic Play action. Explicit song/queue Play and transport toggle can start playback |
| Existing **Stop playback** action | Calls `p.stop()` and sets `p.playWhenReady=false`; stronger isolation than merely observing a PAUSED label |
| Existing mixer-mode restart callback | Can restore the previously captured playWhenReady during a requested output/mixer transition. Do not change output/backend/mixer mode during this trial. The failing Phase6 preferred-mixer path remains excluded |
| Previous process snapshots | Main kyEQ PID13935 before and after. Process restart is not observed. These snapshots do not rule out service-instance recreation inside the same process |
| Existing restore test | `PlayerRestoreTest` asserts restored playback is paused. The saved Phase5 fresh-process run reports `OK (1 test)`; this is historical emulator evidence, not a new Infinix restart test |

There is **no affirmative evidence of spontaneous service autoplay** in the aborted run. User-confirmed manual Play explains the observed activity without assuming a player regression. This is not proof that every Android/OEM/controller lifecycle can never resume playback. A new hands-off observation will check live state before a physical trial; no cold service restart, force-stop, focus test or runtime observation is performed in this preparation turn.

## Operator/user agreement — three distinct windows

1. **Baseline: playback allowed.** Confirm audible ordinary Android USB audio and iBasso hardware volume/filter function. Complete this check before the stop handshake.
2. **STOP / HANDS OFF: no playback.** In kyEQ's Local Player screen, scroll to **Stop playback** and press it. Stop UAPP and release its USB connection. Keep iBasso UAC available. The user explicitly confirms: **“Playback sudah Stop, UAPP USB sudah dilepas, saya tidak akan menekan Play sampai diminta.”**
3. **Recovery: playback allowed only after announced.** The operator explicitly says playback testing may resume only after clock restoration, interface cleanup, fd closure and the final monitor window. Then answer A–D before any recovery reconnect, if possible.

**During window2 DO NOT press Play, choose a song/queue item, or use playback controls in notifications, lock screen, headset or Bluetooth.** Silence is expected in a clock-only test. Do not try to make the DAC sound while the probe owns audio interfaces. Only use iBasso volume/filter controls when asked at the ownership gate; do not use any playback/test-tone function. If Play is pressed accidentally, report it immediately and stop; do not try to hide the event by quickly pausing and continuing.

## Revised procedure after fresh approval

1. Obtain fresh approval for **one attended AC0/AS1 clock5 trial:48000→44100→48000**, including the possible manual-replug workaround. No approval for PCM is requested. Keep the original probe APKs and existing native/test implementation; rebuilding is unnecessary.
2. Use a new run ID, proposed `clock-20261017-02`, only after confirming its evidence/app-private run files do not already exist. Preserve run01 and its abort file. Verify there is no active worker and **no `clock-7e-takeover-attempted` latch**. If a physical clock takeover was actually attempted since the previous report, stop and review; never clear that latch to force a retry. The old7C marker stays.
3. Complete baseline window1, then the Stop/hands-off handshake above. Keep the normal Android output mode; do not enter the Phase6 preferred-mixer experiment, toggle engines, restart services or force-stop packages to manufacture a quiet result.
4. Run the prepared **read-only** stopped-state observer once. It captures9 sets of AudioFlinger, MediaSession, process and LocalPlaybackService records at least2seconds apart (at least16seconds total). For the baseline it requires a visible USB output and **every observed USB output `Standby: yes`**, plus no playing/buffering/unknown state for reported kyEQ/UAPP sessions. A PAUSED label alone cannot pass it. Unknown dumps fail closed.
5. The observer records kyEQ PID and service-instance identity across snapshots. Any playback or process/service change stops observation for review, without killing/restarting anything. A service change alone is a lifecycle observation, not proof of autoplay. If playback returns while the user is hands off, preserve snapshots and investigate before a physical claim. No retry loop waits for a failure to turn green. Absence of a UAPP MediaSession does **not** prove its private USB connection is released; user release plus the existing native driver-ownership guard are still required.
6. After observation PASS, keep hands off. Record current HAL/audioserver PIDs and start the unchanged independent Clock-mode monitor. Require a fresh healthy monitor before starting the worker. A standalone observer PASS does not arm hardware, produce a heartbeat, authorize claims or substitute for this monitor. The monitor continues to enforce actual USB standby before/during ownership; sampling cannot atomically prevent another app from starting audio.
7. Use the existing staged host gates, advancing one at a time: `claim_control`, `claim_stream`, `read_clock`. Confirm AC0/AS1 ownership, untouched/unchanged HID2, AS1 alternate0, original clock5=48000, valid=true and RANGE support for44100/48000. At CLOCK_READY explicitly ask the user to test **iBasso volume and filter only**; they must not start music. A failed coexistence/safety gate stops the trial before the target write.
8. With every preceding gate passed, request SET_CUR44100 **once**, inspect result4/errno0, GET_CUR44100 and VALID=true. Then restore48000 **once** through its separate gate, with verified readback/validity. Preserve existing failure/compensating-restore rules from the [original procedure](PHASE7E_EXPERIMENTAL_CLOCK.md): do not repeat a rejected target write; never issue a blind restore after safety abort, lost ownership, disconnect or HAL failure.
9. After verified clock restoration, release AS1 then AC0, verify unbound, reconnect AC0 once and check both kernel bindings/HID unchanged. Keep playback stopped through the5second post-rebind observation, `finish`, fd closure and final5second monitor window. A failed gate is never bypassed or reset. The existing known-claim release/close cleanup remains unchanged; no device reset, system-file write or automatic takeover retry.
10. Announce **“Cleanup selesai; sekarang boleh Play untuk pemeriksaan recovery.”** Ask separately: **A** audible ordinary Android USB audio; **B** hardware volume; **C** digital filters; **D** whether replug was necessary. Record answers before reconnect if possible. On functional failure preserve logs and stop; manual reconnect is allowed as recovery. It does not convert lifecycle failure to PASS. No PCM/Phase7F follows this test.

### Prepared observer invocation — do not execute until the attended retry is approved

From the project root, replacing SERIAL with the freshly detected device:

```powershell
.\tools\Observe-UsbClockPreflight.ps1 -Serial SERIAL -RunId clock-20261017-02 -StoppedPlaybackConfirmed -HandsOffConfirmed
```

Both switches mean the human actually completed the handshake; do not prefill them based on the old baseline. Evidence goes to `D:/kyEQ-build/phase7e/clock-20261017-02/preflight/`. The observer refuses an existing observation directory, sends **no media commands**, opens **no USB connection**, creates **no test gate/heartbeat**, and cannot start instrumentation or ownership. It is prepared but has not been run on the phone.

After observation passes, use the unchanged monitor/advance/instrumentation commands in the original report with the new run ID and newly recorded PIDs. Do not reuse PID948/984 without checking. Never run all gate commands in a loop. The native one-shot latch and90second gate/8second heartbeat safety limits remain unchanged; a late answer can safely abort rather than extending limits during ownership.

## Validation and unchanged scope

Only new preparation tools, this review/evidence and README were added/updated. Existing `Watch-UsbOwnership.ps1`, `Advance-UsbOwnership.ps1`, `UsbClockSafety.ps1`, probe/APKs, main player, audio/session code, System EQ, UI and DSP remain unchanged.

- Existing8 offline standby checks PASS.
- New10 offline stopped-state checks PASS, including **PAUSED + active USB rejected**, buffering/unknown state rejected, and no false claim of UAPP USB release.
- Stored run01 paused/standby capture passes the new state policy; stored abort/PLAYING capture fails it. These are historical snapshots, not a live observation pass.
- New PowerShell files parse successfully; local links/JSON/whitespace checked. Live observer and service-restart behavior on Infinix remain untested in this turn.
- No ADB command, app install/build, phone media command, USB open/claim, clock read/write, reset or PCM in this preparation turn. Historical capture/report hashes retained; main app has no new diff.

**STOP before execution. Fresh approval and the hands-off handshake are still pending.**
