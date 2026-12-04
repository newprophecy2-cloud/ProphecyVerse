# ProphecyVerse — Membership, Wallet, Redeem, Session & NP-VIP API & Firebase Contract (Section 15)

## 1. Backend Availability Status (Verified Before Implementation)
- Checked live Cloudflare Worker (`https://prophecy-verse-db.newprophecy4.workers.dev/v1/tables`) and `MovieBoxClient` (`api6.aoneroom.com`).
- **Finding:** Neither service currently exposes Membership, PV Coin Wallet, Daily Claim, Watch & Earn, Ad Reward Verification, Redeem Code, Redeem Store, Tier Device Session Enforcement, or NP-VIP Gallery endpoints.
- **Contract Approach:**
  1. Configure dynamic API base URL via Firestore `system_config/runtime` (`membership_api_base_url`, validated `https://`).
  2. All mutations send Firebase Auth ID Token (`Authorization: Bearer <idToken>`) + `X-Installation-Id` + `Idempotency-Key: <uuid>`.
  3. When `membership_api_base_url` is absent/unconfigured on the backend, protected write operations fail closed (`BackendNotConfigured`), and entitlement verification falls back strictly to `Source.SERVER` read of `users/{uid}` (never local cache, never client-writable).
  4. **Firebase Storage / Rewarded Ad SDK:** No Firebase Storage or AdMob/Unity Ad SDK is shipped in the current APK (`libs.versions.toml`), so Ad Reward Verification documents the required server-side callback/SSV integration without crediting coins from any client URL click alone.

---

## 2. Single Source of Truth Matrix
| Domain | Authoritative Write Owner | APK Client Access | Purpose of Firestore Admin Collections |
|---|---|---|---|
| Membership Tier / Expiry / Revocation | Trusted Backend / Admin SDK | Read-only (`Source.SERVER` / API) | `membership_features`, `premium_plans`, `np_vip_config` (UI labels, feature flags, config only) |
| PV Coin Balance & Immutable Ledger | Trusted Backend (`pv_wallets`, `pv_transactions`) | Read-only via API | `point_config` (config metadata) |
| Daily Claim & Streak (`Asia/Dhaka` / dynamic TZ) | Trusted Backend | Trigger `POST rewards/daily/claim` | `daily_reward_config` (admin schedule display) |
| Watch & Earn Qualifying Sessions | Trusted Backend (replay-checked `eventId`) | Verified monotonic `POST rewards/watch/heartbeat` | `watch_earn_config` |
| Watch Ads & Earn | Trusted Backend + Ad Network SSV | `POST rewards/ads/verify` (server verifies) | `ad_reward_config` |
| Redeem Codes (`POINTS`, `PREMIUM`, `BOTH`, `NP_VIP`, `CUSTOM`) | Trusted Backend / Admin | `POST redeem/code` (codes never readable by APK) | `redeem_codes` (admin-only, client read/write denied) |
| Redeem Store (`MEMBERSHIP`, `PV_COINS`, `THEMES_CUSTOMIZATION`, `SPECIAL_ACCESS`, `LIMITED_TIME`) | Trusted Backend atomic transaction | `POST store/redeem` (NP-VIP forbidden in Store) | `redeem_store` (dynamic catalog) |
| Active Devices & Tier Session Limits | Trusted Backend + `installations` | Manage own sessions | `system_config` (`device_limits`) |
| NP-VIP Image Gallery | Trusted Backend + Admin Firestore | Gated `NP_VIP` read + local image download | `gallery_metadata` |
| NP-VIP Video Downloads (`Movies/ProphecyVerse/`) | **Local Device MediaStore only** (authorized by backend) | Stream directly to `MediaStore.Video.Media` | **Never uploaded to Firebase** |

---

## 3. REST Endpoint Contracts (Under `membership_api_base_url`)

Common Headers:
- `Authorization: Bearer <firebase_id_token>` (Required, verified server-side; never logged)
- `X-Installation-Id: <uuid>` (Required)
- `Idempotency-Key: <uuid>` (Required on all `POST` / `DELETE` mutations)

