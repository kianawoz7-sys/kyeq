# Phase 7E — prepared clock-only experiment

17 October 2026, Asia/Jakarta. **PREPARED, NOT EXECUTED. Explicit approval is still required before any phone/DAC action.**

Read alongside [7A research](PHASE7A_DIRECT_USB_FEASIBILITY.md), [7A device descriptors](PHASE7A_DEVICE_PROBE_20261017.md), [7B safety](PHASE7B_USB_COEXISTENCE_SAFETY.md), [7C physical evidence](PHASE7C_PHYSICAL_OWNERSHIP.md) and [7D gates](PHASE7D_CLOCK_COEXISTENCE.md). Those reports and their evidence have not been rewritten. The new user decision allows experimental progress with a documented physical-reconnect workaround; it does **not** turn the failed no-replug gate into a pass.

## Independent acceptance results

| Result | Preserved evidence / current status |
|---|---|
| Rootless ownership and clock reads | 7C succeeded once: AC0/AS1 acquired, clock5 CUR=48000, VALID=true; RANGE includes 44100; released/rebound |
| Research PASS | **NOT RUN**: requires this trial's SET_CUR=44100 success, matching GET_CUR and VALID=true |
| Streaming PASS | **NOT RUN**: requires actual stable PCM/feedback, audible playback and DAC reporting 44.1; no streaming code added |
| Lifecycle PASS | **7C/7D FAIL_REPLUG_REQUIRED**. Next trial starts NOT_VERIFIED; kernel rebind alone cannot pass it |
| iBasso coexistence | User's UAPP observation preserved; concurrent controls during kyEQ ownership still NOT_VERIFIED |
| Bit-perfect | **NOT VERIFIED**; neither clock readback nor DAC display establishes sample integrity |

Normal AndroidOutputEngine remains production default. No main player, library, UI, System EQ, DSP, preferred-mixer API or dependency was changed. Everything new is in the standalone probe/test harness and host tooling, on branch `phase7a-direct-usb-probe`. No upstream driver/decoder code is embedded.

## 7C restoration analysis: evidence versus hypotheses

The captured run is `device-20261017-01`, raw logs `D:/kyEQ-build/phase7c/device-20261017-01/`. These facts are directly observed:

- Raw release AS1 then AC0 returned success. Both were unbound before one CONNECT through AC0; afterward both read `snd-usb-audio`. Probe fd closed and worker exited. HID2 stayed unbound throughout that trial; iBasso controls were not exercised concurrently.
- `usb-before.txt` and `usb-after.txt` retain `num_connects=1`, `/dev/bus/usb/002/002`, connection timestamp `1792218510848`, and UsbAlsaManager's card1/device0 record. AudioPolicy retains USB output port4469, address `card=1;device=0`. These are snapshots, not a complete uevent trace. `cards_parser=0` is not proof of missing ALSA hardware.
- AudioFlinger later showed frames increasing on USB output21 and MediaSession position advancing. Audioserver984 and MediaTek HAL948 did not restart; no new crash-buffer entries were captured. This establishes software activity, not sound delivery.
- AudioFlinger history created normal Android kyEQ track4296 at **14:14:25.736**, while AC0/AS1 were held. Thus the first trial did not maintain playback-client quiescence throughout ownership. This is a possible contributor, not a proven cause.
- The user subsequently reported **“Berfungsi setelah cabut-pasang DAC”**. Combined functional recovery without reconnect failed. The answer does not identify whether audio, controls, or both were impaired before reconnect.

**Leading hypothesis:** kernel driver rebinding was completed, but Android's audio endpoint/client recovery was incomplete. Unbinding the audio function can invalidate ALSA PCM/card resources while Android retains the physical USB device and its cached card/route/client state. A kernel CONNECT does not itself prove that UsbAlsaManager, AudioPolicy and the vendor HAL closed obsolete handles, rediscovered usable PCM endpoints and rebuilt the route. A new Android client starting during ownership may compound that state mismatch.

