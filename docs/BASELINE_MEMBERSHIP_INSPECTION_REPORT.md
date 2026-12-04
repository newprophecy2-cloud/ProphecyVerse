# ProphecyVerse — Phase 0 Baseline Inspection Report

**Project Root:** `/root/.gemini/antigravity-cli/scratch/ProphecyVerse`  
**Application ID:** `com.aistudio.prophecyverse.vykqtb`  
**Current Version:** `versionName = "3.0.0.2"`, `versionCode = 7`  
**Build & SDK Config:** Kotlin `2.2.10`, AGP `9.1.1`, Jetpack Compose (`composeBom = "2024.09.00"`), `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`, KSP `2.3.5` (Room `2.7.0`, Moshi `1.15.2`), Firebase BoM `34.17.0` (Auth, Firestore, Analytics, Messaging, Remote Config, AI, AppCheck).

---

## 1. Existing Features Inspected (Preserved Unchanged)
- **Navigation (`Screen.kt` + `MainActivity.kt`):**
  - 5-tab `BottomNavBar`: `Home`, `Search`, `Downloads`, `History`, `Me` (`Profile`).
  - Secondary routes: `Library`, `Settings`, `Detail` (redirects transparently into Unified Watch `Player`), `Player` (`player/{animeId}/{episodeId}?preferredSourceId=...`).
  - Startup lifecycle checks: `NoticeManager`, `AuthManager.ensureGuestSignIn()`, `AppAnalytics`, `CloudHistoryRepository`, `InstallationManager` heartbeat, `VersionControlManager` forced/optional update gate.
- **Discovery, Search & Details (`HomeScreen.kt`, `SearchScreen.kt`, `DetailScreen.kt`):**
  - Backed by `ProphecyVerseApiService` (`MovieBoxProphecyApiService` + `MovieBoxClient` + `MovieBoxCrypto` against `api6.aoneroom.com` pool) with `V3BackendGateway` & `AnimeRepository`.
  - MovieBox-themed UI (`SpaceDark = #101114`, `MovieBoxBrand = #10A84D`, `MovieBoxBrandBright = #1DD171`).
- **Playback (`PlayerScreen.kt`, `PlayerManager.kt`, `LibVlcEngineAdapter.kt`, `PlayerViewModel`):**
  - ExoPlayer (`androidx.media3` `1.5.1` + Jellyfin FFmpeg + DASH + HLS + OkHttp) with `LibVlcEngineAdapter` fallback and signed CDN cookie (`CloudFront-` / `Edge-Cache-Cookie`) handling.
  - Pre-resolve window (`PreResolvePlan`: `UPCOMING_WINDOW_SIZE = 10`, `FAST_WINDOW_SIZE = 4`) via `PreResolveQueueManager`.
  - Watch-time analytics reported every 60s of active playback (`AppAnalytics.recordWatchTime` -> `InstallationManager.recordWatchTime`).
- **Authentication & Firestore (`AuthManager.kt`, `InstallationManager.kt`, `firestore.rules`):**
  - Firebase Auth (`google-services.json`, project `prophecy-verse-483df`): anonymous guest session + email/password sign-in, registration, account linking, password reset.
  - `users/{uid}` tracks `uid`, `email`, `is_anonymous`, `status` (`active`/`suspended`), `suspension_reason`, `download_blocked`, `total_watch_seconds`, `created_at`, `last_login_at`, `installation_id`.
  - `installations/{uid}_{installationId}` tracks device manufacturer, model, brand, Android version, SDK int, app version, FCM token, heartbeats, and watch seconds.
  - `firestore.rules` locks client updates on `users/{uid}` to safe non-privilege fields only (`last_login_at`, `app_version`, `app_version_code`, `installation_id`, `email`, `uid`, `is_anonymous`).

---

## 2. Existing Download Architecture & Storage Locations
- **Engine (`com.example.data.download.DownloadManager`):**
  - Singleton backed by `AppDatabase.getInstance(context).downloadDao()`, `AnimeRepository`, and `NetworkModule.okHttpClient`.
  - Eligibility check via `AuthManager.checkDownloadEligibility()` (`RequiresLogin` for guest, `Suspended` if `status == "suspended"` or `downloadBlocked`, `Eligible` for active signed-in users).
  - Resolves verified stream URLs & request headers via `resolveVerifiedPlaybackForEpisode(...)` (Room -> D1 -> MovieBox resolution).
  - Rejects HLS/DASH manifests for complete single-file downloads (`isManifestResponse`).
  - Downloads incrementally using HTTP `Range: bytes=<offset>-` into `.tmp` file, validates `Content-Range` on `206` responses, retries `IOException` up to `MAX_INTERRUPTED_RETRIES = 2`, reports `LiveProgress` via `StateFlow` and Room `DownloadDao.updateProgress` every 3s.
  - Supports `pauseDownload`, `cancelDownload`, `deleteDownloadedFile`.
