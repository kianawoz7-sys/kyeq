# kyEQ Phase 2 build validation

## Artifact

- Version: 0.3.0-foundation, version code 4
- Package: dev.kyeq.poc (updates the existing debug prototype)
- APK: D:/kyEQ-build/output/app/outputs/apk/debug/app-debug.apk
- Size: 26,841,109 bytes
- SHA-256: 94651E3966DB6EF03D09285391F5551319D4DF62A57AD1A672C8D13F4CBB6A1F
- minSdk 29; compileSdk/targetSdk 35; Kotlin/JVM target 17
- Built APK metadata verified using the installed SDK aapt
- No INTERNET permission in the merged APK

Run the existing tools/Build-Poc.ps1. Its final build completed successfully in 29 seconds with :app:assembleDebug, :app:testDebugUnitTest and :app:lintDebug.

## Automated checks

58 unit tests: zero failures, errors or skipped tests. They are deterministic host tests, including real production engine classes through injected Android-effect ports; they do not prove the foreign player's audible output.

| Suite | Tests | Coverage |
|---|---:|---|
| DynamicsAudioEngineTest | 15 | Existing DP architecture/control, per-channel cutoff/gain/input readback, partial failures, enable/release, isolated proof |
| SessionEqualizerEngineTest | 8 | Existing native band count/control/neutral release and lifecycle guards |
| SelectableAudioEngineTest | 3 | Preserved Phase 1 selector regression fixture, kept outside production |
| GraphicComparisonTest | 3 | Hidden diagnostic matched-flat/bypass/context validity |
| ProductionAudioFoundationTest | 18 | DP preference and truthful fallback; failed factories and malformed capabilities; positive IDs/UAPP; ownership/stale CLOSE/player switching/restart; transient metadata versus controller disappearance; failed-session recovery; saved gain/headroom/bypass apply; separate native layout; no DSP rewrite on preset rename; diagnostic exit restore |
| ProductionEngineIntegrationTest | 2 | Session manager with production DP/native engines, two-channel readback/input-before-boost, rejected nonzero OEM write falls back without ten-to-five mapping |
| GraphicAndPresetsTest | 7 | Product bounds/finite values, maximum-boost headroom, preset rules and CRUD, Unicode persistence/schema recovery, truthful PEQ/route flags |
| FoundationRepositoryTest | 2 | Actual Preferences DataStore file recreated after process-scope restart, CRUD/state persistence and rejected update preserves committed data |

Lint: 0 errors, 7 warnings:
- One OldTargetApi advisory for the retained targetSdk 35.
- Five GradleDependency advisories for newer optional library releases.
- One DataExtractionRules advisory concerning older Android backup rules; allowBackup=false remains set.

No release target-SDK/Play Store submission certification is implied. The validated toolchain was retained instead of combining the audio refactor with a major dependency upgrade.

## Storage locations

The build script keeps the SDK/JDK, downloaded dependencies, Gradle/cache, test temporary files and generated APK on D. Source remains in the existing C:/Users/Lenovo/Documents/Portofolio/KyEQ workspace.

Pre-change source and Phase 1 APK backup:
D:/kyEQ-build/backups/phase2-before-foundation-20261003-231805

Device evidence and exports are supplied later by the user; no physical route/audio test was run for this Phase 2 APK by Codex. Historical user-reported Phase 1 passes are separate in [COMPATIBILITY_MATRIX.md](COMPATIBILITY_MATRIX.md). Follow [PHASE2_SMOKE_TEST.md](PHASE2_SMOKE_TEST.md) before treating the refactored orchestration as physically verified.
