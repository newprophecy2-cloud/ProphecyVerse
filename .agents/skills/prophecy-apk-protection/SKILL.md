---
name: prophecy-apk-protection
description: Reusable Android APK security audit, R8/ProGuard hardening, tamper/integrity verification, secret scanning, and signed release build verification workflow for ProphecyVerse (com.prophecy.verse).
---

# ProphecyVerse APK Security Analysis & Protection

## Scope & Safety Rules

1. **Defensive Use Only**: Only analyze, harden, and sign APKs you own or are authorized to modify (`com.prophecy.verse`).
2. **Preserve Signing Identity**: Never replace, delete, or expose existing authorized signing keystores, aliases, or passwords (`my-upload-key.jks` / `debug.keystore` with `OFFICIAL_CERT_SHA256`).
3. **No Secret Exposure**: Never log, print, or commit keystores, passwords, JWTs, API keys, or private headers.
4. **No Remote Push Without Authorization**: Keep local skill files, audit reports, and build artifacts out of unauthorized remote pushes. Never commit `*.apk`, `*.jks`, `*.keystore`, or `build/` outputs.
5. **Feature Preservation**: Never break authentication, Guest/Premium entitlements, Movie/Anime playback, Manga reading, Music, Sports, Downloads, or Worker API connectivity.

---

## 1. BLA (Blind LLM Agents) vs. Android Toolchain Capabilities

Before applying protections, evaluate tool boundaries:
- **BLA (`qybaihe/bla`)**: Provides Counter-REA (Anti-LLM reverse-engineering) hardening for standalone `.dex` files (recomputing DEX SHA-1 & Adler32) and integrates with Antigravity via MCP / `.agents/skills/blind-llm-agents`. However, **BLA does NOT support full APK resigning, `AndroidManifest.xml` hardening, R8/ProGuard shrinking, or `apksigner` verification**.
- **Required Android Security Toolchain**:
  - **AGP + R8**: Code shrinking (`isMinifyEnabled = true`), obfuscation, optimization, and safe resource shrinking (`isShrinkResources = true`).
  - **`apksigner`**: v1/v2/v3 APK signature and certificate SHA-256 verification.
  - **`aapt2` / `dexdump` / `jadx`**: Static inspection of manifest flags, exported components, permissions, obfuscated DEX identifiers, and secret scanning.
  - **Kotlin Runtime Integrity Guard**: Signing certificate SHA-256 verification, `FLAG_DEBUGGABLE` check, and safe tamper-detection hooks.

---

## 2. Phase A — Complete APK Security Audit Workflow

1. **Manifest & Surface Audit**:
   - Inspect `app/src/main/AndroidManifest.xml` (and compiled manifest via `aapt2 dump badging` / `aapt2 dump xmltree`).
   - Verify `android:usesCleartextTraffic="false"` (and check `res/xml/network_security_config.xml` if present).
   - Audit `android:allowBackup`, `android:exported="true"` activities/services/receivers/providers, and `FileProvider` paths.
2. **Build & R8/ProGuard Audit**:
   - Verify `app/build.gradle.kts` release `buildType`:
     - `isMinifyEnabled = true`
     - `isShrinkResources = true`
     - `isCrunchPngs = true`
     - `isDebuggable` is `false` (default in release)
   - Audit `app/proguard-rules.pro`:
     - Ensure `-assumenosideeffects` strips `android.util.Log` (`v`, `d`, `i`) in release builds.
     - Verify `-repackageclasses` or obfuscation settings do not break reflection-heavy libraries (Moshi, Retrofit, Room, Media3, LibVLC, UnityAds, Firebase).
     - Ensure `LineNumberTable` / `SourceFile` attributes are handled safely (`-renamesourcefileattribute SourceFile`).
3. **Hardcoded Secret & Config Exposure Scan**:
   - Scan `app/src/main/java/`, `res/`, and `BuildConfig` for hardcoded tokens, `sk_`, `ghp_`, `AIza`, `ADMIN_`, private relay secrets, or debug flags.
   - Inspect `logging-interceptor` usage (`HttpLoggingInterceptor.Level.BODY` vs `NONE` in release).
4. **DEX & JADX Inspection (Post-Build)**:
   - Run `dexdump` (or `jadx` when installed) on `classes*.dex` inside the built release APK.
   - Verify class/method/field names in app packages are obfuscated by R8 (except explicit `-keep` rules for DTOs/Retrofit/native bridges).
   - Confirm no `BuildConfig.DEBUG = true`, no plaintext admin secrets, and no verbose HTTP body logging remain in release DEX.

---

## 3. Phase B — Protection Implementation Checklist

- [ ] **R8 Optimization & Obfuscation**: Enable `isMinifyEnabled = true`, `isShrinkResources = true`, and `-assumenosideeffects` log stripping in `proguard-rules.pro`.
- [ ] **Backup & Cleartext Hardening**: Set `android:allowBackup="false"` (or strict `dataExtractionRules` / `fullBackupContent` excluding auth/token prefs) and `android:usesCleartextTraffic="false"`.
- [ ] **Network Logging Hardening**: Ensure `HttpLoggingInterceptor` is `Level.NONE` in `!BuildConfig.DEBUG` release builds so auth headers and tokens are never logged.
- [ ] **APK Signature & Tamper Integrity Verification**:
  - Implement a runtime `AppIntegrityGuard` (Kotlin) that checks:
    1. Signing certificate SHA-256 matches the authorized `OFFICIAL_CERT_SHA256` (using `PackageManager.GET_SIGNING_CERTIFICATES` on API 28+ and `GET_SIGNATURES` on API 24–27).
    2. `ApplicationInfo.FLAG_DEBUGGABLE` is not set in release builds.
    3. Installer/tamper state is recorded and exposed to security telemetry / attestation checks without crashing valid official builds.
- [ ] **Preserve All Features**: Keep Moshi `@JsonClass`, Retrofit `@retrofit2.http.*`, Room `@Entity`/`@Dao`, LibVLC, UnityAds, and Firebase Messaging rules intact in `proguard-rules.pro`.

---

## 4. Phase C — Signed Release Build & Verification Workflow

1. **Build Signed Release APK**:
   ```bash
   ./gradlew assembleRelease --no-daemon
   ```
   - Verify output exists at `app/build/outputs/apk/release/app-release.apk`.
   - Never deliver `app-debug.apk` as the final release artifact.
2. **Verify Signature & Certificate**:
   ```bash
   apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
   ```
   - Confirm `Verified using v1 scheme`, `v2 scheme`, `v3 scheme` (as configured) and matching SHA-256 digest.
3. **Verify Package, Version & Manifest**:
   ```bash
   aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -n 20
   ```
   - Confirm `package: name='com.prophecy.verse'`, `versionCode`, `versionName`, and non-debuggable (`application-debuggable` absent).
4. **Compute Checksum & Size**:
   ```bash
   ls -lh app/build/outputs/apk/release/app-release.apk
   sha256sum app/build/outputs/apk/release/app-release.apk
   ```
5. **Regression & Security Testing**:
   - Run `./gradlew testReleaseUnitTest` (or `testDebugUnitTest` + release smoke checks).
   - Inspect DEX via `dexdump` to confirm R8 obfuscation and absence of debug logs/secrets.
   - If emulator/device is connected via `adb`, install with `adb install -r app/build/outputs/apk/release/app-release.apk`, launch `com.prophecy.verse/.MainActivity`, and verify startup, login, Guest/Premium, Movies, Manga, Music, Sports, Downloads, and Worker connectivity.