This interpretation is consistent with the reference implementation: [AOSP Android14 UsbAlsaManager](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-14.0.0_r1/services/usb/java/com/android/server/usb/UsbAlsaManager.java) associates card discovery/selection with USB add/remove, and [UsbAlsaDevice](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-14.0.0_r1/services/usb/java/com/android/server/usb/UsbAlsaDevice.java) forwards connected state to AudioService. The [Android 5.10 reference USB audio disconnect callback](https://android.googlesource.com/kernel/common/+/refs/heads/android12-5.10/sound/usb/card.c) disconnects ALSA resources. These sources are reference behavior, **not this phone's exact vendor source**. Research copies/hashes stay on D.

Competing explanations remain possible: incomplete ALSA reprobe/card identity, a stale vendor PCM handle, the companion app's own USB/control handle, or DAC/vendor state that only replug clears. There is no post-rebind ALSA-fd trace or isolated pre-replug audio/UAC symptom to select conclusively among them. Do not assert that card numbering changed, that HID was stolen, or that a HAL crash happened in 7C. A later clock write cannot explain a previous failure where no clock was written.

The likely missing *functional* step is refreshing/reopening Android's usable audio endpoints and client route, beyond binding names. This preparation does not invent a privileged refresh API, synthesize USB removal, toggle mixer preferences, kill audioserver, reset the DAC or write sysfs. The next trial reuses the measured release/rebind procedure, improves isolation, records recovery honestly and accepts manual reconnect if necessary.

## Smallest experiment and exact wire scope

Standalone probe **0.7.2-clock-probe / code3**, package `dev.kyeq.usbprobe`. The old 7C test and its one-shot marker are preserved. New entry point: `PhysicalUsbClockTest#oneApprovedClockOnlyTrial`, skipped by default before USB enumeration/open. No clock control was added to the normal probe UI.

Only the exact Infinix/API34, DC07 VID:PID `2fc6:f0b7`, configuration1, AC0→clock5 and known PCM16 topology are accepted. Require existing user USB permission. AC0/AS1 must initially be `snd-usb-audio`; another userspace audio owner is refused. Claims remain one conditional `DISCONNECT_CLAIM_IF_DRIVER=snd-usb-audio` each. HID2 is never claimed, released or sent a control transfer.

Open and verify iBasso UAC **before** starting the trial. This trial requires HID2 already reporting `usbfs` and checks its binding remains unchanged. That label alone cannot identify the owning app; the manual controls check is still required. If opening UAC also changes an audio-interface owner, abort rather than stealing it. Do not open/reopen UAPP's USB connection.

Keep AS1 at alternate0 throughout. The test only reads GET_INTERFACE; there is no SET_INTERFACE, PCM, valid ISO URB, stream feedback read, SET_CONFIGURATION or RESET in this path.

The [USB-IF UAC2 specification](https://www.usb.org/sites/default/files/Audio2_with_Errata_and_ECN_through_Sep_14_2026.pdf), sections5.2.2/5.2.3.3/5.2.5.1, defines these clock controls:

| Operation | bmRequestType | bRequest | wValue | wIndex | Length / data |
|---|---|---|---|---|---|
| GET_CUR frequency | `A1` | `01` | `0100` | `0500` | 4 bytes |
| GET_RANGE frequency | `A1` | `02` | `0100` | `0500` | bounded count then range data |
| GET_CUR validity | `A1` | `01` | `0200` | `0500` | 1 byte, must be1 |
| SET_CUR target | `21` | `01` | `0100` | `0500` | `44 AC 00 00` =44100 little-endian |
| SET_CUR restore | `21` | `01` | `0100` | `0500` | `80 BB 00 00` =48000 little-endian |

The native write method hardcodes AC0, clock5, selector1 and four bytes; only44100/48000 are accepted. Timeout400ms per control transfer. No arbitrary HID/vendor payload entry point was introduced.

Original CUR/RANGE/VALID is saved in a synced, atomically replaced app-private journal **before** enabling a target write. Require original exactly48000, valid=true, frequency RW, validity readable, advertised support for both rates. Do not first force the DAC to48000 if baseline differs. Recheck CUR/VALID immediately before SET, after the manual hold.

For each write, record its attempt before invoking JNI, wait100ms, then GET_CUR and VALID once. Success requires write result4/errno0, exact requested rate and valid=true. No SET retries or automatic polling loops. A short/rejected write can still have affected hardware; keep its raw result/readback, mark Research FAIL and separately request one compensating restoration. A safety abort/exception never triggers a blind clock write.

Stages, each advanced separately by a fresh host gate:

`PREPARED → CONTROL_OWNED → BOTH_OWNED → CLOCK_READY → CLOCK_SWITCHED → CLOCK_RESTORED → RELEASED → RESTORED → COMPLETE`

At CLOCK_READY, perform the ownership-only iBasso volume/filter check before authorizing the frequency change. If controls fail, abort without SET. CLOCK_SWITCHED records a completed target attempt even if its readback failed; the only permitted follow-up write is restore48000, not a second44100 attempt. Restoration must verify48000/valid=true before the normal release/rebind sequence.

Release AS1 then AC0, verify both unbound, CONNECT AC0 exactly once, verify both kernel bindings and unchanged HID. Observe HAL/audioserver at least5seconds before finish, then continue the host's5second window after fd closure. Binding restoration remains a diagnostic boolean, never Lifecycle PASS.

## Risks, abort and recovery

- Detaching AC0 can disconnect the complete ALSA audio function and invalidate platform clients. A conditional claim may have side effects even when it ultimately fails. Failed claims/takeovers/reconnects are **not retried**.
- Watcher checks exact baseline HAL/audioserver PIDs, device-worker survival and, for this experiment, Android USB output standby. A new active USB output, unreadable dump, lost heartbeat, changed ownership/HID, disconnect or crash aborts. The gate tool checks quiescence again before commands. This is sampled observation, not an atomic lock preventing another app/system sound from starting; keep all playback stopped.
- Clock writes may be accepted without a stable clock or may time out after applying. Those outcomes do not pass research. A single read after100ms deliberately avoids hiding unstable behavior with retries; later analysis can distinguish a settling-time limitation.
- On safety abort: no further SET or kernel CONNECT; release only known owned interfaces once, close the fd and preserve the journal. If the original clock was not verified restored, mark `clockMayRemainChanged=true`. Partial/uncertain ownership and cleanup failures require manual review/replug, not another automated attempt.
- JNI control timeout does not bound every kernel claim/reconnect/close ioctl. A host monitor cannot cancel a blocked kernel call. The operator must be present with unplug/replug recovery available. Never reset the full USB device.
- Hardware volume/filter functionality is only proven by actual iBasso app operation. Keeping HID2 untouched is necessary, not sufficient. Capture audio and controls separately before any recovery replug.
- If reconnect is needed, record Lifecycle **FAIL_REPLUG_REQUIRED**, then physically reconnect once and verify both functions. This permitted experimental workaround does not erase the failure. If reconnection fails, stop for manual recovery. Do not change system files or retry takeovers.

## Manual test procedure — execute only AFTER explicit approval

This is an attended laptop/ADB test, not a self-starting APK button. Do not paste these commands into an unattended automation. Both APKs are needed; the main kyEQ player is not replaced.

1. Obtain explicit approval for **one AC0/AS1 takeover and clock-only48000→44100→48000 trial, with possible manual DAC reconnect**. Record approval with the trial evidence. No approval has been received for execution at preparation time.
2. Connect a stable DC07. Verify audible normal Android USB playback and iBasso volume/filter controls now, using reconnect if needed for this baseline; record that separately from the historical failed gate. Stop all playback, release UAPP USB, leave iBasso open, wait for Android USB outputs to enter standby. Note initial volume/filter and restore those settings after the control check. If the baseline fails, stop.
3. Record a new exact ADB serial and the current `audioserver` / `android.hardware.audio.service.mediatek` PIDs. Save `dumpsys usb`, `dumpsys media.audio_policy`, `dumpsys media.audio_flinger`, `dumpsys media_session`, `ps -A -o PID,NAME` and `logcat -b crash -d` before and after to `D:/kyEQ-build/phase7e/<runId>/`. Read `/proc/asound/cards` and `/proc/asound/pcm` only if already permitted; permission denial is evidence, never a reason for root/chmod. The journal captures bindings directly. Do not reuse PID948/984 from7C.
4. After approval, install/update the **probe and test APK only**, preserving app data/old markers. Grant the probe's normal USB permission if Android asks; do not press the read-probe button concurrently. Never clear app data or delete the7C/7E one-shot markers to retry.

Example attended commands, replacing `SERIAL`, `AUDIO_PID`, `HAL_PID` with freshly observed values. Run ID below must not already exist:

```powershell
$adbClock = 'D:\Backup Android Studio\Android-SDK\Sdk\platform-tools\adb.exe'
$serialClock = 'SERIAL'
$runClock = 'clock-20261017-01'
& $adbClock -s $serialClock install -r 'D:\kyEQ-build\output\kyEQ-0.7.2-usb-clock-probe.apk'
& $adbClock -s $serialClock install -r 'D:\kyEQ-build\output\kyEQ-0.7.2-usb-clock-probe-androidTest.apk'
```

In terminal A start the watcher before instrumentation (stop and inspect any error):

```powershell
.\tools\Watch-UsbOwnership.ps1 -Experiment Clock -Serial SERIAL -RunId clock-20261017-01 -AudioServerPid AUDIO_PID -HalPid HAL_PID
```

After a fresh healthy `D:/kyEQ-build/phase7e/clock-20261017-01/monitor.json` exists, terminal B starts ONLY the clock test:

```powershell
& $adbClock -s $serialClock shell am instrument -w -r `
  -e class 'dev.kyeq.usbprobe.PhysicalUsbClockTest#oneApprovedClockOnlyTrial' `
  -e physicalClock PHASE7E_CLOCK_ONLY_AND_REPLUG_RISK_APPROVED `
  -e uappReleased yes -e baselineAudioAndUac manually-confirmed `
  -e runId $runClock -e audioserverBefore AUDIO_PID -e halBefore HAL_PID `
  dev.kyeq.usbprobe.test/androidx.test.runner.AndroidJUnitRunner
```

In terminal C issue **one command at a time**, reading the journal/monitor after each. Never loop through the commands. Gate waits are90seconds; heartbeat loss8seconds aborts.

```powershell
.\tools\Advance-UsbOwnership.ps1 -Experiment Clock -Serial SERIAL -RunId clock-20261017-01 -Command claim_control
```

Then use the same command with `claim_stream`, then `read_clock`. At CLOCK_READY inspect saved48000/VALID/RANGE, check iBasso hardware volume and filter controls while owned, record the manual result and return settings. If the controls fail, use `-Command abort`; no clock write.

If approved and all checks remain healthy: send `switch_clock` once. Inspect target SET result, CUR and VALID in CLOCK_SWITCHED. Send `restore_clock` once even for a completed but unsuccessful target result, provided ownership/device/HAL remain healthy. If a safety abort occurred, do not send it. After verified CLOCK_RESTORED send `release`, inspect both unbound, send `restore` once, inspect both kernel drivers. After at least5seconds in RESTORED send `finish`. Wait for connection closure and the watcher's final5seconds. No automatic retry or device reset.

Finally, **before any reconnect**, separately test and record:

- Audible ordinary Android USB playback, then stop it.
- iBasso hardware volume and digital-filter changes, returning the initial settings.
- DAC connection continuity and HAL/audioserver stability/new crash entries.

Record `PASS`, `FAIL` or `NOT_TESTED` for each manual item. Only both functions recovered without reconnect can earn Lifecycle PASS. If either fails, log the failure first, reconnect physically as the experimental workaround and retest. The raw instrument journal is not retroactively edited into a functional pass; put manual outcomes in a separate host record.

## Conditional later PCM16 design — no implementation or approval yet

Only after clock Research PASS is reviewed, propose a **separate** attended streaming trial and obtain separate approval. It must not start as a clock-test follow-up command or run in the same initial trial.

Keep the standalone package and ownership monitor. Predecode a rights-cleared, short44.1kHz/16-bit stereo FLAC fixture into a bounded PCM16LE buffer using an audited decoder; retain source/decoded reference hashes and exact frame count. Decoder choice/license and byte packing must be reviewed before implementation. No Media3/player rewrite, DSP, software gain, resampling, crossfade or normalization. Set a safe hardware listening level beforehand; fixture amplitude is known in the reference audio, not adjusted by the stream path.

After fresh approved ownership and verified44100 clock, select **AS1 alternate1 only**, submit feedback IN`0x81` and data OUT`0x01` with a small bounded ISO ring for at most5seconds. The captured device is high-speed: OUT interval1=125µs and feedback interval4=1ms. PCM16 stereo uses4bytes per audio frame; nominal44100Hz means5.5125frames/125µs, typically20/24-byte data packets, **not a fixed rounded rate**. Validate the USB high-speed feedback encoding/units against the specification and captures before implementing the scheduler; use fractional accumulation driven by valid feedback, packet capacity limits and explicit stale/out-of-range feedback aborts. Do not assume support merely because7A reached ioctl validation with an invalid URB.

Log submitted/reaped URBs, every packet status/actual length, feedback samples and derived rate, queue depth, underruns, clock validity and actual transported frames. No unbounded retry, silence substitution or hidden error recovery to manufacture a pass. Stop/cancel/drain requests safely, return AS1 to alternate0, verify original clock restoration, then release/rebind/close with the same manual recovery reporting. Cancellation/URB buffer lifetime and JNI ownership require review/tests before a valid URB reaches hardware.

Streaming PASS needs successful transport, stable feedback, audible reference audio and DAC44.1. Lifecycle may still fail independently. Bit-perfect requires independently validated sample identity across the full path; fixture hashes on the sending side do not establish receiver integrity.

## Files, validation and artifacts

- `ClockSwitchTrial.kt` / tests: guarded baseline, one target and one restore; separate readback verdicts, including ambiguous errors.
- `NativeUsb.kt`, `usb_probe.cpp`: one narrow clock5 write method; no general control-OUT API, HID or stream implementation.
- `PhysicalUsbClockTest.kt`: new explicitly armed hardware-only harness, original clock journal, host gates, one-shot latch and safe cleanup. Existing7C test remains unchanged.
- `Watch-UsbOwnership.ps1`, `Advance-UsbOwnership.ps1`, `UsbClockSafety.ps1`: explicit Clock mode, independent PID/standby monitoring and separate write/restore gates; original Ownership mode remains available.
- `Test-UsbClockSafety.ps1`: offline dump/parser checks. `usbprobe/build.gradle.kts`: standalone probe version only; no dependency changes. README links this new phase.

Validation: **25 JVM tests PASS**; **5 invalid-fd/JNI/lifecycle emulator tests PASS**, **2 physical tests skipped by their default approval guards**; **8 offline PowerShell safety cases PASS**, plus active-output detection on three saved7C dumps; PowerShell syntax PASS. Both probe APKs build; lint **0errors /8 existing warnings**. Emulator was shut down after testing. No Infinix command, phone install, physical USB open, takeover, clock request or PCM was executed in this phase. Protected main-app source and historical7A–7D report/evidence hashes are checked separately.

APK: `D:/kyEQ-build/output/kyEQ-0.7.2-usb-clock-probe.apk`  
SHA256: `8D1AA7CBB6C3D31AA09D987F381AEF87A9C3118348DCEF030CD14BA00C437049`

Test APK: `D:/kyEQ-build/output/kyEQ-0.7.2-usb-clock-probe-androidTest.apk`  
SHA256: `4425E1F90AD702B67C00A81089A97537E7D1BDD7038523F58E158DF5421CFAD0`

Build/JNI/research logs: `D:/kyEQ-build/phase7e/`. [Preparation evidence](evidence/phase7e-preparation/preparation.json). **Stop here pending explicit execution approval.**
