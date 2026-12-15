# Phase 7A — rootless direct USB feasibility

Updated 17 October 2026. **The isolated probe has now run on Infinix/DC07 with user-approved USB permission.** Descriptor/native ioctl access succeeded; clock reads returned EBUSY with `snd-usb-audio` bound. The connection closed without an audioserver restart. Valid rootless streaming and 44.1 kHz clock support remain unproven. See [actual device evidence and next experiment boundary](PHASE7A_DEVICE_PROBE_20261017.md). No interface takeover or streaming occurred.

Normal kyEQ playback, library and System EQ are unchanged. The failing Android preferred-mixer experiment is not called by this probe. No DSD, DoP, PEQ, AutoEQ or production UI work was added.

17 October follow-up: [Phase 7B coexistence and takeover safety review](PHASE7B_USB_COEXISTENCE_SAFETY.md) incorporates the user's UAPP + iBasso UAC observation. The proposed audio owner is limited to interfaces 0/1; HID 2 stays untouched. Kernel recovery must be proven before PCM. No physical takeover was added or performed.

Later on 17 October, the user authorized [one Phase 7C physical trial](PHASE7C_PHYSICAL_OWNERSHIP.md): rootless AC0/AS1 ownership, clock 5 GET_RANGE including 44100, release and kernel binding restoration succeeded without an audio-process restart. **Functional recovery failed: the user needed DAC unplug/replug**, so [Phase 7D stopped at Gate 0](PHASE7D_CLOCK_COEXISTENCE.md). Concurrent iBasso control and valid ISO/PCM streaming remain unverified. Earlier pending/EBUSY entries below retain their Phase 7A evidence scope.

## Decision

Rootless userspace USB is a technically credible route: Android can provide a USB-permission-authorized UsbDeviceConnection file descriptor to native code, which can use Linux usbfs isochronous ioctls. This is different from Java UsbRequest's documented bulk/interrupt transfers. Permission policy, interface ownership, host-controller behavior and firmware remain hardware-dependent. See [Android USB host permission/connection guide](https://developer.android.com/develop/connectivity/usb/host), [UsbRequest](https://developer.android.com/reference/android/hardware/usb/UsbRequest), and [Linux usbfs asynchronous I/O](https://cdn.kernel.org/doc/html/latest/driver-api/usb/usb.html).

Do not import decent-player's wrapper directly into kyEQ. First collect the DC07 descriptor/clock/usbfs report. If the results support a candidate, propose a bounded 44.1k/16-bit FLAC experiment with a dedicated USB owner and explicit approval. Do not implement that experiment now.

Direct USB would carry **kyEQ-owned decoded PCM** to the DAC. It does not obtain Spotify/YouTube Music PCM or replace their proven AudioEffect session path. A kernel-detached DAC cannot simultaneously remain a normal Android USB output for those apps; restoring kernel ownership is part of the later mode lifecycle.

## Upstream audited

