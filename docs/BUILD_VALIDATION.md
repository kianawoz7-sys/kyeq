# Build validation — 2026-10-03

- APK: D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk
- APK SHA-256: 5f1fb0b81c6bf92f9fb79ebcd3d4de867d0b64a0066889e23e3bc8770841cba2
- assembleDebug: PASS
- testDebugUnitTest: PASS — 8 tests, 0 failures, 0 errors (before the final backup-rule-only manifest change).
- lintDebug: PASS — see D:\kyEQ-build\output\app\reports\lint-results-debug.txt for remaining advisory warnings.
- Dependencies, SDK, JDK, caches, temporary files, debug signing key, and build output are on drive D.
- Existing Android SDK and Android Studio JDK were reused; no new SDK/JDK was installed.
- Physical device test: NOT RUN. ADB reported no connected devices; the user requested an APK to test later.
- Spotify / YouTube Music / Apple Music / TIDAL / UAPP audible processing: NOT TESTED.
- Audio feasibility gate remains open. The APK exposes native session attachment and parameter operations; only a physical listening or measurement test can demonstrate third-party output changes.

Reports:
- D:\kyEQ-build\output\app\reports\tests\testDebugUnitTest\index.html
- D:\kyEQ-build\output\app\reports\lint-results-debug.html