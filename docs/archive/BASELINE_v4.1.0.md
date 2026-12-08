# DOWNI v4.1.0 — Baseline record (Phase 0)

**Date:** 2026-11-28 · **Branch:** `release/v4.1.0` (created from `release/3.11` @ `5a4d31d`)
**Version under test:** v4.0.0 / versionCode 67

## Source state
- HEAD before any v4.1 work: `5a4d31d chore(release): ship DOWNI v4.0.0 (versionCode 67) with Glass Lime dock & top-bar version pill`
- Tag `v4.0.0` untouched. No push, no tag performed.
- Pre-existing working-tree changes carried into the branch (Q8 fix): `DECISIONS.md`, `android/app/src/main/python/downloader.py`, `tools/test_engine.py`.
- Release signing material: `android/keystore.properties` **present**.

## Gates recorded at baseline

| Gate | Result |
|---|---|
| `python tools/test_truth.py` | PASS — 21 classifications |
| `python tools/test_titles.py` | PASS — T1–T8 |
| `python tools/test_engine.py` (Python 3.13) | PASS — 36/36 |
| `tools/python311/python.exe tools/test_engine.py` (3.11, Chaquopy-era) | PASS — 36/36, exit 0 |
| `python ci/verify_version_parity.py` | PASS — versionName 4.0.0 / versionCode 67 |
| `python ci/verify_pin_parity.py` — wheel SHA-256 | PASS — yt-dlp + certifi hashes match PyPI |
| `python ci/verify_pin_parity.py` — local version step | **FAIL (environment only)** — local 3.13 has yt-dlp 2026.10.29; bundled 3.11 has 2026.11.04; APK pin is `2026.11.24.232653.dev0`. CI installs the pin from `build.gradle`, so CI is expected to pass. |
| `./gradlew testDebugUnitTest assembleDebug` | Not run at Phase 0 (see below) |

## Device baseline — BLOCKED

- `adb` is not on PATH; the repo ships `android-sdk/platform-tools/adb.exe`.
- `adb devices` → **no device attached**.
- Therefore the following Phase 0 targets could not be captured here:
  - cold start (`am start -W`) — historical reference only: **3.4 s** measured on vivo V2058 during v3.6
  - idle frames (`dumpsys gfxinfo`) — historical reference: 0 frames at rest after v3.3.2 web fixes; **unverified on Compose v4**
  - crash buffer (`logcat -b crash`) — empty at last known device pass
- These must be captured on the vivo V2058 before the Phase 7 release gate. **Do not claim them as measured in this session.**

## APK baseline
- Definitive signed v4.0.0 APK lives on GitHub Releases; not present locally.
- Local `test_out/` archives are v3.x builds (15 APKs, ~210 MB total) — not a valid v4 size baseline.
- After Q2, `assembleDebug` produced `app-debug.apk` = **46,094,640 bytes (~44.0 MiB)**. Debug builds include unbundled Python assets; use this only as a relative reference for later v4.1 builds, not as a release-size claim.
- `assembleRelease` produced signed `app-release.apk` = **26,500,822 bytes (~25.3 MiB)**. `apksigner verify --print-certs` confirms digest `431131731d7b26dadd6dc6ffa3ef337853f30a63decbb863bcec2a61bb0785e5`, matching the pinned release cert in `AppUpdater`.
- 16 KB page-size check (Phase 5): **9/9 arm64-v8a ELF libraries** in the debug APK have `p_align = 0x4000`.

## Q8 status (already fixed before Phase 0)
- No JS runtime can be bundled (all candidates spawn subprocesses → Chaquopy SIGSEGV).
- `tv_embedded`/`web_safari` fallback now on both Inspect and download; 429 never retried; D-006 recorded.
- 3 new tests; 36/36 green. **Real-device 403 reproduction still owed** (extraction-change law).
