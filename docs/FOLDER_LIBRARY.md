# Folder-scoped local library

Version: `0.5.1-folders`, versionCode 8. The user's selected-folder direction supersedes Phase 5's whole-device MediaStore discovery. The player, queue, MediaSession, output/DSP adapters and System EQ remain the existing implementations.

Follow-up: [Folder picker flow correction and version audit](FOLDER_FLOW_FIX.md). Music folders opens kyEQ management first; only + Add folder opens Android's tree picker. Import files is a separate workflow. The original validation below predates this follow-up.

Current performance/lifecycle follow-up: [Persistent library and incremental rescan](LIBRARY_CACHE_FIX.md). The library now loads its SQLite index without startup/resume scans; only initial Add, explicit Rescan/Refresh or a recursion-option change requests traversal. The validation section below records the original folder milestone.

## Source ownership

```text
Library → Music folders → Add folder
    → ActivityResultContracts.OpenDocumentTree / ACTION_OPEN_DOCUMENT_TREE
    → read-only persistable tree grant
    → MusicFolderStore (local DataStore: tree URI, stable ID, name/path, recursion option)
    → LibraryIndexStore (app-private SQLite metadata/signatures)
    → explicit scan → SafFolderReader → MusicFolderScanner → AudioMetadataReader for new/changed files only (Dispatchers.IO)
    → AndroidLibraryRepository / LibraryState → PlayerViewModel → existing Library sheet
```

New installs start with no implicit folders and no device-wide songs. Only configured trees and explicitly imported individual files contribute to Songs, Albums, Artists and Folders. There is no MediaStore enumeration or content observer in the library. The previous broad read permissions remain declared solely to preserve **already-granted legacy MediaStore queue URIs on upgrade**. The current UI never requests these permissions. New folder/file selections use SAF; neither a new whole-device permission nor all-files access is needed. This is not a queue migration and does not modify existing playback state.

Each folder retains its own count, scan state, error message and last-scan time. Recursion defaults on and persists per folder. Remove unindexes the source; it never deletes music files or edits the playback queue. Its read grant is retained because an existing queue or individual import can still reference that tree. Re-selecting an inaccessible tree can restore permission. Unavailable storage retains the last cached index with a visible access error; a successful scan reconciles deleted files.

The registry, explicit imports and folder index persist locally. Startup and resume read the cache without scanning. Refresh queues configured roots and reloads the saved individual-import registry; Rescan enumerates only its root and compares size/time/name/type signatures. Unchanged documents reuse metadata/artwork, changed/new documents are probed, and missing documents are unindexed. Recursion changes reuse the existing signatures. One worker serializes roots, duplicate requests coalesce, and Remove cancels only its root and invalidates late results.

Identity is the provider authority plus opaque SAF document ID, independent of the selected tree URI. Parent/child selections therefore contribute one entry per document. Equal titles/artists do not imply duplicate files. A copy with another document ID remains a separate file. Android providers that deliberately assign different document IDs to the same physical file cannot always be reconciled without stronger provider guarantees.

## Audio selection and metadata

Traversal skips dot files/directories, virtual documents, System Volume Information, $RECYCLE.BIN and lost+found. A known audio MIME or supported extension selects candidates; MediaExtractor must then find a supported audio stream, with no video stream. A text file renamed `.mp3` is not indexed. Audio formats remain the existing platform-decoder formats: FLAC, WAV, MP3, AAC/M4A, ALAC, Vorbis and Opus where the device supports them. A supported-looking extension alone is insufficient. No minimum-duration music filter exists; unknown duration and very short valid tracks are allowed.

Metadata/artwork/container/header probing runs on Dispatchers.IO, only for a new or changed signature. Unchanged files are not opened or probed, including rejected audio candidates. Cover content contributes to its cache filename, so replacement artwork gets a new URI. Source rate/depth are only shown when known; decoder PCM is not source depth. The library does not construct effects, reattach sessions or change playback output.

## Important files

- `core/player/MusicFolders.kt`: folder models, bounded registry codec, traversal, filtering, identity and merge rules.
- `core/player/MusicFolderStore.kt`: independent local folder configuration.
- `core/player/LibraryIndexStore.kt`: durable song/signature cache, last scan time and atomic incremental updates.
- `core/player/SafFolderReader.kt`: Android document queries and persisted read permission.
- `core/player/AudioMetadataReader.kt`: extracted existing metadata/header probing, fresh-index validation and cover refresh.
- `core/player/LibraryRepository.kt`: serialized source edits, per-folder scans and scoped library snapshots.
- `core/player/PlayerModels.kt`: library source/scan state only; playback models remain unchanged.
- `feature/player/PlayerViewModel.kt`, `PlayerScreen.kt`, `MusicFoldersSheet.kt`: domain actions, Android picker and folder management in the existing theme.
- `MusicFolderTest`, `FolderLibraryIntegrationTest`, `FolderRestartTest`, `SafTestFolders`: traversal/provider identity, real SAF grants/UI, and separate-process persistence proof.
- `tools/Generate-FolderFixtures.py`, `Test-FolderLibrary.ps1`: synthetic fixture preparation and dedicated emulator regression runner.

## API/provider limits

