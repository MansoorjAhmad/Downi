# DOWNI — Permanent Decisions

This file records owner rulings that are **closed**. A future session, contributor, or AI agent
must not re-open them, "improve" them, or reintroduce the removed work under a new name. If a
change appears to require reversing one of these, stop and ask the owner first.

---

## D-001 — Pause / resume is removed and permanently banned

**Status:** CLOSED — removed in v3.8.0 (versionCode 60).
**Owner ruling:** *"I am completely removing those two shits from our app… I don't need that two
Pause / Resume shits… Add it in our file so in future the next AI don't work on it."*

### What was removed in 3.8.0

- Notification **Pause** and **Resume** actions (`shared_pause`, `shared_resume`,
  `shared_resume_latest`).
- Queue **▶ Resume** control and `resumeOneDownload()` in `www/index.html`.
- `DowniEnginePlugin.resumeDropJob()`.
- `pausedJobs`, `pausedGrabs` / `PAUSED_KEY`, `handlePaused()`, `persistPausedRemove()`,
  `resumePausedJob()` in `DowniDownloadService`.
- `DownloadProgressListener.isPaused()` and `supportsPause()`.
- Python `PausedError`, all `isPaused()` polls, and the `.part` / `continuedl` continuation path.
- Resume-on-process-death behaviour: an interrupted grab is now discarded (stale registry entry
  and bytes deleted), never resumed.

### The rule

- **Do not reintroduce pause/resume under any name.** This includes "resume from where you left
  off", "continue download", "hold", "suspend", `.part`-based resumption, persisted resumable job
  state, or a notification action that stops a transfer without cancelling it.
- A cancel is final. A cancelled or interrupted transfer **restarts from zero** on the next grab.
- `nopart` stays `True` and `continuedl` stays `False` in `downloader.py`.
- `READ_THIS_BEFORE_UPGRADE.md` §7.1 and `GEMINI.md` carry the same ban.

**Why:** the owner does not want the feature. It also caused the N11/N12 truth defects (rows that
claimed a live state the service was not in), and it added a second state machine to the download
path for no user-requested benefit.

---

## D-002 — Fonts are permanently frozen

**Status:** CLOSED.
DOWNI Sans (modified Hubot Sans, OFL) and JetBrains Mono are final. No font, type-scale, or brand
typography change in any release. Do not "improve" or replace them.

---

## D-003 — The Anti-Repost Shield stays

**Status:** CLOSED — user-facing feature (updated in v3.10.0 / versionCode 63).
It must not be removed or disabled by default.

### What the code does:
- **Standard Lossless Shield (S2+, default ON):**
  - For MP4 containers with 1 H.264 video track (profile <= High) and 0 or 1 AAC audio track (`VideoUniquifier.java`), performs a software sample-by-sample remux via `android.media.MediaExtractor` and `android.media.MediaMuxer`, preserves orientation (`KEY_ROTATION`), and appends an ISO `free` box with 48 bytes of entropy from `SecureRandom` (`IsoBmff.java`).
  - For non-remuxable containers/codecs (including VP9/AV1 1440p/4K) or upon remux failure, copies input bytes verbatim, appends an ISO `free` box (MP4) or EBML `Void` element (WebM), and overwrites `moov.mvhd` timestamps (MP4).
  - Post-process output validation checks track count, dimensions, duration tolerance (±150ms), and sync flag on first video sample via `MediaExtractor`.
- **Opt-in Hardware Deep Creator Shield (`shieldTier = "deep"`, default OFF):**
  - Explicitly opt-in via Settings. When enabled, `DeepShieldProcessor.java` performs hardware-accelerated `MediaCodec` decode/re-encode (H.264/AAC) with automatic fallback to Standard Lossless S2+ if hardware encoding fails or is unsupported.
- If validation fails on either tier, original files are preserved unmodified.
- Settings toggle has an explanatory confirmation sheet when switching off to prevent accidental disabling.
- **Platform Effect:** The effect of these modifications on any platform's ingest, processing, duplicate detection, or distribution is completely untested. The code makes no claim to defeat, bypass, or evade detection on any service.

---

## D-004 — Out of scope, permanently

- Play Store track (AAB, targetSdk 35+, listing assets).
- x86_64 ABI and ABI splits.
- TikTok photo/carousel downloads.
- Cloud Boost / external relay.
- Light theme / theming rework.

These were rejected by owner ruling. Do not re-open them as "quick wins".

**2026-11-16 owner ruling — the accent switcher is removed.** The earlier approval of curated
dark `Lime` / `Cyan` / `Amber` presets is reversed. DOWNI ships with a **single fixed Electric
Lime brand** on OLED dark (the brand default, `#C6FF3D`). No accent picker, no `data-accent`
theme overrides, no stored `accent_palette`. Rationale: it does not make the download better and
it added QA surface for no functional gain. Do not reintroduce a theme switcher under any name.
The app icon/brand SVGs were always Lime and are unchanged.

---

## D-005 — Single source of truth for app version

**Status:** CLOSED — implemented in v3.8.0 (versionCode 60).
`android/app/build.gradle` is the single source of truth for `versionName` and `versionCode`.
Native plugins read from `BuildConfig` generated from `build.gradle`, eliminating hardcoded fallbacks.
The web UI dynamically queries the native app info rather than storing hardcoded version strings.
Enforced in CI via `ci/verify_version_parity.py`.


---

## D-005 — Zero-Cookie Anonymous Architecture

**Status:** CLOSED — owner ruling (v4.1 plan).
**Rule:** DOWNI remains **100% cookie-free and login-free**. Do not add user account login flows, WebView cookie harvesting, or `cookies.txt` session storage. Reliability must be achieved through per-platform pacing, adaptive cooldowns, public fallback endpoints, surgical retries, and automated `yt-dlp` updates.

---

## D-006 — No JavaScript runtime; YouTube works without one

**Status:** CLOSED — owner ruling 2026-11-28 ("fix the issue").

### The fact
Every JS runtime yt-dlp supports — **deno, node, bun, qjs** — is an external executable that yt-dlp detects by spawning `exe --version` (`yt_dlp/utils/_jsruntime.py`). Chaquopy cannot spawn a process on Android: the app previously died with **SIGSEGV inside `_posixsubprocess`** the first time the nightly touched a YouTube link. There is no in-process JS runtime to bundle. **Enabling `js_runtimes` is therefore not a fix — it is a crash.**

### The rule
- `js_runtimes` stays **empty everywhere**. All option dicts in `downloader.py` use `**_NO_JS_RUNTIME` so the policy cannot drift between inspect, download, playlist and diagnostics.
- YouTube reliability comes from the **surgical `tv_embedded` / `web_safari` player-client fallback** (`_youtube_client_retry_opts`), applied in both Inspect **and** the plain download path. This needs no JS challenge and no subprocess.
- A 403/bot gate is **not** fragment throttling: switch player clients first; keep the 3→1 fragment retry for genuine throttling. **Rate limits (429) are never retried** — unchanged.
- Do not add deno/node/bun/QuickJS executables, do not fetch remote EJS components, and do not claim an engine "health" badge here. `engine_info()` reports the runtime as `none (by design …)` — that is honest, not a defect.
- If YouTube later breaks, the remedy is a **new pinned yt-dlp nightly** qualified by CI — never a JS runtime.

### Guards
`tools/test_engine.py::TestNoJsRuntimePolicy` pins the policy: fallback preserves empty `js_runtimes`, a YouTube 403 uses the client fallback, and a 429 still fires exactly one request.
