# Phase 6 real-device retest — 12 October 2026

**Result: Native Rate physical rate FAIL and lifecycle FAIL on this firmware. Normal Android playback PASS.** Android accepted/reported a 44.1k preferred output, but the user reported **48 kHz on DC07 Pro** in response to the native 44.1 test prompt. Tearing down that output also crashed the vendor audio HAL. Do not make this experiment the default engine or claim bit-perfect playback.

## Device and installed build

- INFINIX X6739, Android 14 / API 34, firmware `250610V824`.
- DC07 Pro: `USB-Audio - iBasso DC07 Pro`, TYPE_USB_HEADSET (22), initial device ID 2207, address `card=0;device=0`.
- Installed **0.6.0-usb-mixer / code 9**, including the release-before-clear fix, by `install -r`. No uninstall, storage wipe, filesystem scan or playback-architecture change.
- APK SHA-256: `63403D57C231EE1A17C950ECDAE1AC8A872EF082F13DBC93808F78C14097D482`.
- App data snapshots before/after and full test logs are in `D:/kyEQ-build/verification/phase6-20261012`.

## Capabilities

Read-only probe PASS. The phone again returned **60 DEFAULT mixer attributes, zero BIT_PERFECT attributes**. All six rates (44100, 48000, 88200, 96000, 176400, 192000) have five encodings (PCM16, PCM8, float, packed PCM24, PCM32), each with two stereo mask variants. This agrees with the earlier capability discovery. See the [complete returned list](evidence/phase6-20261012/dc07-supported-mixers.json).

## Playback matrix

Existing cached-library FLACs were used. No audio files were generated, imported, removed or rescanned.

| Source | Mode | Requested rate | Actual AudioTrack | Set / readback | Actual route | Result |
|---|---|---|---|---|---|---|
| 44.1k / 16-bit | Normal Android | None | 44100 PCM16 stereo | Not called | DC07 Pro | PASS, advancing frames |
| 48k / 24-bit | Normal Android | None | 48000 PCM16 stereo | Not called | DC07 Pro | PASS, advancing frames |
| 96k / 24-bit | Normal Android | None | 96000 PCM16 stereo | Not called | DC07 Pro | PASS, advancing frames |
| 44.1k / 16-bit | Native Rate / DEFAULT | 44100 | 44100 float stereo | true / exact match | DC07 Pro | DAC displays 48k: native-rate FAIL; lifecycle FAIL |
| 48k | Native Rate / DEFAULT | — | — | — | — | Not repeated after vendor crash |
| 96k | Native Rate / DEFAULT | — | — | — | — | Not repeated after vendor crash |

Positional stereo mask was 12 (0xC), index mask 0, two channels. Native 44.1 AudioTrack was PLAYING with 57105 advancing frames at the diagnostic snapshot, and the instrumentation held playback for 60 seconds. See [sanitized per-track evidence](evidence/phase6-20261012/playback-observations.json).

The user answered **48 kHz** to the question presented during native 44.1 playback. The reply arrived after the automated test ended; it is retained as a user-reported observation for that prompt, not a synchronized hardware capture. This fails the required 44.1→44.1 DAC-display criterion. Current 48/96 and normal-output DAC readings were not separately confirmed; the earlier normal-output observation remains 44.1→48, 48→48, 96→96.

## Stronger evidence than AudioTrack format alone

During native 44.1 playback, AudioPolicy recorded:

```text
IOProfile name: hifi_playback; I/O handle: 157
AUDIO_FORMAT_PCM_FLOAT; 44100; Channel mask: 0x3
Devices: AUDIO_DEVICE_OUT_USB_HEADSET, card=0;device=0
Global active count: 1
Preferred mixer: owner uid 10282; sample rate 44100; format 0x5;
mixer behavior 0; active clients count 1
```

AudioFlinger also recorded an active USB output thread at **44100 Hz**, HAL format PCM_FLOAT. See its [header excerpt](evidence/phase6-20261012/active-usb-output-44100.txt). This verifies Android's reported dedicated preferred-format output. The physical DAC observation is nevertheless **48 kHz**: software format/readback agreement does not establish the hardware clock rate or unchanged samples.

The same dump showed another active USB MIXER output at 48000 Hz / PCM32. This suggests another mixing/conversion stage or competing output may be relevant, but the exact stage keeping the DAC at 48k is not yet established. Do not infer native-rate delivery from the preferred thread alone.

## Confirmed vendor failure

Audioserver PID was **1286 before and during** native 44.1 playback. It changed to **14438 after cleanup**. The crash buffer identifies a native null-pointer dereference in the vendor service:

```text
/vendor/bin/hw/android.hardware.audio.service.mediatek
SIGSEGV / SEGV_MAPERR; fault address 0x98
/vendor/lib/hw/audio.primary.mt6893.so
  sw_mixer_manager_destroy_path+804
  sw_mixer_source_detach+404
  android::AudioALSAPlaybackHandlerMixer::close()+72
  android::AudioALSAStreamOut::close()+624
  android::AudioALSAStreamOut::standbyStreamOut(bool)+508
  android::AudioALSAStreamOut::standby(bool)+72
```

The [captured crash stack](evidence/phase6-20261012/vendor-crash.txt) establishes that the failing code is in the MediaTek vendor HAL's mixer teardown/standby path. AudioManager returned a successful preference request and Media3 released its AudioTrack before clearing the preference; that ordering alone did not resolve the HAL failure. The exact defective vendor source statement and whether another PCM encoding avoids it have not been established.

The tested preferred float-mixer path failed both the physical native-rate criterion and reliable teardown. This does not prove that every other advertised PCM encoding/public-API configuration is impossible: those alternatives were not tested. Further Native Rate 48/96 experiments were stopped after the confirmed crash; they are not marked failed or passed for this revised build.

## Recovery and test-verdict correction

Normal 48k and 96k playback passed after Android recovered. Audioserver remained at PID 14438. Final AudioPolicy showed **no remaining preferred mixer configuration**. kyEQ was returned to its normal main screen.

The existing playback instrumentation asserted format/routing/frame progress before cleanup, so it printed `OK (1 test)` for native 44.1 even though cleanup crashed the vendor HAL. That is a **playback-only pass**, not a Phase 6 pass.

`tools/Test-UsbMixer.ps1` now includes audioserver PID before/after the entire instrumentation run, plus a one-second asynchronous-cleanup observation interval. A changed or missing PID makes the verdict fail, captures the crash buffer, retains playback evidence, and stops the matrix. Script syntax validation PASS. No application/audio/DSP/UI source or APK changed during this retest; only the test runner and result documentation/evidence were updated. The prior 133 host tests / 32 emulator tests remain the validation record for this same APK and were not unnecessarily repeated.

## Decision / remaining work

Keep ordinary AndroidOutputEngine behavior as the default. BIT_PERFECT remains unavailable on this target. The preferred-mixer prototype remains an explicit hidden experiment; its physical rate and complete lifecycle have not passed acceptance. A reviewed, narrowly scoped investigation of another advertised encoding or vendor workaround could follow, but none was implemented or tested here. **No custom USB driver is started automatically.**

Current APK remains `D:/kyEQ-build/output/kyEQ-0.6.0-usb-mixer-debug.apk` and is now installed as an update. Avoid repeating the known failing Native Rate teardown until reviewing this vendor blocker.
