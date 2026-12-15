# Phase 7C — controlled USB ownership test

17 October 2026. **Overall functional lifecycle: FAIL — physical DAC reconnect required. Ownership and clock discovery: PASS.** In [Phase 7D Gate 0](PHASE7D_CLOCK_COEXISTENCE.md), the user reported that functionality worked after unplug/replug. The earlier binding recovery, stable HAL/audioserver and advancing Android USB frames therefore do not constitute functional recovery. Clock source 5 still advertises 44.1 kHz; no frequency change or PCM was tested.

The user explicitly authorized one physical ownership trial after the [Phase 7B review](PHASE7B_USB_COEXISTENCE_SAFETY.md). No PCM streaming is authorized.

## Real-device result — run device-20261017-01

The user confirmed playback stopped, UAPP's USB connection released and unplug/replug recovery prepared. Device identity/topology and original kernel audio bindings were verified before the first claim. Execution: **14:13:48–14:15:32 WIB**, app UID **10335**, worker PID **14655**, device `/dev/bus/usb/002/002`. No root or system-file writes.

| Step | Measured result |
|---|---|
| Baseline | AC0 and AS1: `snd-usb-audio`; HID2: unbound (`GETDRIVER` errno 61) |
| Acquire AC0 | Conditional DISCONNECT_CLAIM: **0 / errno 0**, one attempt; AS1 remained kernel-owned |
| Acquire AS1 | Conditional DISCONNECT_CLAIM: **0 / errno 0**, one attempt; both audio interfaces then `usbfs` |
| Streaming alternate | GET_INTERFACE: **alternate 0**, zero bandwidth |
| Clock source 5 | CUR **48000 Hz**, VALID **true**; all four clock GET transactions succeeded |
| Release AS1 then AC0 | Both **0 / errno 0**, one release each; both then unbound |
| Restore through AC0 | One CONNECT: **1 / errno 0**; both interfaces returned to `snd-usb-audio` |
| Close/worker exit | `connectionClosed=true`; instrumentation worker exited, releasing any remaining process resources |
| HAL/audioserver | MediaTek HAL **948 → 948**, audioserver **984 → 984**; no new crash-buffer entries |
| Post-cleanup observation | Monitor stayed healthy through five seconds after reconnect and five seconds after completion |
| Ordinary Android USB playback / UAC recovery | Software USB frames advanced **153600**, MediaSession position advanced **3014 ms**, but the user subsequently reported functionality only after DAC unplug/replug: **combined no-replug recovery FAIL**. Individual pre-replug symptoms were not specified |
| iBasso UAC coexistence | **Not tested concurrently**; HID2 was unbound in every ownership snapshot and never claimed/modified by kyEQ |

### Actual clock frequency list

GET_RANGE returned **ten discrete subranges**, each MIN=MAX with RES=0:

**44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000, 705600, 768000 Hz.**

Thus **44100 Hz is advertised by the actual UAC2 clock on this DAC/firmware**, rather than inferred from specifications or Android mixer formats. No frequency was set, so this run does not prove switching to 44100 or successful PCM at that rate. The initial clock remained 48000 Hz during readback.

Read transactions: frequency CUR returned 4 bytes; validity CUR 1 byte; RANGE header 2 bytes; complete RANGE 122 bytes, all errno 0. No SET_CUR, explicit SET_INTERFACE, HID action, reset, valid URB or audio payload. Kernel detach/reprobe can itself perform configuration work; these zero counters describe the probe's explicit operations.

### Coexistence and recovery interpretation

This proves that rootless claim/release and driver binding restoration can succeed without restarting the audio services. The subsequent user answer to Gate 0 was **“Berfungsi setelah cabut-pasang DAC”**. Accordingly, **overall functional lifecycle recovery is FAIL**, despite ownership and clock discovery passing. Physical reconnect restored the reported combined functionality; it does not turn the release/rebind procedure into a clean pass. The reply did not isolate which individual audio/UAC function failed before reconnecting.

After the ownership worker exited, a short verification used only the existing kyEQ MediaSession Play/Pause and ordinary Android output; no volume or mixer-preference command was issued. Output I/O handle **21**, client PID **13935**, track **4296** was active on `AUDIO_DEVICE_OUT_USB_HEADSET`, stereo 48000 Hz / HAL PCM32. Output frames increased **761403392 → 761556992**; session position increased **120680 → 123694 ms**. The original paused state was restored. This is stronger software recovery evidence than route inventory, but does not certify audible delivery or bit-perfect transport. See [sanitized playback snapshots](evidence/phase7c-20261017/normal-playback.json).

Isolation limit: AudioFlinger history also records creation of that normal Android kyEQ track at **14:14:25.736**, inside the ownership interval. No probe PCM was sent and ownership readbacks remained exclusive, but the interval cannot be described as having no Android playback-client activity throughout. Initial quiescence was checked; PID monitoring does not prevent a later client from starting. This run does not establish simultaneous kernel/direct streaming.

Unlike the earlier Phase 7A capture where HID2 was `usbfs`, HID2 was unbound throughout this trial. The iBasso app was not exercised while kyEQ held 0/1; **do not convert an untouched HID interface into a claim of concurrent iBasso compatibility**. The later combined user result required replug. A future concurrent check is blocked until functional recovery is resolved; no second takeover is being performed as part of this result correction.