Internal and removable storage work when Android grants the selected tree. Android 11+ restricts selection of internal/SD roots, Download root, Android/data and Android/obb. Choose a music subfolder instead. These are platform restrictions, not reasons to request all-files access. See [Android SAF documentation](https://developer.android.com/training/data-storage/shared/documents-files).

Moving/deleting a tree, revoking a grant or unmounting a card can invalidate access. Large trees still require enumeration on an explicit rescan, but unchanged audio is not opened. Providers with unknown size or unreliable/null/zero modified time require conservative reprobes on manual rescan. Cache entries from an older installation need one manual Rescan because earlier builds persisted configuration only. Platform container/codec and SAF-provider differences remain OEM dependent. Physical SD-card timing and Infinix playback routes require manual validation.

## Short device test

1. Install the update without clearing app data. Open Player → Library → Music folders → Add folder. Pick a music subfolder and approve Android's read access. Confirm its readable path/count and Songs/Albums/Artists/Folders.
2. Include a nested album, a short valid track and a text file named `fake.mp3`. Audio should appear, the fake file and hidden folders should not. Turn Scan subfolders off/on and check membership.
3. Add the nested album separately: overlapping files should appear once. Remove the parent: only the explicitly selected child and individual imports should remain.
4. Add/remove a file and edit a title/cover using another app. Rescan; check the updated snapshot. Play a song, then Remove its source: library entries disappear, physical files and the existing queue/playback remain.
5. Close/restart kyEQ. Folder permissions and recursion options should survive, with no request for device-wide media access. Test an SD-card folder, eject/reinsert the card, and rescan; expect a visible error while unavailable and recovery when accessible.
6. Check seek/queue/background controls, then Spotify and YouTube Music in System EQ mode. This folder change must not affect their proven session path.

Run `tools/Test-FolderLibrary.ps1` only on the dedicated emulator with the existing synthetic player fixtures/dependencies prepared. It builds/tests/lints, exercises the real system picker, and runs separate force-stop restoration proofs. Generated files, caches and APKs stay on D.

## Validation and artifacts — 2026-10-10

| Check | Result |
|---|---|
| Final JVM suite | **117 tests, 0 failures/errors**; existing audio tests plus 19 folder policy/identity/traversal/persistence tests |
| Full emulator instrumentation | **21 tests PASS**: 6 existing System EQ presentation/capability tests, 10 folder integration tests, 4 real local-player tests, 1 queue restoration |
| Separate force-stop proofs | Player queue restores paused; folder read permission, recursion OFF and scoped index survive a fresh process |
| Final presentation adjustment | 2 affected folder-management/picker UI tests PASS after reserving footer space and opening the sheet fully; final screenshot confirms Done and the non-deletion explanation are visible |
| Final registry size guard | JVM oversized-provider payload regression PASS; separate folder prepare/restore proofs repeated successfully |
| Build / lint | Debug APK PASS; lint **0 errors, 25 warnings** (pinned dependency/target notices, KTX suggestions, existing exported-service/backup attributes) |
| Protected infrastructure | SHA-256 comparison: **17/17 unchanged** — 11 audio files, 2 external-media files, playback engine/service/controller/persistence |

Real picker tests cover scoped discovery with unselected music elsewhere, recursive membership, overlapping trees, stable IDs, fake MP3 rejection, 100 ms WAV acceptance, real tag/cover replacement, addition/deletion, permission revocation/reselection, UI Add folder result persistence, explicit file import and deduplication, rapid rescan/remove commands, and removal while playing. The legacy queue proof creates an actual MediaStore fixture, grants the old read permission, plays the old URI, and confirms it does not leak into the scoped library. The host revokes that simulated permission before the separate SAF restoration proofs.

One initial legacy-fixture test failed because its MediaStore row had not been created; the fixture setup now explicitly indexes that one synthetic file with Android's scanner. The corrected test and final suite passed. This scanner call exists only in instrumentation setup; production library code never calls it or enumerates MediaStore.

Environment: Android 16/API 36 x86_64 dedicated emulator, no audible hardware verification. Nine existing synthetic decoder fixtures played through the new selected-folder path. Tests ran only on the emulator; the connected Infinix was not modified. Physical removable SD storage and Infinix route acceptance remain manual.

- Final APK: `D:\kyEQ-build\output\kyEQ-0.5.1-folders-debug.apk` (35,519,211 bytes).
- Final SHA-256: `B0D904EDBB450D577FCCFA638DB7896A42F2773A247660258718F5CB8E81AA7D`.
- JVM report: `D:\kyEQ-build\output\app\reports\tests\testDebugUnitTest\index.html`.
- Lint: `D:\kyEQ-build\output\app\reports\lint-results-debug.html`.
- Full suite: `D:\kyEQ-build\output\phase5-instrumentation.txt` (21 tests).
- Fresh-process logs: `folders-player-process-restore.txt`, `folders-process-prepare.txt`, `folders-process-restore.txt` in the D output folder.
- Final sheet checks: `D:\kyEQ-build\output\folder-sheet-final.txt`.
- Screenshot: `D:\kyEQ-build\output\music-folders.png`.
- Backup/protected hashes: `D:\kyEQ-build\backups\folder-library-before-20261010`.
