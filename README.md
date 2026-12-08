# DOWNI

> **Grab any video. One tap. Zero clutter.**

DOWNI is a dark, fast Android downloader for video and audio. Copy a link, paste a link, or share
one to DOWNI — the file lands in your gallery, watermark-free. YouTube goes up to 1080p; other
sites get the best single file they actually serve.

[Website](https://mansoorjahmad.github.io/Downi/) ·
[Releases](https://github.com/MansoorjAhmad/Downi/releases) · [Changelog](CHANGELOG.md) · [Device test matrix](DEVICE_TEST.md)

---

## Three ways to grab

| | How it starts | What you get |
|---|---|---|
| **One-tap** | Copy a link anywhere. The banner already knows the title, the platform and the real quality list — tap **Grab now**. | The file downloads in the chosen lane. If that lane fails, DOWNI falls back down the list instead of ending in an error. |
| **Inspector** | Paste a link, or hit **Inspect** on the banner. | The thumbnail, the title and every real quality the link offers — you pick. |
| **DowniDrop** | Share → **DOWNI**, from any app. | A silent background grab. You never leave the app you were in. |

**Nothing downloads without a tap.** DOWNI never grabs a link you did not ask for.

## What it does

- **YouTube, TikTok, Instagram, X, Facebook, Reddit, Pinterest** — and anything that resolves to a
  direct media link (including TikTok photo-slide carousels and Instagram public video/photo posts).
- **100% Native Android UI & Engine** — Kotlin + Jetpack Compose + Room + DataStore + WorkManager +
  Chaquopy Python (`yt-dlp`), with zero WebView/Capacitor overhead.
- **Up to 4K on YouTube** — video and audio streams are merged on-device with Android's native
  `MediaMuxer` (zero ffmpeg).
- **Anti-Repost Shield** — Standard S2+ (lossless `MediaMuxer` / `IsoBmff`) and Deep Creator
  (`MediaCodec` + `EGL14`) with L3 verification reports and post-download Vault re-shielding.
- **In-App `Media3` Vault Player & Audio Extract** — preview saved media with speed controls,
  extract M4A audio natively, or share/repost in one tap.
- **Quick Settings Tile & DowniDrop** — grab from the notification shade or Android Share sheet.
- **Zero-Cookie Rate-Limit Defense** — per-platform pacing, 60s adaptive cooldowns, and public
  embed fallbacks without risking user accounts (`D-005`).

## 100% watermark-free

| Platform | Method |
|----------|--------|
| **YouTube & Shorts** | yt-dlp, up to 1080p muxed on device |
| **Instagram** | Clean MP4 — Reels, Stories, Posts |
| **TikTok** | Direct HD CDN (`hdplay`) — no bouncing watermark |
| **Facebook** | Clean CDN stream |
| **X (Twitter)** | Native video extraction |
| **Reddit / Pinterest** | Clean CDN streams |

## The app asks for very little

| Permission | Why |
|---|---|
| Internet | That is the whole job. |
| Notifications | Progress and completion. Asked for on your first grab, not at launch. |
| Foreground service | Keeps a download alive when you leave the app. |
| Install packages | The in-app updater installs the next version. |

**No accessibility access. No media read. No "manage all files".** A downloader that watches your
screen and reads your whole gallery is a hard sell. One that asks for a notification and nothing
else is easy.

## Install

Grab the APK from [Releases](https://github.com/MansoorjAhmad/Downi/releases/latest), allow
installs from your file manager, and install it. It updates over any earlier version — the signing
key is unchanged, so your settings and your downloads stay.

Requires Android 7.0 (API 24) or newer.

## Build it yourself

```bash
cd android
./gradlew assembleRelease
```

- This is a **native Kotlin + Jetpack Compose** app since v4.0.0. There is no `npm`, no Capacitor
  sync and no WebView — those instructions were removed with the old shell.
- `versionCode` / `versionName` live in `android/app/build.gradle` (single source of truth).
- Local release builds read `android/keystore.properties` (gitignored). CI uses the
  `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` secrets.
- Run the gates before tagging: `python tools/test_truth.py`, `test_titles.py`, `test_engine.py`,
  `python ci/verify_pin_parity.py`, `verify_version_parity.py`, and
  `cd android && ./gradlew testDebugUnitTest assembleDebug`.
- `DEVICE_TEST.md` is the on-device matrix, and **no release ships before it passes on a real
  phone**.
- Since Q1, every GitHub release must publish its APK's **SHA-256** — see `RELEASE_CHECKLIST.md`.

## Architecture

- **Kotlin + Jetpack Compose + Material 3** for the UI; **Room** for the queue, **DataStore** for
  settings, **WorkManager** for recovery, **Media3** for the in-app player.
- **Chaquopy Python 3.11** runs a pinned **yt-dlp nightly** on the device. No server, no account,
  no cookies, no tracking.
- **The engine is on the phone.** Resolution, the format cascade, the merge and the queue all run
  locally — the app only needs a network that can reach the platform.
- **Zero ffmpeg**: YouTube 1080p is merged with Android's own `MediaMuxer`; the Anti-Repost Shield
  uses `MediaExtractor` / `MediaCodec` (see `DECISIONS.md` D-003 and D-006).
- **Four tabs**: Grab, Queue, Vault, Settings. The Queue shows every grab, live and finished.

## The brand

Obsidian `#090B0D`, Graphite `#151A1E`, Electric Lime `#C6FF3D`, Ice White `#F4F7F8`. Dark only, by
design — there is no light mode and no AMOLED switch, on purpose.

**The launcher icon is the browser tab's own picture** — the Electric Lime tile with the Obsidian
mono mark — seated for the launcher's round mask so the mark lands centred.

**The type** is Hubot Sans for the interface, bundled locally as a variable font and renamed
*DOWNI Sans* under the OFL, and JetBrains Mono for every number — speed, ETA, size, version — with
ligatures switched off in the data layer so a value can never be rewritten. Both faces ship with
their licence text in `www/assets/vendor/`; nothing is fetched at runtime.

---

<div align="center">
  <sub>BUILT <b>DIFFERENT</b>. DESIGNED TO <b>LAST</b>.</sub>
</div>