Evidence: [unaltered device journal](evidence/phase7c-20261017/ownership.json), [host verification/manual-result record](evidence/phase7c-20261017/verification.json), [final HAL monitor](evidence/phase7c-20261017/monitor-final.json), [instrumentation output](evidence/phase7c-20261017/instrumentation.txt). Instrumentation reported `OK (1 test)` for ownership/readback/binding recovery; manual functional recovery is deliberately recorded separately. Raw logs remain in `D:/kyEQ-build/phase7c/device-20261017-01/`.

## Prepared experiment

Existing standalone package `dev.kyeq.usbprobe` updated to **0.7.1-ownership-probe / code 2**. Main kyEQ package/source/output defaults remain unchanged. Hardware execution is isolated in `PhysicalUsbOwnershipTest#oneControlledOwnershipTrial`, skipped unless the explicit `ONE_APPROVED_TRIAL` instrumentation argument is supplied.

Each transition requires a fresh host command and live HAL-monitor heartbeat:

`PREPARED → CONTROL_OWNED → BOTH_OWNED → CLOCK_READ_HOLD → RELEASED → RESTORED → COMPLETE`

- Validate exact Infinix/API, DC07 VID/PID, configuration, PCM16 topology and clock 5.
- Require both original audio bindings to be `snd-usb-audio`; reject other owners.
- Conditional detach/claim only for interfaces **0 and 1**, once each; native guards reject HID 2 and unsupported action numbers.
- Read only clock 5 CUR/VALID/RANGE and AS1's current alternate. No clock writes, alternate writes, device reset, PCM, valid URB or HID action.
- Hold briefly for the user's iBasso UAC control check, with a 90-second maximum gate wait and eight-second heartbeat-loss abort.
- Raw release AS1 then AC0; only after both successful releases and fresh HAL checks, one kernel CONNECT request through AC0. No per-interface Java reconnect side effects and no failed takeover/reconnect retries.
- Journal attempted actions before syscalls. A persistent one-shot marker prevents a second physical takeover attempt. A failed conditional claim can still have detached a driver; close alone is not a recovery pass.
- On error/HAL loss, release this fd's known claims and close; do not automatically reprobe after an abort or partial acquisition. Record physical replug as lifecycle failure if required.
- Observe audio processes at least five seconds after reconnect and again after connection closure. Verify normal Android USB playback afterward, separately from binding success.

Native driver ioctls have no guaranteed hard cancellation timeout; the independent host monitor cannot make a stuck kernel operation return. Physical unplug/replug remains the emergency recovery.

## Validation already performed

- **17 JVM tests PASS**: 13 descriptor/clock tests and four ownership/recovery policy tests.
- **4 JNI/lifecycle instrumentation tests PASS on Infinix**, using invalid fds/no device opening; audio processes unchanged. These are not takeover results.
- Probe/test APK builds PASS; probe lint **0 errors / 8 warnings**.
- Host monitor smoke check PASS: PID checks, heartbeat and handling of an absent physical-trial journal. No USB connection or takeover was started by that check.
- Baseline observed during preparation: vendor HAL PID **948**, audioserver **984**. Re-record immediately before the real trial. Kernel: `5.10.226-android12-9-00047-g4968e29b7f92-ab12786767`; this does not identify the full vendor source diff.
- Test APK rebuilt/updated after the final cleanup-ledger change. Existing main player source has no diff from the preserved baseline.

APK: `D:/kyEQ-build/output/kyEQ-0.7.1-usb-ownership-probe.apk`.

APK SHA-256: `5D1B5BBF7D11EB33B0D377A7433407C288047F6A85A49002AA7B2F8CF1714DAC`.

Build/guard logs: `D:/kyEQ-build/phase7c/build.txt`, `build-final.txt`, `build-test-final.txt`, `native-guards.txt`, `guards-smoke-20261017/`. Device preflight captures stay under `D:/kyEQ-build/phase7c/preflight/`; they are not proof that a later takeover is safe.

## Changed implementation files

- `usbprobe/build.gradle.kts`: version only; no dependency/toolchain change.
- `usbprobe/src/main/cpp/usb_probe.cpp`, `NativeUsb.kt`: separate read-only ownership snapshot and narrow guarded claim/release/reprobe/GET_INTERFACE methods.
- `OwnershipPolicy.kt`, `OwnershipPolicyTest.kt`: reject unexpected ownership/HID changes and incomplete recovery.
- `PhysicalUsbOwnershipTest.kt`: explicit one-shot hardware test with private journals and host gates.
- `NativeProbeTest.kt`: invalid-fd and forbidden-interface/action checks.
- `ProbeController.kt`, `ProbeActivity.kt`: block a parallel Phase 7A read probe while the ownership worker is active; describe the two test modes accurately.
- `tools/Watch-UsbOwnership.ps1`, `Advance-UsbOwnership.ps1`: independent HAL monitoring, heartbeat, abort and individually checked gates; logs on D. No system-file writes.

**Remaining blocker:** functional recovery without physical reconnect failed. Software USB playback progression remains measured, but cannot substitute for that requirement. [Phase 7D](PHASE7D_CLOCK_COEXISTENCE.md) stopped at Gate 0; no further ownership/coexistence or clock-switch test proceeded. Concurrent iBasso controls, valid ISO streaming and PCM rate switching remain unverified.