Repository: [Ma145/decent-player](https://github.com/Ma145/decent-player). Pinned commit: **d039f9d6b1ec30901a5cd6edf72c29cde362a549**. Research checkout is `D:/kyEQ-build/phase7a/decent-player`; it is not included in the kyEQ build or redistributed in the probe.

### Native UAC2 driver

[Driver source](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/libs/decent-usb-audio-driver/src/main/jni/usb-audio-output.cpp) uses JNI and Linux `USBDEVFS_SUBMITURB`, nonblocking reap/discard, clock controls, integer packing and asynchronous feedback. Its header defines 80 URBs with eight microframes per URB; those scheduling assumptions must be checked against DC07 speed/interval/packet descriptors.

[Device management](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/libs/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbAudioDevice.kt) forcibly claims AudioControl and AudioStreaming interfaces and sets zero-bandwidth alternate settings. It selects the first clock source and a preferred high-bit-depth alternate, rather than fully resolving every terminal/selector topology. Its reset helper hardcodes interface numbers 0/1. These are compatibility risks, not verified DC07 behavior. Reset/force-claim is deliberately excluded from Phase 7A.

The upstream NativeAudioEngine combines libFLAC decoding and USB writes in one native thread. That avoids repeated Java/native buffer passage but creates another playback/timing owner. Do not add it beside kyEQ's player without defining a single owner for queue, seek, completion, position and errors.

### Media3 wrapper and SAF compatibility

[UsbAudioSink](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/libs/decent-usb-audio-wrapper-media3/src/main/kotlin/com/decent/usbaudio/media3/UsbAudioSink.kt) is more than a passive OutputEngine: it attaches a player listener, changes native decode lifecycle, suppresses loading through a LoadControl wrapper, handles seek/EOF/track transitions and uses a muted Android delegate. It also includes network/SFTP support and cache components that kyEQ does not need.

Its content-URI path resolver queries legacy `MediaStore.Audio.Media.DATA`; that is not a general solution for kyEQ's SAF document/tree URIs. A later experiment must open the approved content URI with ContentResolver, keep the ParcelFileDescriptor alive, and explicitly duplicate/close an owned native fd. Non-seekable provider fds need a separate decision. No conversion to a guessed filesystem path is acceptable.

### Decoder

[Decoder build guide](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/docs/libs/DECODER_FLAC_BUILD.md) describes libFLAC integer output and native-engine support. The actual driver CMake build **requires** the adjacent decoder's libFLAC sources; the source is absent from the audited checkout until setup clones xiph/flac. The setup script follows unpinned upstream HEAD, so pinning a source revision and checking its notices are required for reproducibility. The optional Jellyfin FFmpeg path is unnecessary for the first FLAC16 test and was not downloaded or embedded.

### Build/dependency comparison

| Area | kyEQ baseline | Audited upstream | Consequence |
|---|---|---|---|
| Media3 | 1.6.1 | 1.9.3 | Unstable AudioSink/extractor/LoadControl APIs require a deliberate port and regression test; do not mix/force versions blindly |
| AGP / Gradle | 8.9.2 / existing wrapper | 9.1.0 / 9.3.1 | Composite-build import is not a drop-in compatible toolchain |
| Compile SDK | 35 | 36 | SDK/config compatibility work required before integration |
| Java/Kotlin target | 17 | Driver/wrapper 21; decoder Java 11 | Avoid silently changing the production bytecode/toolchain |
| NDK | Probe uses existing 28.2.13676358 | 29.0.14206865 | Upstream native build has not been compiled with our NDK |
| Native codec | Existing platform playback decoder | Adjacent libFLAC source required by driver | Codec/source pin and attribution needed if adopted |
| Other runtime libraries | Current AndroidX stack | core-ktx 1.18.0; JSch 0.2.23; Media3 datasource/database | Offline app should not inherit unused network features/dependencies |

These values come from the pinned module build files, not proposed Maven coordinates. No decent library dependency was added to either APK.

### Maturity and hardware risks

The [upstream limitations](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/docs/libs/KNOWN_LIMITATIONS.md) identify singleton device ownership/replug caching, an implicit cross-thread state contract, missing native-engine liveness checks, queue overflow dropping old buffers, and no automated library test suite. A dropped PCM buffer is an audible continuity failure regardless of a bit-perfect label.

The author's README lists Cayin RU7 tests on Samsung S26 Ultra and iBasso DX340. Those are author-reported results for different hardware; they do not validate Infinix/DC07. Sample-rate display, source/output rate equality, kernel binding and numerical conversion arguments alone do not prove complete sample preservation. kyEQ retains `bitPerfectVerified=false`.

## License audit and adoption boundary

| Component | Evidence / license | Required boundary |
|---|---|---|
| Original driver/wrapper work | [MIT LICENSE](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/LICENSE), [NOTICE](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/NOTICE.md) | Preserve copyright/license for any actual imported source or binary |
| FLAC Java/JNI/parser files inherited from AndroidX | Apache 2.0 headers; [flac_parser.cc](https://github.com/Ma145/decent-player/blob/d039f9d6b1ec30901a5cd6edf72c29cde362a549/libs/decent-media3-decoder-flac/src/main/jni/flac_parser.cc) | Root MIT notice does not replace per-file Apache notices; retain applicable notices and mark changes |
| libFLAC codec library | [COPYING.Xiph](https://github.com/xiph/flac/blob/master/COPYING.Xiph), BSD-style | Pin actual downloaded revision; include binary/source notices. Do not assume the entire xiph repository or its command-line tools share this license |
| Felicity proof harness | AGPL-3.0 per upstream NOTICE | Do not copy/import its app implementation; audit any example patch before reuse |
| JSch 0.2.23 | [BSD-style license](https://github.com/mwiede/jsch/blob/jsch-0.2.23/LICENSE.txt) | Unnecessary for offline USB test; if adopted, audit exact transitives and attribution |
| Optional Jellyfin FFmpeg binary | Not embedded or audited here | LGPL/GPL obligations depend on the exact binary/configuration; not a substitute for this FLAC-only phase |
| Linux usbfs UAPI | [Kernel syscall/UAPI licensing rules](https://www.kernel.org/doc/html/latest/process/license-rules.html) | Probe uses NDK UAPI declarations; no kernel driver implementation is copied |

This is a source/dependency audit, not a statement that the entire repository is MIT. The standalone probe contains original kyEQ capability code, AndroidX dependencies and a small native ioctl helper. It includes **no decent-player, Felicity, libFLAC, FFmpeg or JSch source/binary**. No upstream library redistribution obligation is triggered by research-only checkout.

## Phase 7A probe behavior

Separate module/application: `:usbprobe` / **dev.kyeq.usbprobe**, launcher **kyEQ USB Probe**. It can be installed alongside kyEQ; it does not update, bind to, or start kyEQ's playback service. `:app` is unchanged, including normal output default, System EQ, sessions, metadata, queues, library and UI.

Probe steps:

1. Enumerate UsbManager devices. Auto-select only a unique product-name match for DC07, otherwise require explicit selection. Display actual VID/PID/path.
2. Request Android USB permission using a package-scoped PendingIntent and non-exported receiver. Verify actual `hasPermission` before open. Permission is not obtained through ADB/root.
3. Open UsbDeviceConnection. Read active configuration and raw descriptors. Parse interface/alternate tuples, UAC2 PCM formats, channels/subslot/bit resolution, ISO OUT/feedback endpoint attributes, intervals, packet sizes and SS companions.
4. Resolve AudioControl association and terminal/clock linkage. Read UAC2 Clock Source GET_CUR/CLOCK_VALID/GET_RANGE and selector GET_CUR, bounded to active configuration, 32 entities, 128 ranges and 400ms per request. Keep unknown/failed values as unknown, with errno. Multipliers are retained but not solved in this minimal probe.
5. In the actual app process, query usbfs capabilities, speed and current kernel-driver names. Submit a **deliberately invalid** no-buffer/no-packet ISO ioctl with an unsupported flag. Linux rejects it during validation before interface access or HCD submission. EINVAL at nonroot UID is evidence of reaching ioctl validation, **not a valid transfer or streaming proof**.
6. Close the connection in `finally`; cancellation/detach checks stop further reads. Serialize real results, raw descriptors and errors, then export JSON. No connection is retained for playback.

No `SET_CUR`, `SET_INTERFACE`, force-claim, driver disconnect/reset, AudioManager preferred-mixer API or PCM/audio packet is used. Native methods borrow the permission-authorized fd; they never close it independently. Class-interface IN reads can cause usbfs to claim an otherwise unbound control interface automatically; a bound kernel interface may return **EBUSY**. Closing the fd releases any such implicit claim. There is no force takeover and no fake frequency fallback. See [Linux devio.c](https://github.com/torvalds/linux/blob/v6.1/drivers/usb/core/devio.c).

`USBDEVFS_GET_CAPABILITIES` has no universal “ISO works” flag. Descriptor bandwidth calculations and invalid-ioctl results cannot verify scheduling, claim/detach policy or actual data delivery. A complete rootless transfer test is intentionally deferred until approval.

## What is known on the target

| Requirement | Phase 7A status |
|---|---|
| Android14 / DC07 identity | Infinix X6739 / API 34; iBasso DC07 Pro, 2fc6:f0b7 |
| UsbManager VID/PID, actual descriptor topology | Read successfully; stereo PCM16/24/32 alternates; 343 descriptor bytes |
| USB permission / open on firmware | User-approved permission; connection opened and closed successfully |
| App UID / native ioctl policy | UID 10335; capabilities/speed/driver queries succeed; invalid ISO request reaches EINVAL validation only |
| Clock ranges/current/validity | Unknown: clock 5 reads return EBUSY with snd-usb-audio bound; no force claim |
| ISO OUT/feedback topology and bandwidth | High-speed async OUT 0x01, feedback 0x81; PCM16 descriptor capacity adequate for 44.1k; no actual transfer |
| Kernel interface takeover and restoration | Not attempted |
| Rootless valid isochronous streaming | **Not proven** |
| Bit-perfect delivery | **Not verified** |

The prior MediaTek HAL crash remains a risk when a later direct mode detaches/rebinds a DAC used by Android. Bypassing the mixer for PCM does not guarantee that takeover/restoration avoids vendor teardown bugs. This probe deliberately avoids that boundary.

## Proposed 44.1k/16-bit experiment — approval required

Only propose execution after the actual report identifies a UAC2 PCM OUT candidate, permitted app fd/usbfs operations, a usable 44100 clock path and adequate endpoint capacity. Missing clock ranges due to EBUSY means an additional controlled ownership/readback check is needed, not proof of unsupported 44.1.

1. Keep the experiment in the standalone app. Pause normal playback before takeover and record driver/AudioDeviceInfo/audioserver baseline. Claim only the descriptor-derived AudioControl/AudioStreaming interfaces; never hardcode 0/1 or reset the whole device.
2. First validate a bounded ownership/release/rebind cycle without audio. If vendor HAL restarts or restoration fails, abort before streaming.
3. Open one real 44.1k/16-bit stereo FLAC through SAF ContentResolver/owned fd. Use a pinned, attributed libFLAC build. Preserve signed integer samples; match the actual DAC subslot (exact integer zero-padding if a wider slot is required). No DSP, software volume scaling, resampling, ReplayGain, normalization or crossfade.
4. Query the real clock range, choose 44100, write only the intended source/selector if required, then verify current frequency/clock validity. Select the precise PCM alternate. Respect actual bus speed, interval, payload limit and asynchronous feedback format; no assumed 125µs timing for a full-speed device.
5. Send a short bounded segment first, with dedicated ownership and URB submission/completion/error/feedback counters. Stop on timeout, bad packet status or underrun. Do not mask drops with a successful player-position counter. Use a low hardware DAC volume before starting a bypassed PCM experiment.
6. Cancel/drain all submitted requests, return AS to zero bandwidth, release only owned interfaces, restore previously detached kernel bindings explicitly where allowed, and close every owned fd. If rebinding cannot be completed, require a physical replug; do not start repeated reset loops. Resume ordinary Android playback only on deliberate user action.
7. Record DAC display as rate evidence, not bit-perfect proof. Later sample-level validation needs a deterministic digital reference/capture or suitable hardware test; it is outside this approval.

No code for this valid-URB pipeline, decoder or mode switch exists in Phase 7A. Do not silently adopt the full upstream AudioSink/NativeAudioEngine or redesign kyEQ to run two players.

## Build, tests and changed files

Existing NDK **28.2.13676358**, CMake **3.22.1**, SDK/JDK/dependency caches are on D. Native libraries build for arm64-v8a, armeabi-v7a and x86_64. No new native toolchain installation or production Media3 upgrade was needed.

- **13 parser/clock/range/bandwidth tests PASS**, including malformed lengths, nonzero interface IDs, configuration scoping, selectors/cycles, failed reads and reserved fields.
- **3 emulator JNI/lifecycle tests PASS**: invalid fds, rejection of write/oversized requests, no media/network permission and no automatic device opening. Empty-device screen checked in emulator.
- Existing **133 foundation tests** remain passing via Gradle task/cache validation; app source is unchanged.
- Debug probe/test APK and app build PASS. Probe lint: **0 errors / 8 warnings** (current SDK/dependency suggestions); main app retains its existing lint warnings.

New files: `usbprobe/build.gradle.kts`, manifest, `ProbeActivity.kt`, `ProbeController.kt`, `UacDescriptors.kt`, `NativeUsb.kt`, `cpp/CMakeLists.txt`, `cpp/usb_probe.cpp`, small launcher/data-extraction resources and scoped tests. Root `settings.gradle.kts` adds only `:usbprobe`. Tools: `Build-UsbProbe.ps1`, `Collect-UsbProbe.ps1`. Documentation/README describe this experiment; **no file under app was changed**.

Logs/screenshot: `D:/kyEQ-build/phase7a/build-final.txt`, `native-emulator-final.txt`, `probe-emulator.png`. Delivery: **D:/kyEQ-build/output/kyEQ-0.7.0-usb-capability-probe.apk** (separate package, 0.7.0-probe).

APK SHA-256: `72959336D05D3F6A70C5D71E094DFD7448AB2B0325596BB3CD49924B55055A5C`. Signing certificate SHA-256: `22fe2f80676c447571712173a150d6310c395470a52021ec8da101b6a85dc573`. This is the CLI debug key for the **new probe package**; it does not need to match the existing player's different debug certificate.

Build command:

```powershell
& .\tools\Build-UsbProbe.ps1
```

## User device procedure

1. Install the **separate probe APK**. The launcher is **kyEQ USB Probe**, not the existing kyEQ player. Connect DC07 Pro.
2. Tap Detect USB devices; verify product/VID/PID and select DC07. Tap **Request USB access & probe** and approve the Android USB dialog.
3. Wait for **connection closed**. Inspect interfaces/alternates, clocks/read errors, speed, kernel bindings and ioctl errno. EBUSY/EPERM or unknown clock data must remain visible; do not force-claim to make a report look complete.
4. Export probe JSON and send it for review. Expected counters: zero rate/alternate writes, zero detach calls, zero audio payload; ISO/bit-perfect verification false. Repeat a read probe only if needed to assess permission/release behavior.
5. Confirm normal kyEQ/Spotify output still works. If a device disconnect/error occurred, reconnect physically and report it; do not run the old preferred-mixer experiment.

Optional ADB collector, after user-run probe:

```powershell
& .\tools\Collect-UsbProbe.ps1 -Serial '<actual ADB serial>'
```

## Git isolation and rollback

There was no existing Git repository. Created a local baseline on `main`, commit **7f5b2f0**, then worked on **phase7a-direct-usb-probe**. Git object storage is `D:/kyEQ-build/git/kyeq`; the C workspace holds only its .git pointer. Private attachments, IDE caches and signing keys are ignored. Nothing was pushed.

The Phase 7A changes are committed separately before delivery. To return to the preserved app baseline with a clean working tree:

```powershell
git switch main
```

Keep the probe branch for review/recovery. On Android, uninstalling **dev.kyeq.usbprobe** removes only the separate probe and its results/permission; it does not remove **dev.kyeq.poc** or its library/presets. Export JSON first. Phase 7A has no detached drivers, changed alternate/rate settings or live stream to roll back; connection-close is its operational rollback. A future ownership experiment requires the explicit drain/rebind/replug strategy above.

**STOP after Phase 7A. Streaming is not approved or implemented.**
