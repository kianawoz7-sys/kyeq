# Phase 7B — DC07 Pro coexistence and ownership safety review

17 October 2026. **Review complete; physical takeover and PCM streaming have not been implemented or executed.** The next candidate is an isolated ownership/readback/release/recovery experiment, subject to review. It must pass before any PCM experiment. Normal AndroidOutputEngine remains the default; player, library, System EQ and the Phase 7A APK are unchanged.

Subsequent user-authorized work: [Phase 7C measured ownership/clock/rebind result](PHASE7C_PHYSICAL_OWNERSHIP.md). This review's original untested-status statements describe Phase 7B, not that later run. Streaming and concurrent iBasso control remain unproven.

Follow-up verdict: [Phase 7D Gate 0 FAIL](PHASE7D_CLOCK_COEXISTENCE.md). The user needed DAC unplug/replug for functionality to return after 7C. Kernel binding restoration alone did not meet this review's functional recovery requirement; no new coexistence or clock-switch trial proceeded.

## Observation and evidence boundary

The user reports UAPP playing 44.1 kHz in its bit-perfect mode while iBasso UAC remained usable: hardware volume and digital filters could be changed without audible interruptions or USB disconnection. Accept this as **observed coexistence on the target**, not an interface trace or independent sample-integrity measurement. No UAPP implementation, claimed-interface set or control protocol has been established.

Our separate [Phase 7A capture](PHASE7A_DEVICE_PROBE_20261017.md) measured Infinix X6739 / Android 14, DC07 Pro VID:PID `2fc6:f0b7`, configuration 1. It was not captured during the user's UAPP coexistence test. Audio interfaces 0/1 were `snd-usb-audio`; HID interface 2 was `usbfs`. That driver name does not identify the owning app or fd. USB permission to open the device is also distinct from exclusive interface ownership.

## Which interfaces kyEQ needs

| Interface | Measured role | Proposed direct-mode access |
|---|---|---|
| **0 — AudioControl** | Clock source **5**; terminals 1/4 reference it; no data endpoints | Own for standard UAC2 clock reads/configuration. Keep ownership for the eventual direct session, initially, to prevent kernel reattachment from competing over audio configuration. This lifetime is a design choice, not a claim about UAPP |
| **1 — AudioStreaming** | Alternate 0 idle; alternates 1/2/3 stereo PCM16/24/32; alternate 4 not classified as PCM | **Exclusive** ownership for PCM and feedback. Initial future PCM candidate: alt 1, OUT `0x01`, feedback IN `0x81` |
| **2 — HID** | Interrupt IN `0x86`, OUT `0x05`; separate from audio IAD, which covers 0/1 | **Never claim, detach, release, reset, select an alternate, or send HID/control/data requests to it**. Observe driver identity only when needed |

Both streaming endpoints belong to interface 1; a second interface claim is not needed for feedback. Exclusive audio ownership does not require exclusive ownership of the whole composite USB device. Releasing interface 0 while keeping 1 is not accepted as a coexistence workaround until kernel rebind effects are proven safe.

### Does clock configuration require interface 0?