Retry Policy:
- `GET`: max 2 retries on `408`/`429`/`5xx` with exponential backoff (`500ms`, `1500ms`).
- `POST` / `DELETE`: retryable only with identical `Idempotency-Key` on network timeout / `502` / `503` / `504` (never retry `400`, `401`, `403`, `404`, `409`, `422`).

### 3.1 `GET membership/me`
- **Response `200`:**
  ```json
  {
    "uid": "uid_123",
    "tier": "NORMAL|PREMIUM|NP_VIP",
    "status": "ACTIVE|EXPIRED|REVOKED",
    "activated_at_ms": 1764300000000,
    "expires_at_ms": 1766892000000,
    "revoked_at_ms": null,
    "remaining_days": 30,
    "activation_source": "ADMIN_GRANT|NP_VIP_GIVEAWAY_CODE|REDEEM_CODE|REDEEM_STORE|DAILY_CLAIM",
    "source_label": "Admin Giveaway Code",
    "server_verified_at_ms": 1764380000000
  }
  ```
- **Errors:** `401 UNAUTHORIZED`, `403 ACCOUNT_SUSPENDED`, `5xx`.

### 3.2 `GET membership/history`
- **Query:** `?limit=50&cursor=...`
- **Response `200`:** `{ "items": [{ "id", "tier", "action", "status", "source", "source_label", "started_at_ms", "expires_at_ms", "created_at_ms", "actor_note" }] }`

### 3.3 `POST downloads/authorize`
- **Idempotent:** Yes (`Idempotency-Key`)
- **Request:** `{ "episode_id": "mb_...", "media_type": "series", "requested_destination": "AUTO" }`
- **Response `200`:**
  ```json
  {
    "authorized": true,
    "tier": "NP_VIP",
    "status": "ACTIVE",
    "expires_at_ms": 1766892000000,
    "allowed_destination": "PUBLIC_MEDIA_STORAGE|INTERNAL_APP_STORAGE",
    "reason": null
  }
  ```
- **Errors:** `401 UNAUTHORIZED`, `403 DOWNLOAD_BLOCKED|MEMBERSHIP_EXPIRED|MEMBERSHIP_REVOKED`, `429 RATE_LIMITED`.

### 3.4 `GET wallet/me` & `GET wallet/transactions`
- **`GET wallet/me` Response `200`:** `{ "uid", "current_balance", "total_earned", "total_spent", "available_balance", "pending_balance", "bonus_percent": 2.0, "updated_at_ms" }`
- **`GET wallet/transactions?limit=50` Response `200`:** `{ "items": [{ "tx_id", "user_id", "tx_type": "EARN|SPEND|BONUS|REFUND|ADMIN_ADJUSTMENT", "source": "DAILY_CLAIM|WATCH_EARN|AD_REWARD|REDEEM_CODE|REDEEM_STORE|ADMIN_GRANT", "base_amount", "bonus_amount", "final_amount", "timestamp_ms", "status": "COMPLETED|PENDING|REVERSED", "reference_id", "note" }] }`

### 3.5 `GET rewards/daily` & `POST rewards/daily/claim`
- **`GET rewards/daily` Response `200`:** `{ "enabled", "timezone": "Asia/Dhaka", "can_claim_today", "current_streak", "streak_reset_policy", "today_reward": { "day_index", "reward_type": "POINTS_ONLY|PREMIUM_ONLY|BOTH|NONE", "points", "premium_days", "label" }, "next_reward": {...}, "history": [{ "claim_id", "day_index", "reward_type", "points_awarded", "bonus_points", "premium_days_awarded", "claimed_at_ms", "status" }] }`
- **`POST rewards/daily/claim`:** Idempotent per user + timezone day boundary; Response `200`: `{ "success", "code", "message", "points_awarded", "bonus_points", "premium_days_awarded", "new_streak", "tx_id" }`; Errors: `409 ALREADY_CLAIMED_TODAY`, `403 FEATURE_DISABLED`.

