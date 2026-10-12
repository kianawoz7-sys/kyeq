# Phase 6 — Android 14 public USB preferred mixer prototype

**12 October retest:** The release-ordering APK is now installed. Normal 44.1/48/96 playback passed. Android reported a 44100 preferred USB/HAL output, but the user's DC07 Pro observation was **48 kHz**. Cleanup also crashed the MediaTek HAL (`sw_mixer_manager_destroy_path` / SIGSEGV), so both physical native-rate and lifecycle acceptance **failed**. Further native 48/96 tests were stopped. See the [current device report and captured vendor stack](PHASE6_DEVICE_TEST_20261012.md). The notes below retain the 10 October implementation/validation record.

Implementation record from 10 October 2026. The experiment is explicit and transient; normal playback remains the default. Testing was deferred on that date, then resumed at the user's request on 12 October.

## Result and decision

INFINIX X6739 / Android 14 exposes configurable DEFAULT mixers for the iBasso DC07 Pro, including 44.1 kHz. It exposes **zero BIT_PERFECT mixer entries**. Continue evaluating the public preferred-mixer path; there is no evidence yet requiring a custom USB driver.

Earlier 44.1 and 48 kHz experiments obtained matching request/readback/AudioTrack formats and USB routing. The 96 kHz experiment accepted the mixer but routed to the speaker during an audioserver disruption. DAC display readings have not been recorded for these experiments. A successful public-API request is not the required physical native-rate pass.

The final release-ordering fix has laptop/emulator verification only. Repeat the physical matrix before accepting or rejecting this architecture. No bit-perfect playback claim, product badge, custom USB host stack, DSD, DoP, PEQ, or player redesign was added.

## API contract and decoder/output audit