**Yes for the proposed standard UAC2-over-usbfs path: kyEQ needs ownership of interface 0 in addition to interface 1.** Clock requests use device endpoint 0 with interface recipient 0 and entity 5: `wIndex=0x0500`. Sampling-frequency selector is `wValue=0x0100`; validity is `0x0200`. Endpoint 0 is the shared control pipe, not a separate HID or PCM endpoint. UAC2 defines addressing; Linux defines claims. See [USB-IF UAC2, sections 3.16.1, 5.2.2 and 5.2.5.1](https://www.usb.org/sites/default/files/Audio2_with_Errata_and_ECN_through_Sep_14_2026.pdf).

The [Linux usbfs implementation](https://github.com/torvalds/linux/blob/v4.19/drivers/usb/core/devio.c) checks interface-recipient ownership and can implicitly claim an unbound interface. An interface already held by another driver causes EBUSY. Our three clock reads returned exactly that error. Explicit ownership is preferable to an accidental implicit claim. Claiming 1 alone does not authorize class requests to 0. Vendor-recipient requests are not an alternative clock protocol to invent or exploit.

This does **not** prove that UAPP claims 0, holds it throughout playback, or uses the same clock setup. It also does not mean USB itself requires a device-wide lock.

## Preserving iBasso UAC

The working hypothesis is that iBasso's controls use the separate HID/vendor path, allowing an audio owner on 0/1 and a control owner on 2. The measured AudioControl block contains only a header, clock source and input/output terminals; **no standard UAC Feature Unit** is advertised there. These are clues, not a decoded iBasso protocol. Official [iBasso downloads](https://ibasso.com/dc07pro/) and the developer's [UAC app listing](https://play.google.com/store/apps/details?id=com.ibasso.volume) do not document interface ownership or a sharing protocol.

Architecture requirement: one kyEQ owner for audio 0/1; iBasso UAC keeps its existing access. Never close another app's fd, force-stop it, steal a `usbfs` interface or reset/reconfigure the device. Multiple authorized device connections are possible; claims remain exclusive per interface/connection. Separate interfaces do not guarantee firmware-level independence: a vendor control can still affect shared device state. Leave vendor controls entirely to iBasso.

No iBasso hardware-volume, gain or digital-filter implementation belongs in kyEQ now. Do not mirror or overwrite those settings on attach/release. Do not use Android/software volume as a substitute for preserving hardware controls.

If iBasso needs interface 0 concurrently, the proposed exclusive control ownership could conflict. Report that as an unresolved compatibility blocker; do not assume HID isolation solves it or respond by taking interface 2. Preserving the observed functionality is an acceptance requirement, not yet a kyEQ validation result.

## Kernel ownership and recovery findings

The [Android 14 JNI source](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-14.0.0_r1/core/jni/android_hardware_UsbDeviceConnection.cpp) shows that `claimInterface(force=true)` retries after a kernel-disconnect attempt on EBUSY. `releaseInterface()` attempts driver reconnect after successful release, but its boolean reports the release result, ignoring reconnect failure. [AOSP libusbhost](https://github.com/aosp-mirror/platform_system_core/blob/android-14.0.0_r1/libusbhost/usbhost.c) maps these to usbfs ioctls. Closing a connection is not proof that the original audio driver/route was restored.

For a future ownership helper, prefer driver-conditional `USBDEVFS_DISCONNECT_CLAIM` with an exact expected `snd-usb-audio` match, if supported. Reject any other owner, particularly `usbfs`, and do not silently fall back to unconditional force-detach. Recheck after every action. The kernel may detach and then fail to claim: a failed call is not necessarily side-effect-free. Record attempted detaches as well as successful claims. No such helper or libusb dependency was added here.

There is an important function-level boundary: the representative [ALSA USB driver](https://github.com/torvalds/linux/blob/v4.19/sound/usb/card.c) builds streaming interfaces from AudioControl and can disconnect the sound card when that control binding is removed. An AudioStreaming placeholder binding can remain. Detaching only 0 and immediately reconnecting it while 1 remains bound can therefore rebuild an incomplete card. The [USB core](https://github.com/torvalds/linux/blob/v4.19/drivers/usb/core/driver.c) can also select alternate 0 during unbind. A no-PCM experiment still changes driver/device state.

The target's exact vendor kernel source has not been matched to these upstream sources. They explain plausible mechanisms, not a tested Infinix detach/rebind order. Do not treat the ioctl capability mask or invalid-URB EINVAL as takeover/streaming approval.

The pinned decent-player implementation force-claims control and streaming, but tracks only the streaming interface for explicit release in `closeDevice()`, then closes the connection. It also contains a whole-device reset path. That lifecycle is **not suitable to adopt unchanged** for our recovery/coexistence requirement. See the [existing upstream/license/Media3 audit](PHASE7A_DIRECT_USB_FEASIBILITY.md) and [pinned device manager](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/libs/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbAudioDevice.kt).

## Safety decision before physical takeover

**HOLD physical takeover in this phase. NO-GO for PCM until the ownership/recovery gate passes.** A later reviewed, instrumented ownership-only trial is reasonable; this review does not establish safe takeover on the firmware.

The [previous MediaTek HAL failure](PHASE6_DEVICE_TEST_20261012.md) was a SIGSEGV in mixer teardown/standby, with an audioserver restart. The new path avoids the failing preferred-mixer API, but kernel audio removal/rebind can still exercise vendor cleanup. Idle playback reduces activity; it does not prove the teardown safe.

| Hazard | Required treatment before a later test |
|---|---|
| UAPP still owns audio even after Pause | User explicitly releases its USB audio connection; verify 0/1 ownership. Never run UAPP and kyEQ streaming concurrently; `usbfs` on either audio interface means stop |
| HAL/card teardown or rebind failure | Record audio-process identity/start time and crash window across the entire trial and recovery; stop at first restart, disappearance or error |
| HID or shared device settings disturbed | Allowlist audio interfaces 0/1 only; no RESET, SET_CONFIGURATION, HID requests or vendor writes; compare iBasso UAC behavior before/during/after |
| Partial claim, cancellation, process death | Maintain an action/ownership ledger; release only this fd's claims. Finally/close alone cannot guarantee driver recovery; physical replug remains the failure recovery |
| Driver reconnect races or incomplete card | Free both audio interfaces before deliberate AudioControl reprobe; verify the resulting drivers and usable Android USB route rather than trusting a release boolean |
| A native ownership ioctl blocks | Use an off-UI worker plus independent observation/deadline. A timeout cannot guarantee cancellation of a kernel ioctl; stop further work and use manual recovery if needed |

No repeated detach/reset/rebind retry loop is acceptable as recovery. Do not unload kernel modules, write privileged sysfs binding controls, elevate to root or restart the vendor HAL as part of the app.

## Proposed staged test — not executed

### 1. Optional passive coexistence evidence

If the user elects to repeat UAPP + iBasso UAC, only observe existing USB permission/inventory and driver symlinks through readable ADB/system data. Record app versions, DAC firmware if shown, user settings actions and any discontinuity. Do not infer an app owner from `usbfs` alone. If ownership data is inaccessible, keep it unknown.

Do not run the existing Phase 7A **Request USB access & probe** as a passive monitor during UAPP playback: its class reads can implicitly claim an otherwise unbound AudioControl interface. Do not request clocks, change alternates or test claims during this observation. This stage cannot prove a proprietary control protocol or bit-perfect output.

### 2. Ownership/readback/release/recovery, zero PCM

1. Prepare physical unplug/replug recovery. Release UAPP's audio USB connection and stop normal USB playback; keep iBasso UAC available. Verify no active USB audio client where observable; if quiescence is uncertain, do not start. No automatic force-stop of other apps.
2. Re-enumerate the actual device/configuration/descriptors. Record 0/1/2 drivers, HAL/audioserver identity, Android audio-policy registration and crash-log time boundary. Require fresh ordinary app USB permission. Log to D on the host; retain on-phone action state for an interrupted trial.
3. One dedicated fd/owner, allowlist `{0,1}`. Candidate order for review: acquire AudioControl 0, then AudioStreaming 1, using the expected-driver conditional operation. This is not atomic across both interfaces and is not asserted to be the safest OEM order. Inspect driver/process state at each step; no fallback that detaches another userspace owner. If a partial action fails, enter recovery rather than continuing exploration.
4. Read clock source 5 CUR/RANGE/VALID only after control ownership is established. Verify AudioStreaming remains at zero bandwidth. No SET_CUR, no nonzero alternate, no feedback/data URBs, no audio payload and no hardware-control writes. Kernel unbind/reprobe may change alternates or clock state internally; record that limitation instead of calling takeover read-only.
5. User checks that iBasso UAC still opens and applies hardware volume/filter changes while kyEQ holds audio ownership without streaming. kyEQ must issue no command to interface 2 or imitate the controls. Stop if UAC loses access, stalls or the USB device re-enumerates. This is a control-access check, not an audible-continuity pass.
6. Recovery design: release owned AS 1 and AC 0 claims using explicit native RELEASEINTERFACE operations without the Java per-release reconnect side effect; only then request kernel reprobe through AC 0. Keep separate return/error records for release and reconnect. Check that **both** original `snd-usb-audio` bindings and a usable Android audio route return; do not blindly reconnect the AS placeholder first. This candidate sequence requires device validation, including partial-failure cases. If unexpected ownership or incomplete restoration occurs, close the probe fd and require replug instead of detaching additional interfaces ad hoc.
7. Observe a bounded post-cleanup window (at least five seconds), including HAL/audioserver identity and new crash entries. Verify zero probe USB fds. User confirms iBasso UAC control access and ordinary Android USB playback after deliberate resumption. Route inventory alone is insufficient. Do not automatically resume music or leak it to the speaker.

Any error stops the trial, preserves evidence and prevents PCM. Replug can recover the device, but **a trial needing replug is a recovery-gate failure**, not a clean pass. A change in numeric Android device/card ID alone is not a failure if the same DAC is freshly identified and the full functional checks pass.

### 3. Required gate before a PCM proposal

Pass requires: exclusive successful 0/1 ownership; clock 5 readback advertising 44100 with valid clock state; no HID action; iBasso UAC controls functional during ownership; every acquired/attempted resource accounted for; original audio driver/functional route restored without replug; zero leaked probe fds; unchanged audio processes and no new crash across acquisition through recovery. Report all results, including manual checks and unknowns.

Only after that passes may a separate short PCM16 experiment be proposed. Its additional coexistence test must verify iBasso volume/filter changes **during kyEQ streaming** with no audible interruption, transfer error, device disconnect or unrelated interface action. Do not introduce UAPP as a second simultaneous audio owner. Successful UAPP coexistence or a successful no-audio trial is not a substitute for that future kyEQ result.

## Changes and validation

This phase changes documentation only: this report, milestone/index links in README and the Phase 7A report links. No source, dependency, manifest, audio architecture, APK or hardware-volume feature changed. No ADB/device operation, ownership/recovery test or PCM playback was performed in Phase 7B. Prior measured results are cited with their original scope.

Rechecked the saved 343-byte descriptor: AudioControl class-specific subtypes are header `0x01`, clock source `0x0a`, input terminal `0x02`, output terminal `0x03`; no Feature Unit. Checked report links, evidence consistency, protected-source diff and whitespace. Unit tests/build/lint were not rerun for documentation-only changes; existing validation remains historical, not a new physical recovery pass.

**Stop after this feasibility and safety review.** The review supersedes any assumption that direct audio needs to exclude the iBasso control app; it does not authorize physical takeover or streaming.
