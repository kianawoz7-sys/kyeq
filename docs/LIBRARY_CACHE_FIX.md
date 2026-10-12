# Persistent library and incremental rescan

The folder library is cache-first. Opening kyEQ, resuming an Activity, opening a sheet, recreating a ViewModel or collecting StateFlow does not request a scan. This pass changes only library indexing/lifecycle and the folder's status text. Playback, MediaSession, System EQ, DSP and output engines retain their existing implementations.

## Root cause

`AndroidLibraryRepository.init` previously loaded only folder configuration, then immediately called `startScan(all roots, refreshImports=true)`. `PlayerScreen` also called `PlayerViewModel.refreshIfIdle()` on every `ON_RESUME`, which led back to `scanIfIdle()` and a full refresh. There was no durable song/signature index: `indexed` was an in-memory map. Every candidate then called `SafFolderReader.audio()` → `AudioMetadataReader.index()` with refresh enabled, repeating retriever metadata/embedded-picture extraction, extractor probing and bounded header parsing.

The command actor also cancelled/joined the active scan before **every** request. Repeated Rescan/Refresh presses could restart expensive work. Counts reset to zero during rescans, and access failures removed the in-memory snapshot.

## Resulting flow

```text
Application starts
  → read configured roots (existing DataStore)
  → read indexed metadata/signatures/status (app-private SQLite)
  → publish LibraryState
  → no filesystem/provider traversal

Initial Add / explicit Rescan / explicit Refresh / recursion change
  → reserve root in RootScanQueue; ignore duplicate queued/active requests
  → one child query per visited directory, with identity/name/type/flags/size/mtime projection
  → compare FileSignature with persisted IndexedAudioFile
  → unchanged: reuse metadata/artwork; update URI/path from query data only
  → new/changed: AudioMetadataReader.index() on IO
  → missing: delete only that root's index row
  → atomic SQLite delta transaction + last-scanned time
  → publish updated library; existing playback queue remains independent
```

SQLite stores source-document signatures, every existing `LocalSong` metadata field, cached artwork URI, last scan time, recursion configuration for that snapshot and access errors. Negative entries cache audio-looking files rejected by actual container probing. They are not library songs and are rechecked when their signature changes. No new persistence dependency is needed; `SQLiteOpenHelper` uses the platform database and WAL.

Unchanged rows are not rewritten. The root uses insert-or-update rather than `REPLACE`, which would cascade-delete unchanged rows. Removing a root deletes only its app-private rows, retains read grants, and leaves files and queues alone. Query cancellation uses `CancellationSignal`; every result carries a generation token so cancelled/removed scans cannot republish an old root. A failed root/directory query keeps the previous cached entries with an error instead of interpreting inaccessible storage as deleted files.

The UI retains its layout. An indexed root shows its existing track count and “Up to date”; a requested scan keeps that count while showing “Scanning…”. Initial scans may show growing counts. “Last scanned” uses the device locale/time. Roots configured before this update need one manual Rescan to create the database; older builds did not persist the index. This migration does not automatically traverse those roots.

## Files changed

