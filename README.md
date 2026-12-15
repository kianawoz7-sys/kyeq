# kyEQ

Player-first offline Android music application with the preserved System EQ for third-party apps. Kotlin, Jetpack Compose, Android 10 / API 29+.

## Current milestone: Phase 7E attended run stopped before takeover

The user subsequently confirmed manually pressing Play after Pause. [Clarified attended retry](docs/PHASE7E_ATTENDED_RETRY.md): use the existing Stop playback action, release UAPP USB, explicitly keep hands off Play, observe actual USB standby and player/service state before starting the unchanged safety monitor. Fresh physical-trial approval is required. Read-only observer prepared/offline-tested only; no retry executed. Original abort evidence remains intact.

[17 October attended result](docs/PHASE7E_ATTENDED_RESULT_20261017.md): explicit execution approval received, existing probe/test APKs updated without rebuild. After normal Pause passed the initial standby check, the independent monitor detected renewed Android USB playback and aborted. The instrumentation worker never started: zero claims, clock reads/writes, PCM or resets. HAL/audioserver remained stable. Final user check: iBasso volume/filter work, no replug; audible Android playback not tested. This is a preflight stop, not clock rejection or successful ownership recovery. Historical 7D lifecycle FAIL remains unchanged. No retry or Phase 7F started.

## Prepared Phase 7E clock-only experiment

[Phase 7E analysis and attended procedure](docs/PHASE7E_EXPERIMENTAL_CLOCK.md) prepares one isolated AC0/AS1 clock5 experiment, 48000→44100→48000, in the standalone probe. The attended run above stopped before takeover. Replug is accepted only as an experimental recovery workaround; the previous no-replug failure below remains FAIL. HID2 stays untouched, production Android output/player/System EQ remain unchanged. Research, streaming, lifecycle and bit-perfect verdicts are independent; PCM streaming is conditional design only. Probe/test APKs: `D:/kyEQ-build/output/kyEQ-0.7.2-usb-clock-probe.apk` and `kyEQ-0.7.2-usb-clock-probe-androidTest.apk`.

## Preserved result: Phase 7D stopped at recovery gate

[Phase 7D Gate 0 FAIL](docs/PHASE7D_CLOCK_COEXISTENCE.md): the user reported Android USB audio / iBasso UAC functionality after physically reconnecting the DAC. [Phase 7C](docs/PHASE7C_PHYSICAL_OWNERSHIP.md) proved AC0/AS1 ownership, clock readback including 44100, release and kernel binding restoration with stable audio processes; its **overall functional lifecycle is FAIL** despite advancing software USB frames. HID2 was untouched; concurrent UAC ownership remains untested. Gate 1 was not run; Gate 2 was not prepared/run. No new takeover, clock writes, reset, direct PCM or production-player changes.

## Previous review: Phase 7B USB coexistence and safety

[Phase 7B feasibility and safety review](docs/PHASE7B_USB_COEXISTENCE_SAFETY.md) incorporates observed UAPP + iBasso UAC coexistence. Future direct PCM needs exclusive AudioStreaming interface 1 and AudioControl 0 for standard clock requests; HID interface 2 must remain untouched. No takeover or streaming was implemented/executed. Successful ownership/release/functional recovery is required before a PCM experiment. No iBasso hardware controls were added to kyEQ.

## Completed capability work: Phase 7A rootless direct USB probe

An isolated **kyEQ USB Probe** APK (`dev.kyeq.usbprobe`) now enumerates UsbManager devices, requests real user USB permission, parses UAC2 descriptors/clocks and checks native usbfs ioctl validation without sending audio. It does not detach/reset drivers or write sample rates/alternate settings. The existing player, library and System EQ are unchanged; normal Android output remains default.

[Phase 7A research, per-file license audit, Media3/SAF compatibility risks, gated experiment and rollback](docs/PHASE7A_DIRECT_USB_FEASIBILITY.md). Audited decent-player commit: `d039f9d6b1ec30901a5cd6edf72c29cde362a549`; no upstream library/decoder/harness was embedded. Upstream Media3 1.9.3 is not a drop-in replacement for kyEQ's 1.6.1.