Android requires actual app playback to match the preferred mixer's sample rate, encoding and channel mask. This prototype uses the **same USAGE_MEDIA AudioAttributes object** for preference creation and AudioTrack creation, and additionally validates channel count and index mask. It selects only objects returned by `getSupportedMixerAttributes`; it never invents a supported format. See [Android's playback guide](https://developer.android.com/media/platform/improve-audio-playback).

Preferred attributes do not replace device routing. The AudioTrack provider explicitly calls public `setPreferredDevice` for the selected USB device, records its boolean result, and observes public `getRoutedDevice` during playback. It also records play state and advancing playback-head frames. The target is identified by actual AudioDeviceInfo/product name, never simply the first USB entry.

Android's DEFAULT mixer can still mix, scale volume and apply platform processing. BIT_PERFECT support depends on the vendor HAL and is optional. See [AOSP's preferred mixer requirements](https://source.android.com/docs/core/audio/preferred-mixer-attr).

The pinned Media3 **1.6.1** decoder/player remains in place. Its public `DefaultAudioSink.AudioTrackProvider` hook receives the real sink configuration, before creating the track. The ordinary sink retains the previous integer configuration. The experimental sink enables float output only when the USB actually advertises a matching DEFAULT float format. Media3's decoder negotiation requests float PCM; diagnostics record the decoder's actual output and the created AudioTrack's actual format independently. This changes real negotiation/output, rather than relabeling PCM or setting a preference while ignoring playback format. A mismatch falls back.

Native-rate testing retains Android audio focus/volume behavior and the existing bypass DspEngine. It does **not** promise preservation of source integer sample values. Stock Media3 also applies an initial PCM ramp and may perform PCM conversion. Therefore even a future phone advertising BIT_PERFECT would require an additional audited playback path before a bit-perfect request could be enabled. The BIT_PERFECT action is deliberately unavailable in this prototype.

Audited upstream source: [DefaultAudioSink 1.6.1](https://github.com/androidx/media/blob/1.6.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/audio/DefaultAudioSink.java), [MediaCodecAudioRenderer 1.6.1](https://github.com/androidx/media/blob/1.6.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/audio/MediaCodecAudioRenderer.java). Local research copies are under `D:/kyEQ-build/verification/phase6-source`.

## Actual DC07 Pro AudioDeviceInfo

| Field | Measured value |
|---|---|
| Phone / API | Infinix X6739 / 34 |
| Product | USB-Audio - iBasso DC07 Pro |
| Type | 22 / TYPE_USB_HEADSET |
| Address | card=1;device=0 |
| Initial device ID | 3563; subsequently 29 after service/device changes |
| Device sample rates | 48000, 96000, 176400, 192000, 44100, 88200 |
| Device encodings | 2, 3, 4, 21, 22 |
| Channels / positional mask | 2 / 12 (0xC) |
| Supported mixers | 60 DEFAULT; 0 BIT_PERFECT |

Device IDs are transient. The next probe must use the current ID. AudioDeviceInfo's device format arrays are kept separate from the preferred-mixer list.

### Complete returned mixer list

The [raw capability JSON](evidence/phase6/dc07-supported-mixers.json) contains every entry in Android's returned order, including rate, encoding, positional/index mask, channel count and behavior. The compact table below covers the entire list: each rate/encoding cell has **two** actual stereo entries, both DEFAULT (0):

- positional mask 12, channel index mask 0;
- positional mask 0, channel index mask 3.

| Hz | PCM16 (2) | PCM8 (3) | PCM_FLOAT (4) | PCM24_PACKED (21) | PCM32 (22) |
|---|---|---|---|---|---|
| 44100 | 2 entries | 2 entries | 2 entries | 2 entries | 2 entries |
| 48000 | 2 entries | 2 entries | 2 entries | 2 entries | 2 entries |
| 88200 | 2 entries | 2 entries | 2 entries | 2 entries | 2 entries |
| 96000 | 2 entries | 2 entries | 2 entries | 2 entries | 2 entries |
| 176400 | 2 entries | 2 entries | 2 entries | 2 entries | 2 entries |
| 192000 | 2 entries | 2 entries | 2 entries | 2 entries | 2 entries |

No entries in this list are bit-perfect-supported formats. These values come from this phone's public API, not DAC specifications.

## Playback observations before the final release-ordering fix

| Source FLAC | Mode | Requested mixer | Actual AudioTrack | Set / preferred readback | Observed route | DAC display |
|---|---|---|---|---|---|---|
| 44.1k / 16 | Normal | None | 44.1k PCM16 stereo | Not called | DC07 Pro | Earlier user baseline: 48k; current test unrecorded |
| 48k / 24 | Normal | None | 48k PCM16 stereo | Not called | DC07 Pro | Earlier user baseline: 48k; current test unrecorded |
| 96k / 24 | Normal | None | 96k PCM16 stereo | Not called | DC07 Pro | Earlier user baseline: 96k; current test unrecorded |
| 44.1k / 16 | Native Rate | 44.1k DEFAULT float stereo | 44.1k float stereo | true / matching | DC07 Pro | Pending |
| 48k / 24 | Native Rate | 48k DEFAULT float stereo | 48k float stereo | true / matching | DC07 Pro, PLAYING, 129760 frames | Pending |
| 96k / 24 | Native Rate | 96k DEFAULT float stereo | 96k float stereo | true / matching | Speaker; fallback triggered, 64960 frames | Pending |

The 44.1 native-rate row records the earlier successful instrumentation observation; its raw phone JSON was not copied to the laptop before testing was deferred. The other five observations are retained in [sanitized playback evidence](evidence/phase6/playback-observations.json). All physical observations above precede the final release-ordering change. Normal AudioTrack rate matching does not prove the physical USB mixer rate.

An initial 48k attempt also failed routing, followed by the successful attempt above. The system's audioserver history showed death/restart around 19:26 during mixer experiments. This establishes an Android/vendor audio-service disruption, but does not establish a HAL crash's exact cause or prove that disconnecting the cable caused it. A native tombstone was not collected.

## Release ordering, routing and fallback

The earlier experimental implementation cleared preferred attributes before stopping its live AudioTrack. Media3 releases tracks asynchronously, so `player.stop()` alone also does not prove release has completed. Reconfiguring/clearing a mixer with a live track was a plausible contributor to the observed vendor disruption; this is an inference, not a confirmed vendor root cause.

The final implementation now:

1. Stops the existing Media3 player only during explicit experimental-mode changes or experimental fallback.
2. Waits asynchronously for all observer-held tracks to report public `STATE_UNINITIALIZED` after Media3 releases them (20ms checks, three-second timeout).
3. Clears the old preferred mixer, then changes mode and prepares the same player/queue/position if it was prepared previously.
4. Keeps a paused, restored IDLE queue unprepared until user playback intent.
5. At an experimental end-of-queue, releases the track before clearing the preference; service destruction releases the engine before scheduling mixer cleanup.
6. On track-to-track native-rate changes, uses the new advertised attributes without an unnecessary intermediate clear. Switching sink configurations flushes the previous sink so it cannot retain a live track.

A release timeout exposes an error and refuses to clear preferences while a track remains live. The cleanup coroutine has its own lifetime so Activity/service teardown does not immediately cancel it. It does not release Media3's AudioTracks itself.

Unsupported API/format, false setter results, differing readback, USB removal, AudioTrack failure or wrong route request a controlled return to the ordinary Android sink. Routing callbacks and periodic checks allow a short initial routing transition, then require the selected actual USB route. Preference changes are observed. Mode is not persisted or enabled on app launch; Library scans are not triggered by diagnostics.

An app cannot guarantee uninterrupted audio when the vendor audioserver itself dies. The new ordering remains to be checked against that device failure. This is why 96k and physical native-rate acceptance remain open.

## Exact code changes

Paths below are relative to `app/src/main/java/dev/kyeq/poc` unless stated otherwise.

| File | Change / reason |
|---|---|
| core/player/usb/UsbMixerModels.kt | Real formats/devices, strict advertised-format matching, attempt/history state |
| core/player/usb/UsbMixerController.kt | Public capability query, setter/readback/clear, routing observation, safe mixer lifecycle, fallback and JSON |
| core/player/usb/UsbMixerOutputEngine.kt | Public Media3 AudioTrack factory hook; ordinary/experimental sinks, actual-format negotiation and forwarding |
| feature/probe/UsbMixerViewModel.kt | Existing domain player commands and diagnostic StateFlows |
| feature/probe/UsbMixerScreen.kt | Hidden experiment screen, complete mixer list, actual formats/routes, manual DAC recording and JSON export |
| core/player/LocalPlaybackService.kt | Inject experimental output adapter; report source/route; preserve player/session/queue while changing output mode; release-before-clear |
| KyEqApplication.kt | Application-owned transient mixer controller |
| MainActivity.kt | Nested hidden USB diagnostic navigation |
| feature/probe/ProbeScreen.kt | Entry button to USB diagnostics; original diagnostics preserved |
| app/build.gradle.kts | VersionName 0.6.0-usb-mixer / versionCode 9, so this experiment is identifiable; toolchain/dependencies unchanged |
| app/src/test/.../UsbMixerSelectionTest.kt | Exact formats, DEFAULT versus BP, absence of invented support |
| app/src/androidTest/.../UsbMixerCapabilityTest.kt | Read-only hardware capability export |
| app/src/androidTest/.../UsbMixerPlaybackTest.kt | Explicit hardware-only matrix using cached real FLACs; restores prior queue/source, no rescanning |
| app/src/androidTest/.../UsbMixerDiagnosticsTest.kt | Missing-USB behavior, capability-gated screen and actual release barrier |
| tools/Test-UsbMixer.ps1 | Opt-in public-API capability/matrix runner; no uninstall/data wipe |
| tools/Test-LocalPlayer.ps1 | Exclude hardware-only playback test from normal emulator regressions |
| docs/PHASE6_USB_PREFERRED_MIXER.md, docs/evidence/phase6/*, README.md | Decision, measured evidence, limits and current milestone |

Hash audit of 31 pre-Phase-6 core files: only `LocalPlaybackService.kt` changed. AudioSessionManager, DP, native EQ, headroom, external MediaRepository, library/cache, player controller, persistence and AndroidPlaybackEngine are unchanged. Production player/System EQ presentation is unchanged.

## Build and verification

All build/cache/temp files remain on D. Final verification: **133 JVM tests, zero failures/errors; 32 emulator tests PASS; lint zero errors / 26 warnings; debug app and instrumentation APK builds PASS**. The emulator suite completed in 102.7 seconds. Regressions include the existing player, library, UI, folder-picker and persistence paths plus the new asynchronous-release barrier; they do not establish USB hardware support or audible correctness.

Commands used:

```powershell
& .\tools\Build-Poc.ps1 -Tasks @(':app:assembleDebug', ':app:assembleDebugAndroidTest', ':app:testDebugUnitTest', ':app:lintDebug')
& .\tools\Test-LocalPlayer.ps1 -EmulatorSerial 'emulator-5554'
```

Logs: `D:/kyEQ-build/verification/phase6-source/build-final.txt` and `emulator-final.txt`. Unit/lint reports: `D:/kyEQ-build/output/app/test-results/testDebugUnitTest` and `D:/kyEQ-build/output/app/reports/lint-results-debug.html`.

Hardware-specific playback instrumentation is excluded from normal test runs and was not repeated after the user's deferral. The release-ordering revision is not installed on the phone during gaming.

Delivery APK: `D:/kyEQ-build/output/kyEQ-0.6.0-usb-mixer-debug.apk`. This named artifact uses the existing Infinix debug certificate to allow a later `install -r` preserving app data. The raw CLI APK uses the other debug certificate; do not uninstall the phone app just to install it.

APK SHA-256: `63403D57C231EE1A17C950ECDAE1AC8A872EF082F13DBC93808F78C14097D482`. Signing certificate SHA-256: `99eb40c856d7fd185471010ac224efdb387fd708e96a54815ba2d2af43834e17`.

## Short physical test, when ready

1. Install the named APK as an update. Connect DC07 Pro firmly. Select the existing 44.1k/16 FLAC from Library and play through normal Android output; record the physical DAC display.
2. Long-press **kyEQ** → existing diagnostics → **USB preferred mixer**. Probe outputs, select the actual DC07 Pro. Confirm its current supported list and zero BIT_PERFECT entries.
3. Press **USB Native Rate · DEFAULT request**. Wait for the release transition. Verify source 44100, actual decoder and AudioTrack 44100, requested DEFAULT format exactly matching AudioTrack, set=true, matching preferred readback, actual DC07 route and advancing frames.
4. Read the physical DC07 display. Enter it under **DAC display · manual observation**, Record, then Export USB JSON. Only a physical **44.1k** reading completes the minimum native-rate success criterion.
5. Repeat with 48k and 96k/24 FLACs; export a separate report for each before changing track. Record any interruption or output switching. No long-duration/stress test is required yet.
6. Press **Normal Android output / clear request**. Confirm ordinary playback returns and clear result is shown. Reconnect/disconnect testing can follow separately; it is not required while the user is gaming.

If 44.1 still physically displays 48 despite accepted request/readback and confirmed USB route, capture the JSON and audio-policy log on that attempt before declaring the public API insufficient. If audioserver restarts again, stop experiments and record that vendor blocker for review. **Do not begin a custom USB driver automatically.**
