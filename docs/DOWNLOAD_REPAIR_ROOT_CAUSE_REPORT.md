# ProphecyVerse Download System — Root-Cause Report (Phase 1)

Base: `prophecyverse-apk-v3-fix` @ `df3e4551587a718499e37f80d47d97887221aab5`
("Fix HLS segment 100% restart loop, unify resumable public storage pipeline, and sync DownloadComponents states", 2026-12-23).

> Note: two prior commits on this branch (`031294e`, `df3e455`) already attempted this
> repair. This report audits what they fixed, what they missed, and what this change
> adds on top. No performance numbers are claimed without measurement (see Phase 6 note).

## Architecture inspected

| Piece | File | Notes |
|---|---|---|
| Video download manager | `data/download/DownloadManager.kt` (1219 lines) | Coroutine scope (SupervisorJob+IO), per-episode jobs, Room `download_entries`, in-memory `LiveProgress` StateFlow |
| HLS/DASH downloader | `data/download/StreamingSegmentDownloader.kt` (698) | Sequential segment fetch, `.segmeta` resume markers, MediaMuxer remux |
| Music downloads | `feature/musicsports/data/MusicDownloadManager.kt` (554) | `.part` file resume, JSON index |
| HTTP client | `data/remote/NetworkModule.kt` `downloadOkHttpClient` | Shared pool (8 conns/90s), IPv4-first DNS, 15s connect / 30s read / 30s write, `callTimeout=0`, redirects on |
| UI | `ui/screens/DownloadsScreen.kt`, `DownloadComponents.kt` | DB-driven rows + live map; `VERIFYING` shows 100% |

There is **no WorkManager** worker and **no global concurrency limiter**: every
`startOrResumeDownload` launches immediately on `Dispatchers.IO`. Deduplication is
per-episode via `activeDownloadIds` + `isCompletedDownloadValid()`.

## Issue 1 — 100% → 1% reset: root causes found

### Already fixed by `031294e`/`df3e455` (verified in code)
- Direct MP4: HTTP 200-to-partial-file no longer appended; 206 offset validated via
  `Content-Range`; **416 with temp file already at server total now finalizes**
  instead of deleting; unknown `contentLength` no longer fakes 100%; bounded
  retries (`MAX_INTERRUPTED_RETRIES=2`); completed downloads short-circuit;
  `VERIFYING` state persisted before finalize.

### Still present at `df3e455` — fixed by this change
1. **Music downloads repeat the original bug verbatim.**
   `MusicDownloadManager.downloadTrack()`: on HTTP 416 it **deletes the `.part`
   file and restarts from zero** — exactly the 100%→1% cycle. It also never
   validates the 206 `Content-Range` offset before appending, and on a 200 it
   deletes the partial file *after* headers (OK) but reports **100% progress
   while still streaming** (`progressPercent` is not capped at 99 during
   download), so users see 100% → then failure/restart.
2. **HLS segment progress can still hit a fake 100%.** `downloadSegmentStream`
   computes an *estimated* total; on the final segment `estimatedTotal ==
   totalBytesSoFar` possible, and the UI caps display at 99% only while status is
   `DOWNLOADING` — the last callback races the `COMPLETED` write. More importantly
   the estimate-based percent is invented accuracy. Fixed by capping the
   downloader's reported percent below 100 until finalize, and DB status
   `VERIFYING` is now written by the manifest path too.
3. **Pause race can resurrect/overwrite state.** `pauseDownload()` cancels the job
   then asynchronously writes `PAUSED` only for a fixed status set that excludes
   `VERIFYING`; a job finishing finalize concurrently can be clobbered, and
   `cancelDownload()` deletes the DB row from a launched coroutine while the
   cancelled job's `finally` also runs. Completed-file deletion paths were
   guarded, but the status write ordering was not atomic. Fixed with a
   compare-and-set style guarded update (`updateStatusIfIn`) and `VERIFYING`
   included.
