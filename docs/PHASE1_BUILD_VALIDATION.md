# Focused Phase 1B build validation
Version: 0.2.1-phase1b (versionCode 3), package dev.kyeq.poc, API 29+.
Scope: Spotify/internal first proof; DP is explicit/experimental and native remains the default.

Validation: :app:assembleDebug PASS; :app:testDebugUnitTest PASS (29 tests, zero failures/errors/skips); :app:lintDebug PASS (0 errors, 6 existing warnings).
Test coverage: 8 original native/session tests, 15 DP parameter/failure/headroom tests, 3 backend-switch tests, 3 comparison identity/matched-flat association tests.
SHA-256: 57A18EFF3ACD3C64C98EF564E065C40226603A07376DC57681735DD2889E2D49
Core OPEN/CLOSE receiver, broadcast registration, session acceptance and destruction/release code were compared and remain unchanged. Active-player switching differs only in diagnostic log wording.
All runtime/build caches, temporary files, SDK and APK outputs continue on D:. Source remains in the original workspace.
APK: D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk
Previous source/APK backup: D:\kyEQ-build\backups\phase1-before-focused-proof-20261003-184740

Changes:
- ten isolated +6 dB controls; one range at a time, others zero;
- DP input gain -9 dB; Matched Flat keeps it and enables processing;
- separate DP Bypass and native/DP selection;
- actual DP architecture/channel/band/cutoff/gain/UUID diagnostic readback, including historical readback on failure;
- JSON schema 3 links manual per-range results to the selected boost and observed configuration;
- comparison identity invalidates stale sessions/backend/player/output context;
- PEQ data models/operations and mixed-vector UI removed; abstraction remains backend-independent;
- no production UI, new DSP dependency, network/cloud/capture or physical automation.

The user will perform the first listening test manually. No APK installation or new physical audible/route verification is performed in this iteration. Stop after receiving Spotify/internal JSON and listening results, for review.
