# DOWNI v4.1.0 — "Hardened & Fast" (versionCode 68)

> Draft for owner publication. Nothing is tagged or pushed by the agent.

## Install

Download `DOWNI-v4.1.0-release.apk`, allow installs from your file manager, install over v4.0.0 — settings and queue history are preserved.

**SHA256:** `7D4221EAE4BE0437EFF9EC1483BEA279CB3F9D5B4696F9B7A38914BE739E65D5`
**Signing certificate SHA-256:** `43:11:31:73:1D:7B:26:DA:DD:6D:C6:FF:A3:EF:33:78:53:F3:0A:63:DE:CB:B8:63:BC:EC:2A:61:BB:07:85:E5`

The in-app updater verifies both before installing. Do not publish a release without these two lines.

## What changed

- **YouTube extraction without a JavaScript runtime.** All yt-dlp JS runtimes spawn subprocesses and crash Chaquopy on Android; DOWNI now uses the `tv_embedded` / `web_safari` player-client fallback on both Inspect and download. D-006 records the decision permanently.
- **Verified updates.** Every APK must match the published SHA-256 and the pinned release signing certificate before install.
- **No more silent history loss.** Destructive Room migration fallback removed; schema exported; explicit migration in place.
- **Faster cold start.** Python no longer starts at launch — it loads on first Inspect/Grab/Settings action.
- **Rate limits survive a restart.** Platform cooldowns are persisted in DataStore and are now honoured by recovered queued downloads too.
- **Monotonic progress.** Progress writes use immutable snapshots and a single ordered writer.
- **Testable engine seam.** `Engine` interface added; coordinator and ViewModel no longer call Python directly.
- **Dependency auditing.** OSV check added to CI for the exact pinned yt-dlp/certifi versions.
- **Accessibility.** 48dp minimum touch targets on icon-only controls; reduced-motion respected; TalkBack click actions on the bottom navigation.
- **Local diagnostics log.** Optional, off by default, never uploaded.
- **Docs.** README rewritten for the native build; landing page published.

## Still owed before tagging

- Full 3-platform × 3-entry-point device matrix on the vivo V2058 (including a YouTube 403 reproduction).
- Cold start / idle frame measurement on that device.
- Instrumented accessibility test run on device.
- APK hash compared on-device against this SHA-256.
