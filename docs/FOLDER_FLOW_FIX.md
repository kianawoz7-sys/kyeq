# Phase 5 folder picker flow correction

## Device evidence and limits

The connected Infinix X6739 reported `dev.kyeq.poc`, versionName `0.5.1-folders`, versionCode **8**. Its existing activity event log contains `ACTION_OPEN_DOCUMENT` launches, including one after the 16:43 installation. That is the individual-file action, not directory selection.

The installed APK's eleven DEX entries match the previously delivered folder APK. Inspection also confirms that its PlayerScreen contains both `OpenDocumentTree` and the separate `OpenMultipleDocuments` contract. The current source already used the tree contract for Add folder. Therefore the evidence does **not** establish a stale-code APK or an incorrectly implemented AndroidX tree contract. The user clarified that the problematic interaction was after **+ Add folder**; a repeat at 17:12 also logged `ACTION_OPEN_DOCUMENT`.

A subsequent controlled interaction on that same installed build opened Library → Music folders and observed kyEQ's manager first. Pressing the manager's **+ Add folder** at 17:19:30 produced **`ACTION_OPEN_DOCUMENT_TREE`**. On SD Card → Music, Android exposed an **enabled, clickable `GUNAKAN FOLDER INI`** directory-confirmation button (`android:id/button1`). This is the Indonesian version of **Use this folder**, positioned at the bottom of the picker. Files can remain visible while browsing; their presence alone does not identify the picker action. No file was selected and no tree permission was confirmed during the controlled device interaction. The picker was left open for the user.

The precise trigger of the earlier file action remains unconfirmed; the controlled Add interaction did not reproduce it. The correction isolates the manager's own tree launcher, eliminates its generic parent-launch callback and separates the entry from file importing. Do not describe this as proof that Android's tree API or OEM handler was broken. No phone APK was installed/removed, playback command sent or music file changed.

This correction makes the folder workflow unambiguous and tests the outgoing Android action from the actual production controls, rather than relying only on a picker-looking screen or a separately granted test URI.

## Resulting flow

1. Library's full-width **Music folders** button opens kyEQ's folder manager, without launching an Android activity.
2. The manager displays configured names/paths, counts, scan status/errors, subfolder options, Rescan, Remove and **+ Add folder**.
3. **MusicFoldersSheet owns its own remembered `ActivityResultContracts.OpenDocumentTree` launcher**. The **+ Add folder** button invokes it directly. The manager no longer accepts a general `onAdd: () -> Unit` callback from the parent that also owns file importing; instead it emits only a selected folder URI. Its outgoing action must be `ACTION_OPEN_DOCUMENT_TREE`, with no file MIME/category/multiple-file filter. Android provides directory navigation and **Use this folder** confirmation.
4. The result still passes through `PlayerViewModel.addFolder` to the unchanged `SafFolderReader.selection`: validate a directory/tree URI, call `takePersistableUriPermission` with read access, persist the root, then recursively scan on IO. The manager remains visible to show progress and the resulting count.
5. Rescan calls the repository using the existing root ID and persisted tree URI. Remove unindexes that root and never deletes music files or changes the queue.
6. **Import files** remains a separate button and `OpenMultipleDocuments` audio-file workflow. It is placed below the folder entry rather than alongside it.

One saveable `LibraryDestination` replaces independent library/folder booleans, so these sheets cannot be open together. Named callbacks explicitly distinguish management, selected-folder results and individual import. The tree contract is stable across manager recompositions; no folder launcher is shared with the parent's file workflow. Manager recreation, picker cancellation and return to Library are covered by UI tests.

Playback, queue, MediaSession, System EQ, DSP, source switching and storage/index implementations are unchanged. This is not Phase 6 work and adds no audio features.

## Why the version became 0.5.1

The earlier folder-scoping implementation manually changed **only the version declarations** in `app/build.gradle.kts` from:

```kotlin
versionCode = 7
versionName = "0.5.0-player"
```

to:

```kotlin
versionCode = 8
versionName = "0.5.1-folders"
```

That was the implementation's chosen identifier for the Phase 5 folder update; the user had not requested that particular version number. Android Studio, the SDK and `Build-Poc.ps1` did not choose or automatically increment it. This is verified against the pre-folder backup at `D:/kyEQ-build/backups/folder-library-before-20261010/app/build.gradle.kts`.

This correction **does not change versionName/versionCode again**, nor relabel the project as Phase 6. It produces a distinct artifact name, `D:/kyEQ-build/output/kyEQ-0.5.1-folder-flow-fix-debug.apk`, with a hash recorded after validation. Install it as an update without clearing data.

## Signing compatibility for the current Infinix

The installed APK uses Android Studio's existing debug certificate (`99eb40c8…43834e17`). The build script's separate D-drive debug keystore uses `22fe2f80…85dc573`; an APK signed by that second key cannot update this installed package while preserving its data.

The named **folder-flow-fix** artifact is therefore signed with the matching, already-existing Studio debug key, copied to `D:/kyEQ-build/android-user-home/folder-flow-update-debug.keystore`. The existing CLI key is retained. No key was generated or installed on C, and the phone was not uninstalled/reset. Signature verification confirms the named APK matches the installed certificate; all eleven DEX entries and AndroidManifest are identical to the APK used for the final tests.