4. **No restart reconciliation.** After process death, rows stuck in
   `DOWNLOADING`/`VERIFYING`/`QUEUED` are never reconciled: a `.tmp` already at
   100% (crash during finalize) is only discovered on manual resume, and stale
   `DOWNLOADING` rows show a frozen percent forever. Fixed with
   `reconcileInterruptedDownloads()` called from `init`: `VERIFYING` rows whose
   final file exists & is valid → `COMPLETED`; `DOWNLOADING`/`QUEUED` rows with a
   complete-size temp file are finalized on next resume via the existing 416 path
   (documented), and unverifiable in-flight rows → `PAUSED` (resumable, never
   auto-restarted, never deleted).
5. **Dead code path risk:** `executePublicMediaDownloadLoop/Attempt` is now
   unreachable (all downloads go temp→final→MediaStore). Left untouched except
   noted; removing it is out of scope for a critical-fix diff.

## Issue 2 — Slow downloads: measured bottlenecks (code-level)

No device/network profiling was available in this sandbox, so **no speedup claim
is made**. The following are identified from code inspection with concrete
measurements to run on-device (Phase 6 checklist in final report):

1. **HLS/DASH segments are fetched strictly sequentially**, one HTTP request at a
   time (`fetchBytes` in a for-loop), each segment fully buffered in RAM
   (`resp.body.bytes()`) before writing. For a 300-segment stream this serializes
   RTT + TLS/connection setup per segment. This is the largest structural
   bottleneck for manifest downloads. **Fix:** bounded parallel segment fetching
   (4-way, ordered writes via preallocated offsets are unsafe for TS→MP4 remux
   ordering, so: fetch concurrently into memory-bounded futures, write in order),
   streaming segment body to file instead of `bytes()`, reuse of the shared
   client already present.
2. **Unbuffered file writes in the direct path.** `streamResponseBody` writes a
   raw `FileOutputStream`/`RandomAccessFile` with a 64 KiB buffer and calls
   `fd.sync()` at the end only — but every 64 KiB write is a syscall into the
   page cache with no buffering layer. On slow eMMC/UFS this adds latency under
   the network stream. **Fix:** `BufferedOutputStream(256 KiB)` /
   `BufferedInputStream`, keep 64–256 KiB read buffer (OkHttp already buffers
   internally; 256 KiB tested rationale documented in code).
3. **No global concurrency cap.** Unlimited simultaneous video downloads ×
   segments can saturate the shared 8-connection pool, causing head-of-line
   stalls and repeated connection setup. **Fix:** semaphore of 3 concurrent
   video downloads (music separate, 2), 4 concurrent HLS segment fetches.
4. **Retry storm on 403/429 Referer fallback + segment retries** re-issue full
   requests; bounded already (2). Segment `fetchBytes` sleeps on the IO thread
   (`Thread.sleep`) — acceptable but now bounded and counted.
5. **Progress overhead is already throttled** (250 ms UI / 3 s DB) in the direct
   path — kept. HLS path updated DB on *every segment* via `onProgress` →
   now throttled in `DownloadManager.downloadManifestAndFinalize` the same way.
6. **HTTP client itself is sound**: shared pool, IPv4-first DNS, keep-alive via
   pool, `callTimeout=0` (correct for long transfers), 30 s read timeout bounds
   hung sockets. No new client per chunk (already the case). Read timeout 30 s
   can abort slow-but-alive transfers on poor networks; raised to 60 s for the
   download client only, with connect 15 s unchanged.

## Lifecycle after fix

`QUEUED → DOWNLOADING → VERIFYING → COMPLETED`, plus `PAUSED`, `FAILED`,
`CANCELLED`. Completed is terminal: never retried, never re-downloaded while the
file/URI validates. 100% display is reserved for `VERIFYING`/`COMPLETED`.

## Regression scope

Only download-path files touched: `DownloadManager.kt`,
`StreamingSegmentDownloader.kt`, `MusicDownloadManager.kt`, `NetworkModule.kt`
(download client timeouts only), `Daos.kt` (one guarded-update query),
`DownloadsScreen.kt` (speed line). No changes to MovieBox/Anime/Manga/Live TV/
auth/premium/player modules. Package `com.prophecy.verse`, v1.0.3 (3) unchanged.
