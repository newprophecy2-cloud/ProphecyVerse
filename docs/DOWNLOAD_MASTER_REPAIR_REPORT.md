# ProphecyVerse Download Master Repair — Root Causes & Plan

Base: `prophecyverse-apk-v3-fix` @ `f07d7be2cd872d6f36567f5e0582554bb7595783`
(preserves all prior fixes: 100%→1% lifecycle, music 416 finalize, buffered streaming,
HLS parallel segments, PAUSED-on-silent-stop, restart reconciliation).

## Issue A — "No playable source" near completion

Exact path traced in code:

1. Signed CDN URLs expire mid-download (presigned S3/R2-style URLs; expiry is only
   checked *before* the download starts via `SourceExpiryTime`).
2. The CDN then returns **401/403/404/410**. In `executeDownloadAttempt` those codes
   throw `PermanentDownloadException` — no refresh, no retry.
3. The outer catch maps the exception through `UserFacingErrorMapper`, where
   **404 → "No playable source available right now."** and 401/403 →
   "You are not authorized…". The user sees a *source availability* error for what
   is actually an *expired URL* on an almost-finished file.
4. Same class of bug in HLS: `fetchBytes` throws `NonRetryableStreamException` on
   400/401/403/404/410 per segment, aborting the whole manifest download even
   though a fresh playlist+segments could be re-resolved and resumed via the
   existing `.segmeta` markers.

Fix: classify failures (`DownloadFailureKind`), treat 401/403/404/410/429/5xx
during transfer as **source-refresh triggers**: re-resolve through the existing
authorized `sourceResolver` (force-fresh), keep the `.tmp`/`.part` file, and resume
with HTTP Range from the exact byte offset (206 offset still validated; a 200
restarts cleanly, never appends). Bounded refresh attempts (2) then bounded
interrupted retries (2) — never an infinite loop. Error copy is per-kind:
expired/refreshing, network interrupted (resume available), server unavailable,
verification failed, storage, cancelled. "No playable source" is no longer used
for transfer interruptions; it remains only for genuine resolution failure at
start (404 from the *resolver*, before any bytes).

## Issue B — Downloads stop in background

Architecture inspected: downloads run on an in-process
`CoroutineScope(SupervisorJob() + Dispatchers.IO)` inside the singleton
`DownloadManager`. There is **no foreground service and no wake lock** for
downloads (the only FGS is `MusicPlaybackService`, mediaPlayback type). When the
app is backgrounded and the OS reclaims the process (or the user swipes it away),
the coroutine dies with the process; on reopen the previous fix's reconciliation
marks the row `PAUSED` (resumable, bytes preserved) — but the download does not
*continue* in the background.

Fix: a dedicated `DownloadForegroundService` (`dataSync` type, the correct type
for user-initiated data transfer on Android 14+/targetSdk 36):
- Started whenever a video/music download becomes active; stops itself when no
  download is active (observed via `liveProgressMap` + active jobs).
- Ongoing notification with per-download progress (max 1, current percent),
  a Cancel action, and tap-to-open. Channel created at IMPORTANCE_LOW.
- Partial wake lock held only while ≥1 download is active (released on stop).
- `onTaskRemoved` does **not** stop active downloads (service keeps running);
  process death still preserves `.tmp` + `PAUSED` reconciliation on next launch —
  honestly documented, no battery-policy bypass.
- Manifest: `FOREGROUND_SERVICE_DATA_SYNC` permission + service declaration
  (`foregroundServiceType="dataSync"`, exported=false). Existing
  `POST_NOTIFICATIONS`/`WAKE_LOCK` permissions already present.
- Android 12+ start restrictions: the service is started from active-download
  entry points (user-initiated UI actions / while app is foreground or via the
  already-running process), never from background boot. Guarded with try/catch.

Downloads are already independent of any screen/ViewModel lifecycle (manager
singleton scope); the service removes the process-death dependency while the app
process is alive, which is the case that matters for "minimize / switch app /
lock screen".

## Issue C — Slow speed

Already addressed previously (shared OkHttp pool, IPv4-first DNS, buffered
256 KiB streaming, throttled progress, HLS 4-way segment fetch, download
semaphore). Remaining measurable item found in this pass: HLS segment
`fetchBytes` loads each segment fully into RAM before writing and sleeps on
retry; kept (segments are small, bounded by the 4-way semaphore) — documented,
not blindly rewritten. No throughput numbers are claimed without on-device
measurement; the final report states this explicitly per instructions.

## Issue D — UX

New states wired into the existing machine (strings only, no schema change):
`PREPARING` (resolving source), `RECONNECTING` (bounded retry after interruption),
`REFRESHING_SOURCE` (expired URL re-resolution), `FINALIZING` (temp→final /
MediaStore commit). `DownloadUiStatus.labelFor` extended; downloads screen shows
live speed + ETA (only when speed stable >0 for ≥2 samples) + human errors.
Completed rows keep Remove-from-history semantics unchanged (existing delete flow
deletes file + row; not conflated with cancel).

## Regression scope

Download-path files only. Package/version/codec unchanged
(`com.prophecy.verse` v1.0.3 (3)). No Worker/backend changes.
