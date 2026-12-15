# Phase 7D — clock switching and UAC coexistence gates

17 October 2026. **STOP: Gate 0 FAIL. No new takeover or clock test performed.**

Read the [Phase 7A investigation](PHASE7A_DIRECT_USB_FEASIBILITY.md), [Phase 7B safety review](PHASE7B_USB_COEXISTENCE_SAFETY.md) and [Phase 7C physical result](PHASE7C_PHYSICAL_OWNERSHIP.md). This phase preserves their measured ownership/clock data while resolving the previously pending manual recovery verdict.

## Gate results

| Gate | Result | Evidence / consequence |
|---|---|---|
| **0 — functional recovery after 7C** | **FAIL** | Asked whether Android USB audio and iBasso volume/filter controls worked without reconnecting the DAC. User replied: **“Berfungsi setelah cabut-pasang DAC”**. Physical reconnect was required, so automatic recovery did not pass |
| **1 — ownership-only UAC coexistence** | **NOT RUN** | Blocked by Gate 0. No new AC0/AS1 claim, HID action, driver reconnect or retries |
| **2 — separately approved clock-only switch** | **NOT PREPARED / NOT RUN** | Gates 0/1 are not passed. No new clock reads, saved-frequency transaction, SET_CUR 44100, restoration write or execution approval request |

The user's combined answer does not isolate whether audio, UAC controls, or both failed before reconnecting. It establishes that the required combined recovery without replug failed and that functionality worked after replug. Do not invent a more specific symptom, cause or timing. Concurrent UAC access while kyEQ owns AC0/AS1 remains unverified.

Structured result and exact user response: [gate evidence](evidence/phase7d-20261017/gates.json).

## Correction to the Phase 7C verdict

Keep these results as measured:

- Rootless AC0 and AS1 acquisition succeeded once each, without HID2 actions.
- Clock source 5 GET_CUR/GET_RANGE/VALID succeeded; 44100 is one of ten discrete advertised rates. Current frequency was 48000; no rate change was attempted.
- Both interfaces were released and rebound to `snd-usb-audio`; connection closed and worker exited.
- HAL PID 948 and audioserver PID 984 stayed unchanged; no new crash-buffer entries during the recorded trial.
- The subsequent Android USB output thread reported advancing frames and an advancing MediaSession position.

**Those are ownership, readback and software-state results. Overall functional lifecycle recovery is FAIL because replug was required.** The instrumentation `OK (1 test)` and journal `driverRestored=true` do not override this manual gate. Replug is a recovery workaround, not a clean pass. The original device journal remains unchanged; the host verification record now includes this manual result.

## Exact next blocker

The release/rebind procedure must restore **usable Android USB audio and iBasso UAC hardware controls without physical reconnection** before another ownership/coexistence trial or any clock switch proceeds. Merely observing `snd-usb-audio`, unchanged audio processes, a listed USB route or advancing software counters is insufficient.

The precise failing resource/layer is not established. The saved evidence does not determine whether kernel/ALSA state, the vendor HAL/AudioPolicy route, an existing playback handle or the companion-control path failed to recover. No vendor crash was recorded in 7C, so do not relabel this failure as the earlier Phase 6 crash. Do not attribute it to a clock write: none occurred. A separate recovery investigation would need to distinguish those states and verify the physical result; it is not executed by this phase.

The earlier UAPP + iBasso coexistence observation remains valid for that user test. It does not prove kyEQ's recovery procedure or concurrent ownership behavior.

## Scope and validation

Documentation/evidence only. No ADB/device operation, app install, probe-code change, production-player change, system-file modification, root use, driver takeover, reset, HID action, PCM or clock write in Phase 7D. The existing one-shot takeover marker was not cleared. No retry was attempted.

Updated this report, README, the Phase 7C verdict/manual verification, and historical report follow-up links. JSON/link/whitespace consistency checked; unchanged device-capture hashes and unchanged implementation paths checked. Unit tests/build/lint were not rerun for this documentation-only gate result. Prior test/build results retain their original scope.

**Stop after Phase 7D. Gate 1 is blocked; Gate 2 requires passed gates and separate approval later.**