| File | Change |
|---|---|
| `core/player/LibraryIndexStore.kt` (new) | SQLite metadata/signature index, delta transactions, persisted scan/error state |
| `core/player/MusicFolders.kt` | File signatures, cached candidates, incremental traversal/statistics, duplicate-root scan queue |
| `core/player/SafFolderReader.kt` | Batch size/mtime projection, cancellable queries, cached URI/path rebinding |
| `core/player/LibraryRepository.kt` | Cache-only initialization; actor-owned registry, coalesced scans, safe root cancellation/results, non-destructive cache retention |
| `core/player/PlayerModels.kt` | Library cache-load/scan counters for verification; playback models/behavior unchanged |
| `core/player/AudioMetadataReader.kt` | Comment clarifies new/changed-only index callers; probing behavior unchanged |
| `feature/player/PlayerViewModel.kt`, `PlayerScreen.kt` | Remove resume-triggered `refreshIfIdle`; retain player connection behavior |
| `feature/player/MusicFoldersSheet.kt` | Last-scanned timestamp and honest “Rescan needed” state, existing layout |
| `IncrementalFolderScanTest.kt` (new) | 120-document reuse/add/change/delete, unknown signatures, negative cache, failures, cancellation, coalescing |
| `LibraryIndexStoreTest.kt` (new) | Actual SQLite reopen, complete metadata, delta/no-change commits, failure retention and per-root removal |
| `LibraryScanPerformanceTest.kt` (new) | Actual 120-song SAF/metadata/artwork benchmark, no lifecycle scans, duplicate requests and cancellation |
| `LibraryCacheRestartTest.kt` (new) | Separate-process persistent-cache restore with zero scans |
| `FolderLibraryIntegrationTest.kt` | Access-loss assertion now expects cached tracks retained with error |
| `tools/Generate-LibraryCacheFixtures.py`, `Test-LibraryCache.ps1` (new) | D-only synthetic 120-file fixture, measured proofs and JSON report |
| `tools/Test-LocalPlayer.ps1` | Separate stateful benchmark/restart proofs from the general regression suite |
| `README.md`, `docs/FOLDER_LIBRARY.md`, this report | Current behavior, evidence, limitations and reproduction |

No version/build configuration, permissions, folder picker contract or decoder dependency changes. Version remains `0.5.1-folders` / code `8`; the delivery APK has a distinct filename.

## Validation

Measurements are emulator evidence, not Infinix hardware timing: Android 16/API 36 x86_64. The fixture contains 120 distinct real MP3 documents with embedded artwork in three album subfolders; all files stay in a dedicated test tree. The instrumentation guards against real-device fixture mutations.

| Final measured case | Scanner/cache time | Request to published state | Expensive file probes | Result |
|---|---:|---:|---:|---|
| Initial 120-track scan | 3,317 ms | Picker time excluded | 120 | 120 songs, four child queries |
| Cold cache load after force-stop | 344 ms | Activity cold start separately: 1,154 ms | 0; **zero scans started** | 120 persisted songs and unchanged last-scan time |
| No-change Rescan | 89 ms | 96 ms | 0 | 120 reused candidates |
| Add one file | 131 ms | 146 ms | 1 | 121 songs; original 120 metadata/artwork entries unchanged |
| Modify one file | 109 ms | 114 ms | 1 | Updated title/artist/artwork; other 120 reused |
| Delete one file | 91 ms | 106 ms | 0 | Only that index row removed; playback queue unchanged |

Rescans use four child queries for this fixture (one per directory), plus the root query. Scanner time excludes the final SQLite/publication overhead; the request-to-state column includes it. A previous complete run measured cold cache load 149 ms and Activity start 1,350 ms, illustrating normal emulator variability. These are observed timings, not a device-independent latency guarantee.

**Final checks:**

- 130 JVM tests, zero failures/errors, including the existing audio-engine suite and 13 incremental-cache tests.
- 28-test complete Android regression suite PASS: folder manager/tree picker/import separation, recursive/overlapping roots, metadata/artwork changes, grant loss/reselection, removal while playing, local decoder/queue/source behavior, persisted presets/diagnostics/native fallback presentation, and SQLite index tests.
- Two 120-file performance/lifecycle tests PASS. Forty Rescan + Refresh pairs during an active initial scan produced exactly one scan; cancellation/removal prevented a late result or database row from restoring the root.
- Cache prepare + force-stop + cold restore PASS in separate processes. Opening the manager/recreating the Activity kept `startedScans = 0` and preserved last-scan time.
- Existing folder prepare/restore and separate player queue restore PASS. In total, 34 distinct Android test methods passed across the main suite and isolated proofs.
- Debug app/test APK builds PASS. Lint: zero errors, 26 warnings (25 baseline warnings plus the SQLite transaction KTX suggestion).
- 17/17 protected audio/media/playback source hashes unchanged. No physical Infinix files, playback, installation or app data were modified.