Probe artifact: `D:/kyEQ-build/output/kyEQ-0.7.0-usb-capability-probe.apk`. Installed alongside the player and [run on Infinix/DC07 on 17 October](docs/PHASE7A_DEVICE_PROBE_20261017.md): user-approved access, stereo PCM16/24/32 alternates, high-speed async OUT/feedback, native ioctl validation reached. Clock reads returned EBUSY while snd-usb-audio owned the interfaces; 44.1k clock support and valid ISO streaming remain unproven. Connection closed, zero USB fds remained, audioserver PID unchanged. No takeover, streaming or bit-perfect claim. Branch: `phase7a-direct-usb-probe`, baseline `main` / `7f5b2f0`, Git storage on D.

Probe validation: **13 parser/clock unit tests + 3 native/lifecycle emulator tests PASS; build PASS; lint 0 errors / 8 warnings**. Existing 133 app tests remain passing; app source is unchanged.

## Previous milestone: Android 14 USB preferred mixer experiment

Version **0.6.0-usb-mixer (code 9)** adds hidden public-API USB diagnostics and an explicit Native Rate / DEFAULT experiment. Normal Android output remains the default. DC07 Pro on INFINIX X6739 returned **60 DEFAULT mixer formats, zero BIT_PERFECT formats**, including 44.1 kHz. No custom USB driver or bit-perfect claim was added.

Earlier 44.1/48 kHz requests/readbacks and USB routing succeeded; 96 kHz accepted the format but fell back during a vendor audioserver disruption. The final revision stops/releases AudioTrack before clearing/changing mixer preferences. On **12 October**, Android reported a preferred 44100 USB/HAL output, but the user reported **48 kHz on DC07 Pro**; cleanup also crashed the MediaTek vendor HAL. Native-rate and lifecycle acceptance therefore failed. Normal 44.1/48/96 playback passed; revised native 48/96 experiments were stopped. See the [current real-device result and vendor crash evidence](docs/PHASE6_DEVICE_TEST_20261012.md) and [Phase 6 implementation decision](docs/PHASE6_USB_PREFERRED_MIXER.md).

Current delivery APK: `D:/kyEQ-build/output/kyEQ-0.6.0-usb-mixer-debug.apk`, installed on Infinix as an update preserving data. Preferred-mixer mode remains experimental and is not the default.

Phase 6 laptop validation: **133 JVM tests, 32 emulator tests, debug build PASS; lint 0 errors / 26 warnings**. Physical native-rate and bit-perfect acceptance remain unverified.

## Preserved folder-scoped Local Library

Version **0.5.1-folders (code 8)** builds Songs/Albums/Artists/Folders only from selected SAF music folders and explicit file imports. Open Library → Music folders → Add folder. Tree read access and Scan subfolders persist; each source supports Rescan/Remove and real counts/status/errors. Overlapping trees deduplicate by document identity, and Remove keeps files and the existing queue. No whole-device MediaStore discovery or broad read-permission request remains. Legacy permission declarations preserve already-granted MediaStore queues on upgrade.

Folder-flow correction: **Music folders opens kyEQ's manager first**. Only **+ Add folder** launches `OpenDocumentTree` / Android's **Use this folder** action. **Import files** remains separate. See [exact changes, device evidence and 0.5.1 version audit](docs/FOLDER_FLOW_FIX.md).

The library now has a **persistent SQLite index and incremental scans**. Startup/resume/sheet opening load cached metadata without traversal. Explicit Rescan compares document identity, size, modified time, name and MIME; unchanged files reuse metadata/artwork without opening audio. Duplicate requests coalesce, removal cancels its root safely, and Music folders shows Last scanned. Existing folders need one manual Rescan after upgrading from the older RAM-only index. See [root cause, exact files, benchmark and device steps](docs/LIBRARY_CACHE_FIX.md).

The Phase 5 local player, embedded metadata/artwork, queue, shuffle/repeat, seek, background Media3 playback and notification/system controls remain unchanged. Own playback and external sessions keep separate state ownership. System EQ remains an additional mode.

Media3 ExoPlayer uses platform decoders and normal Android output with internal DSP bypass. OutputEngine supplies the actual AudioSink and DspEngine its processor chain for future extension. No direct USB, DSD, bit-perfect, PEQ, convolution or AutoEQ is implemented/claimed.

Library-cache milestone validation: **130 JVM tests; full 28-test emulator regression suite; two 120-song incremental/coalescing/cancellation proofs; two cache-process prepare/restore proofs; two folder-process prepare/restore proofs; lint 0 errors (26 warnings); debug build PASS**. All 17 protected audio/media/playback files match the pre-folder backup. The final 120-song fixture measured initial scan 3.317 s, no-change rescan 89 ms / zero probes, +1 file 131 ms / one probe, cold cache load 344 ms / zero scans, and cold Activity start 1.154 s. These are emulator timings; Infinix/SD-card acceptance remains manual. Nine existing synthetic formats still pass through selected-folder URIs.