Use the named update artifact for this phone. The raw `app/outputs/apk/debug/app-debug.apk` produced by `Build-Poc.ps1` retains its usual CLI signing key; this correction does not alter Gradle signing configuration or unrelated projects. Android Studio's existing key remains unchanged.

## Exact files changed in this correction

| File | Reason |
|---|---|
| `app/src/main/java/dev/kyeq/poc/feature/player/PlayerScreen.kt` | One saveable library destination; explicit named callbacks; parent retains only individual importing and consumes selected-folder URIs; full-width folder-manager entry and separate import button/test tags. |
| `app/src/main/java/dev/kyeq/poc/feature/player/MusicFoldersSheet.kt` | Own fixed, remembered OpenDocumentTree launcher called directly by Add folder, replacing a generic parent launch callback; empty-state directory-confirmation instructions. Existing root controls and scan display remain. |
| `app/src/androidTest/java/dev/kyeq/poc/feature/player/FolderPickerFlowTest.kt` (new) | Observe actual outgoing intents; require manager-first/tree-only Add; cover cancellation/recreation/back and separate multiple-file import. |
| `app/src/androidTest/java/dev/kyeq/poc/feature/player/FolderLibraryIntegrationTest.kt` | Assert that management/Rescan/Remove launch no picker; assert production Add's tree action, real persisted grant and returned manager/count. |
| `docs/FOLDER_FLOW_FIX.md` (new) | Device evidence, scope, exact change list, version audit and validation/smoke procedure. |
| `docs/FOLDER_LIBRARY.md` | Link the current correction and distinguish the original 0.5.1 validation from this follow-up. |
| `README.md` | Point to the corrected artifact, flow and audit/validation. |

No source files were deleted. App Gradle/version, manifest, ViewModel, repositories and audio/player infrastructure are not changed in this correction. Build caches, APKs, backups and emulator data remain on D.

## Validation

| Check | Final result |
|---|---|
| Debug app/test APK build | PASS; final main/test Kotlin compilation ran with incremental compilation and build cache disabled. |
| JVM suite | **117 tests, 0 failures/errors**, including the unchanged audio/player tests. |
| Full emulator UI/integration suite | **24 tests PASS**, including 3 new outgoing-intent flow tests, 10 folder integration tests, existing local-player/queue and System EQ presentation checks. |
| Separate process restart | **2 proofs PASS** with the simulated legacy READ_MEDIA_AUDIO grant revoked: prepare folder options, force-stop, then restore persisted SAF tree read access, recursion option and scoped index in a fresh process. |
| Lint | **0 errors, 25 existing warnings**. |
| Infrastructure preservation | **17/17** protected audio/media/playback hashes match; exactly **7** source/document files added/modified and **0** deleted. |
| Real Infinix UI observation | Original installed build's controlled Add produced TREE; enabled **GUNAKAN FOLDER INI** confirmed at SD Card → Music. No device grant/scan or corrected-APK installation was performed by the agent. Earlier file-action trigger remains unconfirmed. |
| Named update APK | Valid signature matching the installed certificate; all 12 code/manifest entries match the tested APK. |

Final APK SHA-256: `969C4194553C6423B7997E8184FAC6201204C7FA26F58D849A4960B3747311CE`.

Logs/evidence are under `D:/kyEQ-build/output`: `folder-flow-final-instrumentation.txt`, `folder-flow-process-prepare.txt`, `folder-flow-process-restore.txt`, `folder-flow-device-evidence.json`. Full JVM/lint reports remain under `app/reports` in that output directory.

The first focused run exposed an incorrect test assertion about OpenMultipleDocuments' OPENABLE category, corrected against the pinned AndroidX source. Its real-picker confirmation was also blocked by an emulator System UI ANR during concurrent build load; the emulator was restarted. The final 24-test run and restart proofs above passed on the final code. No production workaround was added for either test-environment issue.

Hardware directory confirmation, persisted scan and the corrected APK still need the following user smoke test; controlled observation of the original tree picker is not a claim that the earlier failure's cause was proven.

## Short device smoke test

1. Install `kyEQ-0.5.1-folder-flow-fix-debug.apk` over the current build, keeping app data.
2. Player → Library → **Music folders**. Expect a kyEQ manager first, with the stored roots and controls; no Android picker yet.
3. **+ Add folder** → SD Card → Music → **Use this folder** (localized by Android) → approve access. Expect kyEQ's manager, Scanning, then a real track count.
4. Tap **Rescan**. Expect progress/count refresh without any picker. Restart kyEQ and repeat; the tree permission/root must remain available.
5. **Remove**. Expect only that root's index to disappear; confirm the original files remain on the card. Existing queue references are retained.
6. Return to Library → **Import files**. Only this action should permit selecting individual audio files.

If a picker still allows selecting files from **+ Add folder**, record which button was pressed and capture the outgoing intent action; do not work around the failure by treating file URIs as library trees.
