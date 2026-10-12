# Phase 5 — build and validation

> Historical 0.5.0 evidence. Current selected-folder behavior and 0.5.1 validation are documented in [Folder library](FOLDER_LIBRARY.md).

Date: 2026-10-10. Version `0.5.0-player`, code 7, app ID `dev.kyeq.poc`.

## Final results

| Check | Result |
|---|---|
| JVM unit suite | **98 tests, 0 failures, 0 errors**; includes all existing audio/session/headroom/slider persistence tests and 17 player/library/metadata/persistence tests |
| Full dedicated emulator instrumentation | **11 tests PASS**: 2 existing production integration, 4 existing visual/accessibility/capability, 4 new real local-player integration, 1 queue restoration |
| Separate restoration after host `am force-stop` | **1 test PASS** on a new app process; queue/index/position/shuffle/repeat restored paused |
| `:app:lintDebug` | PASS, 0 errors, 20 warnings |
| `:app:assembleDebug` | PASS |
| `:app:assembleDebugAndroidTest` | PASS |
| Existing system audio file hashes | **All 11 `core/audio/*.kt` files unchanged** from the pre-Phase-5 backup |
| Packaged APK permissions | No INTERNET permission; Media3 adds ACCESS_NETWORK_STATE for its platform network observer |

Lint warnings include newer dependency/target versions, compatibility backup attributes, KTX suggestions and the intentionally exported MediaSessionService. Controller connection is restricted to this app or Android-trusted controllers. The stack/toolchain was pinned instead of migrating the frozen audio project during this phase. No Play Store release/compliance validation is claimed.

## Emulator proof boundary

Dedicated emulator `kyEQ_Phase3`, `emulator-5554`, Android **16 / API 36**, x86_64. The emulator was started without an audio device/window; tests prove decoding/player progress and service behavior, not audible output. No real handset was connected or modified during this phase.

Nine generated files under `Music/kyEQ-Proof/` played successfully: PCM WAV 44.1/16, MP3, FLAC 44.1/16, FLAC 44.1/24, FLAC 48/16, AAC/M4A, ALAC/M4A, Ogg Vorbis and Ogg Opus. See `D:\kyEQ-build\output\phase5-decoder-results.txt`. ALAC on this emulator does not establish a decoder on the Infinix or every API 29+ device.

Real MediaStore indexing, album/folder browsing, embedded cover extraction, FLAC source depth, seek, next/previous, queue append/remove/select, shuffle/repeat configuration, source switching, Activity recreation, background playback, notification creation and platform MediaSession Play/Pause are exercised. The separate force-stop test checks durable state without unexpected autoplay.

Visual inspection caught FLAC being mislabeled WAV when Android's extractor reported decoded raw PCM. `SourceMetadata.codecMime` now retains the source MIME/container when the extractor reports `audio/raw`. A JVM regression and real-fixture format assertion cover it; the final screenshot correctly says FLAC. Decoder output encoding never supplies a source bit-depth claim.

Physical Infinix screen-off/lock-screen/headset controls, Bluetooth/DC07 Pro routes, codec differences and Spotify/YouTube Music coexistence remain the user's manual acceptance test. Existing System EQ physical route validation is historical; it has not been re-claimed as a Phase 5 device result. Gapless accuracy/output fidelity/latency are unmeasured.

## Artifacts

- Final update APK: `D:\kyEQ-build\output\kyEQ-0.5.0-player-debug.apk`
- Standard Gradle APK: `D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk`
- APK SHA-256: `B8283E001F59159CBF5563DE84FE4AC475D641EFF98DAFC90400404298CEB377`
- Instrumentation log: `D:\kyEQ-build\output\phase5-instrumentation.txt`
- Fresh-process test: `D:\kyEQ-build\output\phase5-process-restore.txt`
- JVM report: `D:\kyEQ-build\output\app\reports\tests\testDebugUnitTest\index.html`
- Lint report: `D:\kyEQ-build\output\app\reports\lint-results-debug.html`
- Real fixture screenshots: `D:\kyEQ-build\output\phase5-screenshots\local-now-playing.png`, `local-library-folder.png`
- Pre-change backup: `D:\kyEQ-build\backups\phase5-before-20261010`

SDK, build/dependency/pip caches, fixture encoder, emulator data and generated APKs stay on D. The existing workspace source remains at its original location.

## Reproduce

Run `tools/Build-Poc.ps1 -Tasks ':app:testDebugUnitTest',':app:lintDebug',':app:assembleDebug',':app:assembleDebugAndroidTest'` from PowerShell. SDK/JDK defaults match this laptop's D-drive setup.

Generate synthetic files with `tools/Generate-PlayerFixtures.py` using the existing Python runtime plus imageio-ffmpeg installed at `D:\kyEQ-build\verification\python`. Push them to the dedicated emulator's `Music/kyEQ-Proof/` and invoke Android media scanning. Then run `tools/Test-LocalPlayer.ps1`. It only accepts emulator serials and must not be used against the user's real music/settings.

The device procedure is [PHASE5_SMOKE_TEST.md](PHASE5_SMOKE_TEST.md). This work stops at Local Player Core.