Previous library-cache APK: `D:/kyEQ-build/output/kyEQ-0.5.1-library-cache-debug.apk`, versionName/versionCode `0.5.1-folders` / `8`.

This named APK is signed with the existing Android Studio certificate matching the installed Infinix package, preserving the ability to update without clearing data. The raw CLI `app-debug.apk` uses a different debug key; see the signing audit in the correction document.

## Preserved System EQ foundation

Version 0.4.1-slider (code 6) retains the production Home and fixes the continuous-slider DSP path:
- Large artwork, restrained artwork-derived ambience, light/dark themes.
- Real media-session metadata and capability-gated transport/seek.
- Ten independent DP spectral range controls; actual native bands in compatibility mode.
- Stored EQ bypass, automatic headroom and local built-in/custom preset sheets.
- Small settings sheet: persisted System/Light/Dark and Automatic/Compatibility preferences.
- Original diagnostics: long-press kyEQ in a debug build; Back restores saved settings.
- Immediate slider previews, coalesced 40 ms DSP updates, changed bands only and persistence on release. Manual real-device stutter acceptance is pending.

System EQ has no Parametric EQ or Q/peak/shelf controls. The gain profile illustrates slider values, not an exact DSP response. The application remains offline without login/cloud/lyrics.

Spotify and YouTube Music with internal, Bluetooth and iBasso DC07 Pro USB output were previously validated by the user on INFINIX X6739 / Android 14. Apple Music/TIDAL remain untested; UAPP remains unsupported. UI fixture screenshots are not acoustic evidence.

## Build and APK

Open the source project using Open kyEQ in Android Studio.cmd, not the D:/kyEQ-build cache folder.

~~~powershell
& 'C:\Users\Lenovo\Documents\Portofolio\KyEQ\tools\Build-Poc.ps1'
~~~

Default tasks build the APK, run unit tests and lint. Toolchains, dependencies, caches, test temp and output remain on D.

APK: D:/kyEQ-build/output/app/outputs/apk/debug/app-debug.apk

Package dev.kyeq.poc updates the existing debug prototype. A local path is not an internet download link.

## Documentation

- [Phase 7E retry review, no-Play handshake and stopped-state observer](docs/PHASE7E_ATTENDED_RETRY.md)
- [Phase 7E attended preflight stop and separately recorded manual A–D checks](docs/PHASE7E_ATTENDED_RESULT_20261017.md)
- [Phase 7E clock-only preparation, restoration analysis, risks and manual procedure](docs/PHASE7E_EXPERIMENTAL_CLOCK.md)
- [Phase 7A direct USB research, standalone probe, compatibility and rollback](docs/PHASE7A_DIRECT_USB_FEASIBILITY.md)
- [Android 14 USB mixer experiment, measured evidence and deferred physical acceptance](docs/PHASE6_USB_PREFERRED_MIXER.md)
- [12 October device retest, actual USB output and confirmed vendor teardown crash](docs/PHASE6_DEVICE_TEST_20261012.md)
- [Persistent library, incremental scan performance and lifecycle fix](docs/LIBRARY_CACHE_FIX.md)
- [Selected-folder architecture, device procedure and validation](docs/FOLDER_LIBRARY.md)
- [Local player architecture, formats, files and limitations](docs/PHASE5_LOCAL_PLAYER.md)
- [Phase 5 build, tests and artifacts](docs/PHASE5_VALIDATION.md)
- [Infinix local-player and System EQ smoke test](docs/PHASE5_SMOKE_TEST.md)
- [Slider regression root cause, exact fix and device test](docs/SLIDER_STUTTER_FIX.md)
- [UI architecture, files and short device procedure](docs/PHASE3_UI.md)
- [UI build/test evidence and screenshots](docs/PHASE3_UI_VALIDATION.md)
- [Frozen audio foundation](docs/PHASE2_FOUNDATION.md)
- [Audio compatibility baseline](docs/COMPATIBILITY_MATRIX.md)
- [Accepted DSP technical decision](docs/PHASE1_AUDIO_ENGINE_DECISION.md)

PRD.md and DESIGN.md retain the supplied documents with current addenda above historical content. Current MVP excludes their older Parametric requirements.