- **Current Storage Locations:**
  - App-private external/internal storage: `context.getExternalFilesDir(null)?.resolve("app_downloads") ?: context.filesDir.resolve("app_downloads")`.
  - Offline playback (`ViewModels.kt` line 1070): reads `DownloadEntry.localFilePath` when `downloadStatus == "COMPLETED"` and plays `file://${file.absolutePath}` via `DefaultDataSource.Factory`.
- **AndroidManifest.xml Permissions:**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `REQUEST_INSTALL_PACKAGES`. No external storage permissions declared yet.

---

## 3. Existing Database Structure (Room v15)
- Database file: `prophecyverse.db` (`AppDatabase`, `version = 15`, explicit migrations `MIGRATION_1_2` through `MIGRATION_14_15`).
- `download_entries` columns: `id`, `animeId`, `animeTitle`, `posterUrl`, `seasonNumber`, `episodeNumber`, `episodeTitle`, `localFilePath`, `downloadStatus`, `downloadedBytes`, `totalBytes`, `downloadUrl`, `mediaType`, `errorMessage`, `quality`, `audioLanguage`, `createdAt`.

---

## 4. Existing Membership Code & Backend State
- **Membership / PV Coin / Redeem / Store / Gallery Code:** None exists in the APK.
- **Cloudflare D1 Worker (`https://prophecy-verse-db.newprophecy4.workers.dev/v1/`):**
  - Verified live via `GET /v1/tables`: exposes 11 catalog/stream cache tables (`_cf_KV`, `anime_aliases`, `anime_entries`, `catalog_mappings`, `episode_entries`, `season_entries`, `stream_containers`, `stream_episodes`, `stream_providers`, `stream_seasons`, `stream_sources`).
  - Does **NOT** expose membership, wallet, daily claim, watch-earn, ad-reward, redeem-code, redeem-store, session-limit, or gallery endpoints.
- **Firebase Config (`app/google-services.json`, `firestore.rules`):**
  - `firestore.rules` defines `admin_users`, `users`, `installations`, `watch_history`, `watchlist`, `app_config`, `notices`, `notifications`, `security_logs`, `analytics_events`, `update_history`, `analytics_daily`, `admin_settings`.
  - Admin configuration collections requested in Section 12 (`system_config`, `point_config`, `daily_reward_config`, `watch_earn_config`, `ad_reward_config`, `premium_plans`, `membership_features`, `np_vip_config`, `redeem_store`, `gallery_metadata`, etc.) are not yet provisioned or deployed in Firestore Rules / live backend.
  - Firebase Storage SDK (`firebase-storage`) and Rewarded Ad SDK (e.g. AdMob / Unity Ads) are not currently in `gradle/libs.versions.toml` or `app/build.gradle.kts`.

---

## 5. Existing Test Baseline & Integration Risks
- **Baseline Unit & Robolectric Tests:** `286/286` passing across 44 test files (`0 failures, 0 errors, 0 skipped`).
- **Key Integration Risks & Mitigations:**
  1. **Risk:** Altering `DownloadManager` default destination could break NORMAL/PREMIUM internal downloads or existing download tests.  
     **Mitigation:** Keep `INTERNAL_APP_STORAGE` as default; add isolated `DownloadDestinationPolicy` + `PublicMediaVideoStore` (`Movies/ProphecyVerse/` via `MediaStore`) used **only** after authoritative `NP_VIP` verification.
  2. **Risk:** Client-side spoofing of membership, PV Coins, Daily Claim, Watch & Earn, Ad Reward, or Redeem Codes via local cache or direct Firestore writes.  
     **Mitigation:** Never trust local or cached Firestore flags for entitlement authorization (`Source.SERVER` / authoritative REST backend only); deny all client writes to wallet/membership/redeem collections in `firestore.rules`; return explicit `BackendNotConfigured` / `UNAVAILABLE` states rather than faking any server mutation.
  3. **Risk:** Room schema migration failure when adding public storage metadata to `download_entries`.  
     **Mitigation:** Additive columns with safe SQL defaults + explicit `MIGRATION_15_16` verified via unit test.