Evidence: `D:/kyEQ-build/output/library-cache-benchmarks.json`, `library-incremental-performance.txt`, `library-index-store-tests.txt`, `library-cache-process-prepare.txt`, `library-cache-process-restore.txt`, `library-cold-activity-start.txt`, `phase5-instrumentation.txt`, and `folders-process-prepare.txt` / `folders-process-restore.txt`. JVM/lint reports remain under `D:/kyEQ-build/output/app/reports`. The baseline snapshot is `D:/kyEQ-build/backups/incremental-library-before-20261010`.

The queue proof waits for the new enqueue to complete before comparing queue contents, including repeated runs where that fixture is already queued.

**Delivery APK:** `D:/kyEQ-build/output/kyEQ-0.5.1-library-cache-debug.apk` (35,139,422 bytes). SHA-256 `3B5129DC37C3CBC84AE8E0C4566F150AED8A598B12B02357BE9F3E6218FAE075`. Its certificate SHA-256 is `99eb40c856d7fd185471010ac224efdb387fd708e96a54815ba2d2af43834e17`, the existing Android Studio key matching the audited Infinix installation. The raw CLI APK uses the different CLI debug key; install the named delivery APK to update that installation without clearing data. Signing changes no DEX/manifest content.

Run `tools/Test-LibraryCache.ps1` with the dedicated emulator running and the existing synthetic player fixtures prepared. It runs database tests, incremental/live-UI proofs, and prepare/force-stop/cold-restore instrumentation in separate processes. `library-cache-benchmarks.json` and raw logs are written under `D:/kyEQ-build/output`. Android `am start -W` separately reports cold Activity startup, which includes rendering/service work and should not be confused with the database-load time.

## Limits

- Manual Rescan still enumerates allowed directories to find additions/deletions. It avoids unchanged audio streams, not the lightweight provider traversal.
- Size and modified time must be known, and modified time positive, to reuse a signature safely. Some providers lack these fields; those candidates are reprobed on an explicit rescan. [Android document columns](https://developer.android.com/reference/android/provider/DocumentsContract.Document#COLUMN_LAST_MODIFIED) define provider metadata and unknown sizes; queries use an explicit projection and [cancellation support](https://developer.android.com/reference/android/content/ContentResolver#query(android.net.Uri,%20java.lang.String[],%20java.lang.String,%20java.lang.String[],%20java.lang.String,%20android.os.CancellationSignal)).
- Edits deliberately preserving document identity, size, time, name and MIME cannot be detected by this lightweight signature. Hashing every file would violate the unchanged-stream requirement.
- Artwork remains the existing bounded 100-file cache, with no extraction during unchanged rescans. Evicted/missing cached covers can show the existing graceful placeholder; playback's existing detail path may recover a cover when a track is selected.
- Scans run sequentially across roots. Process termination before a scan commits retains the previous database snapshot; use manual Rescan to retry. No launch-time retry/full scan is scheduled.
- Individual imports retain their existing persisted metadata and playback support. Global Refresh reloads their saved registry; explicitly re-import a changed individual file to refresh its metadata. Folder roots remain the primary incremental workflow.
- Real SD-card/provider timing and Infinix hardware regression acceptance remain manual.

## Short Infinix smoke test

1. Install the matching-signature update **without clearing app data**. For existing folders, manually Rescan once to create the durable index. Confirm count, “Up to date”, and “Last scanned”.
2. Close/force-stop and reopen. Open Library/Music folders and reopen again: songs/count/artwork metadata should come from cache, with no scanning progress or changed last-scan time.
3. Rescan without changes: the count stays visible, then returns to “Up to date”. Add one song externally and Rescan: only the new file should require probing and the count increases by one.
4. Edit one track's tags/cover with an editor that updates its size/time, then Rescan. Confirm that track changes; the others keep their cached metadata/artwork.
5. Delete one source file externally and Rescan. Its library row disappears; unrelated queued tracks/playing audio remain unchanged. Press Rescan/Refresh repeatedly during a large initial scan: it should finish once rather than restarting.
6. Remove a scanning root; it must not reappear. Confirm the physical files and queue remain. Check an SD-card folder, then local-player seek/background controls and Spotify/YouTube Music System EQ.

Stop after this library performance/lifecycle pass; no new audio features or visual redesign.