### 3.6 `GET rewards/watch/status` & `POST rewards/watch/heartbeat`
- **`POST rewards/watch/heartbeat` Request:** `{ "event_id", "session_id", "anime_id", "episode_id", "qualifying_seconds": 60, "playback_position_ms": 120000 }`
- **Response `200`:** `{ "accepted", "points_awarded", "bonus_points", "daily_earned", "daily_limit", "message", "tx_id" }`
- **Errors:** `409 DUPLICATE_EVENT`, `403 TIER_NOT_ELIGIBLE|DAILY_LIMIT_REACHED|FEATURE_DISABLED`, `422 INVALID_WATCH_SESSION`.

### 3.7 `GET rewards/ads/status` & `POST rewards/ads/verify`
- **`POST rewards/ads/verify` Request:** `{ "ad_session_id", "ad_provider", "ad_unit_id", "verification_token" }` (server verifies SSV callback/receipt; client never submits point amount).
- **Response `200`:** `{ "verified", "points_awarded", "bonus_points", "cooldown_remaining_sec", "daily_remaining", "message", "tx_id" }`
- **Errors:** `403 COOLDOWN_ACTIVE|DAILY_LIMIT_REACHED|USER_LIMIT_REACHED|CAMPAIGN_EXPIRED`, `422 AD_VERIFICATION_FAILED`.

### 3.8 `POST redeem/code` & `GET redeem/history`
- **`POST redeem/code` Request:** `{ "code": "USER-ENTERED-CODE" }`
- **Response `200`:** `{ "success", "code_masked", "reward_type": "POINTS|PREMIUM|BOTH|NP_VIP|CUSTOM", "points_awarded", "bonus_points", "premium_days_awarded", "np_vip_days_awarded", "custom_reward_label", "reference_id", "message" }`
- **Errors:** `404 INVALID_CODE`, `410 EXPIRED_CODE`, `409 ALREADY_REDEEMED`, `429 USAGE_LIMIT_REACHED`, `403 CODE_DISABLED|USER_NOT_ELIGIBLE`, `409 MEMBERSHIP_CONFLICT`.
- **`GET redeem/history` Response `200`:** `{ "items": [{ "id", "code_masked", "reward_type", "reward_summary", "points_awarded", "membership_days", "redeemed_at_ms", "status", "reference_id" }] }`

### 3.9 `GET store/items`, `POST store/redeem` & `GET store/history`
- **Security Rule:** `NP_VIP` items are **never** eligible as ordinary PV Coin Store items; backend & client `RedeemStorePolicy` enforce exclusion.
- **`POST store/redeem` Request:** `{ "item_id": "..." }` (backend looks up price atomically, checks stock & per-user limit, deducts PV Coins, grants reward).
- **Errors:** `402 INSUFFICIENT_BALANCE`, `409 OUT_OF_STOCK|PER_USER_LIMIT_REACHED|OUTSIDE_ACTIVE_WINDOW`, `403 NP_VIP_NOT_PURCHASABLE_IN_STORE`.

### 3.10 `GET sessions/devices`, `POST sessions/register`, `DELETE sessions/devices/{sessionId}`, `GET sessions/history`
- Enforces dynamic `max_devices` per tier (`NORMAL`, `PREMIUM`, `NP_VIP`) and restriction toggle.
- Returns device name, platform, last active timestamp, `is_current_device`, session status (`ACTIVE`/`REVOKED`), never returns plaintext session secrets/tokens.

### 3.11 `GET gallery/items`, `POST gallery/downloads` & `GET gallery/downloads`
- Requires active authoritative `NP_VIP` entitlement.
- Returns licensed wallpaper/artwork/poster metadata (`id`, `title`, `description`, `category`, `preview_url`, `download_url`, `downloadable`, `enabled`) and user's Gallery image download history.
