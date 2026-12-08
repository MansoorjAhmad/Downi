# DOWNI — Handoff Brief

_Updated 2026-12-08 · current build **v4.3.0** (versionCode 70)_

Read this first in a fresh session. For what is next, see `ROADMAP.md`. For the
permanent rulings, see `DECISIONS.md`.

---

## 0. What DOWNI is

**DOWNI is a downloader for YouTube, TikTok, Instagram and other video sites.**
That is the whole product (v3.5.0 precedent, 2026-10-20). The test for any new
feature: *does it make DOWNI download better?* If not, it does not belong.

## 1. Project at a glance

| | Details |
|---|---|
| Local path | `C:\Users\Manso\Documents\Codex\2026-09-06\bro-i-have-started-working-on\mobile-app` |
| Remote | github.com/MansoorjAhmad/Downi (public, `main` is the release line) |
| Current version | **v4.3.0 "Spatial Glass"** (versionCode 70), shipped 2026-12-06 |
| Previous | v4.2.0 Stealth Pass v2 · v4.1.0 hardening · v4.0.0 native rebuild |
| Install target | `vivo V2058` (Android 13) |
| Package | `com.omnidownloader.app` — **never change** (breaks in-place updates) |
| SDKs | minSdk 24 · compileSdk 35 · targetSdk 34 · APK only |
| Stack | Kotlin + Jetpack Compose (Kotlin 2.1.20, Compose BOM 2025.12.00), Media3 1.7.1, Room v3, DataStore, WorkManager, Chaquopy Python 3.11 + pinned `yt-dlp`, Haze 0.7.3 |
| Tests | `tools/test_*.py` · `ci/verify_*.py` · `android/gradlew testDebugUnitTest` |
| Release trigger | `git push origin vX.Y.Z` → `.github/workflows/release.yml` builds and publishes the signed APK |

## 2. The Law (inviolable)

Full text in `READ_THIS_BEFORE_UPGRADE.md` and `DECISIONS.md`.

- **D-001** No pause/resume, ever. Cancel and retry only. No `.part` continuation.
- **D-002** Fonts frozen: DOWNI Sans + JetBrains Mono.
- **D-003** Anti-Repost Shield stays, default ON (`S2+`), Deep Ultra opt-in. Honest receipts only.
- **D-004** Out of scope permanently: Play Store/AAB, x86, light theme, accent switcher, Cloud Boost. OLED black + Electric Lime only.
- **D-005** `android/app/build.gradle` is the sole version source. Zero cookies, zero accounts.
- **D-006** No JS runtime. `js_runtimes` stays empty everywhere; Chaquopy cannot spawn processes (it SIGSEGVs).
- Never change `applicationId` or the signing key.
- No client spoofing, no forced User-Agent, no Instagram sessions, no analytics.

## 3. Architecture map (v4.3.0)

`android/app/src/main/java/com/omnidownloader/app/`

- **Entry:** `MainActivity.kt` (Spatial Glass stage is the root), `DropActivity.kt` (share intents), `ClipboardGrabActivity.kt`, `TaskerGrabReceiver.kt`
- **UI:** `ui/spatial/` — `SpatialStageScreen`, `SpatialMediaCard`, `SpatialGlass`, `SpatialControls`, `AuroraBackground`; `ui/screens/` — Grab, Queue, History (Vault), Settings; `ui/components/` — InspectorSheet, VaultPlayerSheet, OnboardingOverlay, DowniComponents; `ui/DowniViewModel.kt`; `ui/theme/DowniTheme.kt`
- **Engine:** `engine/` — `DownloadCoordinator`, `PythonEngine`, `NativeFastPathEngine`, `PipelineProgressBus`, `CreatorPipeline`, `VaultProcessor`, `ShieldAdvisor`, `ShieldReceipt`, `SponsorBlockClient`, `EnginePackManager`, `AdaptiveChunkFetcher`, `EbmlSanitizer`, `NalUnitSanitizer`, `DeepShieldUltraProcessor`
- **Shield:** `VideoUniquifier.java`, `IsoBmff.java`, `DeepShieldProcessor.java`
- **Data:** `data/DowniDatabase.kt` (Room), `data/SettingsRepository.kt` (DataStore), `data/LocalMetrics.kt`, `data/QuickMetadataPeek.kt`
- **Services:** `service/DowniDownloadService.kt`, `DowniMediaService.kt`, `DowniTileService.kt`, `QueueRecoveryWorker.kt`
- **Saving/updating:** `MediaStoreSaver.java`, `Mp4Merger.java`, `TitleSanitizer.java`, `updater/AppUpdater.kt`
- **Python:** `android/app/src/main/python/` — `downloader.py` (yt-dlp engine), `truth.py` (error classification), `audio_tagger.py`

## 4. Build and verify

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain
```

Gates before tagging (repo root):

```powershell
python tools/test_truth.py
python tools/test_titles.py
python tools/test_engine.py
python ci/verify_pin_parity.py
python ci/verify_version_parity.py
```

Owner's PC environment: portable Python at `tools\python311\python.exe`, JDK 21 under
`tools\jdk`, Android SDK at `android-sdk` (referenced by `android\local.properties`).

## 5. Release procedure

1. Bump `versionCode` + `versionName` in `android/app/build.gradle` (the only place).
2. Add the `CHANGELOG.md` entry and update `README`/`ROADMAP` if the story changed.
3. Run the gates above + `assembleRelease`.
4. Device matrix on the vivo V2058 (`DEVICE_TEST.md`) — no release ships before it passes.
5. Commit, push `main`, then `git tag -a vX.Y.Z -m "…"` and `git push origin vX.Y.Z`.
6. Confirm: `gh run list --repo MansoorjAhmad/Downi` green, `gh release view vX.Y.Z`.
7. Every release publishes the APK's **SHA-256** (`RELEASE_CHECKLIST.md`).

## 6. Gotchas worth keeping

- **Version has one source:** `build.gradle`. CI (`verify_version_parity.py`) guards drift.
- **Signing continuity:** same keystore forever. Local builds read `android/keystore.properties` (gitignored); CI uses repo secrets.
- **Room schema changes** need a real migration (see the `MIGRATION_2_3` pattern in `DowniDatabase.kt`) + exported schema JSON.
- **yt-dlp bumps** are monthly or on-break, each gated by the device matrix; update the pin and the parity check together. Rollback pin is documented next to the install line.
- **No JS runtime:** `js_runtimes` stays empty. YouTube reliability comes from the surgical player-client fallback, never from a runtime.
- **429/rate limits are never retried.**
- **PowerShell 5.1:** native stderr looks like errors; `>` captures can silently become UTF-16. Verify binary captures by magic bytes, or use `adb pull`.
- **ADB over Wi-Fi is unreliable on the vivo V2058** — use the USB cable.
- **`__pycache__` never in `src/main/python`** (Chaquopy packages from there).
- `demos-*` folders on the Desktop are concept prototypes only, not app code.

## 7. Where things live

- **Current state:** this file.
- **Next work:** `ROADMAP.md`.
- **History:** `CHANGELOG.md` + GitHub Releases.
- **Old plans/audits:** `docs/archive/` (v3.x era, superseded).
