# DOWNI Roadmap

_Updated 2026-12-08 · current build v4.3.0 (versionCode 70)_

Full release notes live in `CHANGELOG.md` and on GitHub Releases. Old plans and
audits are archived in `docs/archive/`.

## Shipped

| Version | Milestone |
|---|---|
| v3.6.0 | Obsidian frontend rebuild — one dark design system |
| v3.6.2 | Truth release — honest error causes, DOWNI Sans, faster cold start |
| v3.7.0 | Creator & clean release — first Anti-Repost Shield, clean titles |
| v3.8.0 | Shield S2 + engine integrity — pause/resume permanently banned |
| v3.10.0 | 4K/1440p lanes, IG 1080p DASH, audio tagging, subtitles, Deep Shield |
| v3.11.0 / .1 | Unified batch queue, playlist sheet, Instagram rate-limit fix |
| v4.0.0 | Native Kotlin + Compose rebuild, zero-cookie defense, Media3 Vault, carousels |
| v4.1.0 | Hardening: verified updates, Room migrations, performance, accessibility |
| v4.2.0 | Stealth Pass v2 (S2+ lossless + GPU Deep Ultra), unified progress, ShieldAdvisor |
| **v4.3.0** | **Spatial Glass** — zero bottom nav, frosted Haze glass everywhere, 3D-tilt media card with perimeter progress trace, 0 idle-frame aurora, playlist selection sheet |

## Now

v4.3.0 is shipped and `main` points at it. The UI language is Spatial Glass.
The open question is what v4.4 adds on top of it.

## Next candidates

- [ ] **Pick the v4.4 direction** from the 15-concept lab (`demos-4.3-next` on the Desktop): spatial, shader-driven, or instrument-style. Then write the v4.4 master plan.
- [ ] **Backfill `CHANGELOG.md`** for v4.1.0–v4.3.0 (it currently stops at v4.0.0; the notes exist on GitHub Releases).
- [ ] **Qualify the yt-dlp bump** on branch `chore/ytdlp-2026.12.6.3813.dev0` through the device matrix, then merge.
- [ ] **Updater rate-limit fallback:** unauthenticated `api.github.com` is limited to 60 req/h; fall back to the `releases/latest` HTML → `expanded_assets/<tag>` path while keeping SHA-256 and signing-cert verification.
- [ ] **Keep `DEVICE_TEST.md` current** on every release.

## Permanently out (do not re-open)

Play Store/AAB · x86 ABIs · light theme or accent switcher · Cloud Boost/relay ·
analytics/tracking · cookies or account sessions · pause/resume · JS runtimes.
See `DECISIONS.md` for the rulings.
