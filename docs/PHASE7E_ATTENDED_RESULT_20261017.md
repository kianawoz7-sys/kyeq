# Phase 7E — attended run stopped at the standby gate

17 October 2026, Asia/Jakarta. Run `clock-20261017-01`. **ABORTED_PREFLIGHT_NO_TAKEOVER. Clock experiment NOT RUN.**

The user explicitly approved one controlled AC0/AS1 clock-only trial and accepted possible manual reconnection as recovery. Used the [prepared Phase 7E procedure](PHASE7E_EXPERIMENTAL_CLOCK.md), existing APKs and host scripts. No implementation rewrite, rebuild, gate bypass or hardware retry was performed.

## What happened

1. ADB detected Infinix X6739 and DC07 Pro. Verified both prepared APK hashes and updated only `dev.kyeq.usbprobe` / its test package to0.7.2-clock-probe. Main kyEQ was not replaced. Probe USB permission UID10335 remained granted.
2. User confirmed: **“Semua baseline berfungsi; playback berhenti, UAPP dilepas, iBasso terbuka”**. This is manual baseline confirmation of audible Android playback, volume and filters, not concurrent probe ownership evidence.
3. The software baseline still reported kyEQ `PLAYING`, USB output21 not standby. No ownership operation was started. One ordinary `cmd media_session dispatch pause` was sent to the active player, as part of stopping playback. After4seconds kyEQ reported `PAUSED`, and both USB outputs passed the prepared standby parser.
4. Started the independent Clock-mode HAL/audioserver watcher once. It detected USB output becoming active again and aborted at **14:53:13.400 WIB** with `ANDROID_USB_OUTPUT_NOT_STANDBY`. Its captured output21 had `Standby: no`, two tracks/one active, active track4318 belonging to main kyEQ PID13935. A later MediaSession snapshot reported kyEQ `PLAYING`, active item26; the paused snapshot had item5. These observations show renewed Android playback activity; they do not establish whether user action, a media command or application behavior caused it.
5. The fresh-monitor check rejected the instrumentation launch. The clock worker **never started**, so it did not open the DAC or claim an interface. The7E one-shot marker, active-worker marker and device journal are absent. The old7C one-shot marker remains. The watcher exited; its private abort marker was preserved. No gate was reset or advanced afterward.
6. Saved closing USB, AudioPolicy, AudioFlinger, MediaSession, process, crash-buffer and permitted ALSA read captures. Audioserver984 and MediaTek HAL948 stayed unchanged; crash-buffer comparison added no lines. These checks cover this preflight interval only.

## Requested results

| Item | Result |
|---|---|
| AC0 acquisition | **NOT ATTEMPTED** |
| AS1 acquisition | **NOT ATTEMPTED** |
| iBasso controls during ownership | **NOT TESTED**, no ownership interval |
| Clock5 SET_CUR44100 | **NOT ATTEMPTED**, no return value |
| GET_CUR44100 | **NOT READ** |
| Clock validity | **NOT READ** |
| Original48000 clock restoration | **NOT NEEDED**, no clock transaction |
| Kernel driver release/rebind | **NOT PERFORMED / NOT NEEDED**, no takeover |
| HAL/audioserver | PID948/984 unchanged; no new crash-buffer lines |
| HID2 | No claim, release or control mutation by probe |
| PCM / device reset / takeover retries | Zero |
| Research / streaming | **NOT RUN**, not a hardware feasibility failure |
| Lifecycle after ownership | **NOT TESTED** |
| Bit-perfect | **NOT VERIFIED** |

The failed safety condition was **Android USB playback quiescence**, not clock support, SET_CUR rejection or ownership acquisition. It provides no new evidence against44.1kHz capability. The prepared guard was obeyed. A later attended attempt would need a fresh baseline and review of the retained abort state; this run does not retry or schedule one.

## Separate final user answers, before reconnect

| Check | Exact reply | Recorded outcome |
|---|---|---|
| A — audible ordinary Android USB playback now | “Belum diuji” | **NOT TESTED**; software playing state is not audible proof |
| B — iBasso hardware volume | “Ya, berfungsi” | **PASS, manual final-condition check** |
| C — iBasso digital filters | “Ya, berfungsi” | **PASS, manual final-condition check** |
| D — reconnect needed since baseline | “Tidak perlu; DAC tetap terpasang” | **No reconnect required/performed, user report** |

Those B/C/D answers describe the final condition after a preflight abort. They **do not** demonstrate recovery after direct USB ownership, because no takeover occurred. The historical [7C/7D no-replug recovery failure](PHASE7D_CLOCK_COEXISTENCE.md) remains **FAIL_REPLUG_REQUIRED**. No lifecycle pass is inferred.

## Evidence and scope

Raw local evidence: `D:/kyEQ-build/phase7e/clock-20261017-01/`, including approval, baseline/manual answers, APK install/version captures, before/paused/abort/after AudioFlinger and MediaSession snapshots, monitor stdout/stderr/JSON, marker listings, process/crash comparison, `verification-final.json` and SHA256 manifests. No metadata-heavy device dumps are copied into the repository.

Sanitized [structured result](evidence/phase7e-20261017-clock-01/result.json) and [original monitor verdict](evidence/phase7e-20261017-clock-01/monitor-abort.json).

Prepared APKs unchanged:

- `D:/kyEQ-build/output/kyEQ-0.7.2-usb-clock-probe.apk`, SHA256 `8D1AA7CBB6C3D31AA09D987F381AEF87A9C3118348DCEF030CD14BA00C437049`.
- `D:/kyEQ-build/output/kyEQ-0.7.2-usb-clock-probe-androidTest.apk`, SHA256 `4425E1F90AD702B67C00A81089A97537E7D1BDD7038523F58E158DF5421CFAD0`.

Changed only this result report, its sanitized evidence and the README status. Main player, library, System EQ, UI, DSP, AndroidOutputEngine, probe implementation and prepared host scripts remain unchanged. Historical7A–7D evidence and the7E preparation record remain preserved. No rebuild/unit-test rerun was needed for this documentation-only result; preparation validation keeps its original scope.

**STOP. No clock/PCM experiment, Phase7F or automatic retry follows this result.**
