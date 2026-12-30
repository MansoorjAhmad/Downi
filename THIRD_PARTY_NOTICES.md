# Third-Party Notices

DOWNI incorporates third-party open-source libraries, fonts, and runtime components. Each component remains governed solely by its own license terms. Nothing in DOWNI's proprietary [LICENSE](LICENSE) restricts any rights granted to you under these third-party licenses.

This inventory covers the packaged components in the official **DOWNI 4.3.1** release (build 71).

## Python & Embedded Runtime (via Chaquopy)

| Component | Version | License | Full Text & Upstream Source |
| :--- | :--- | :--- | :--- |
| **yt-dlp** | `2026.12.22.232701.dev0` | Unlicense (Public Domain) | [yt_dlp-LICENSE](licenses/yt_dlp-LICENSE) · https://github.com/yt-dlp/yt-dlp |
| **certifi** | `2026.10.23` | MPL-2.0 | [certifi-LICENSE](licenses/certifi-LICENSE) · Unmodified `cacert.pem` bundle; source at https://github.com/certifi/python-certifi/tree/2026.10.23 |
| **CPython** (`libpython3.11.so`, stdlib) | `3.11` | PSF-2.0 | https://www.python.org/psf/license/ · https://github.com/python/cpython/tree/3.11 |
| **Chaquopy SDK & runtime** | `17.2.0` | MIT | https://chaquo.com/chaquopy/ · https://github.com/chaquo/chaquopy |
| **setuptools** | `68.2.2` | MIT | [setuptools-LICENSE](licenses/setuptools-LICENSE) · https://github.com/pypa/setuptools |
| **pyelftools** | `0.26` | Public Domain | [pyelftools-LICENSE.txt](licenses/pyelftools-LICENSE.txt) · https://github.com/eliben/pyelftools |
| **OpenSSL** (`libcrypto_python.so`, `libssl_python.so`) | Bundled with Chaquopy `17.2.0` | Apache-2.0 | [Apache-2.0.txt](licenses/Apache-2.0.txt) · https://github.com/openssl/openssl |
| **SQLite** (`libsqlite3_python.so`) | Bundled with Chaquopy `17.2.0` | Public Domain | https://www.sqlite.org/copyright.html |
| **zlib / bzip2 / xz (`lzma`)** | Bundled with Chaquopy `17.2.0` | zlib / BSD-style / Public Domain (0BSD) | https://zlib.net/ · https://sourceware.org/bzip2/ · https://tukaani.org/xz/ |

## Android, Kotlin & UI Libraries

Licensed under **Apache License 2.0** ([Apache-2.0.txt](licenses/Apache-2.0.txt)), except where noted:

- **AndroidX** (`core-ktx`, `appcompat`, `core-splashscreen`, `activity-compose`, `navigation-compose`, `lifecycle`, `room`, `datastore-preferences`, `work-runtime-ktx`, `graphics-path`)
- **Jetpack Compose & Material 3** (BOM `2025.12.00`)
- **AndroidX Media3** (`exoplayer`, `transformer`, `effect`, `session`, `ui` — `1.7.1`)
- **Kotlin & kotlinx.coroutines** (`2.1.20` / `1.8.1`)
- **OkHttp** (`4.12.0`) — includes **The Public Suffix List** (`publicsuffixes.gz`), unmodified, licensed under **Mozilla Public License 2.0 (MPL-2.0)**: [okhttp-publicsuffix-NOTICE.txt](licenses/okhttp-publicsuffix-NOTICE.txt) · https://publicsuffix.org/list/public_suffix_list.dat · https://mozilla.org/MPL/2.0/
- **Coil 3** (`coil-compose`, `coil-network-okhttp` — `3.3.0`)
- **Haze** (`0.7.3`)

## Fonts

- **DOWNI Sans** (modified Hubot Sans) — **SIL Open Font License 1.1**: [OFL-HubotSans.txt](licenses/OFL-HubotSans.txt)
- **JetBrains Mono** — **SIL Open Font License 1.1**: [OFL-JetBrainsMono.txt](licenses/OFL-JetBrainsMono.txt)
- **Instrument Serif** (promotional artwork only) — **SIL Open Font License 1.1**: https://github.com/googlefonts/instrument-serif

## MPL-2.0 Source-Availability Notice

DOWNI distributes the following **unmodified** MPL-2.0-covered files:
1. `certifi` (`2026.10.23`, including `cacert.pem`) — source code available at https://github.com/certifi/python-certifi/tree/2026.10.23.
2. **Public Suffix List** (`publicsuffixes.gz`, bundled via OkHttp `4.12.0`) — source code available at https://publicsuffix.org/list/public_suffix_list.dat.

Under the terms of the Mozilla Public License 2.0 (https://mozilla.org/MPL/2.0/), using unmodified MPL-2.0 files does not require releasing DOWNI's proprietary source code. All MPL-2.0 notices and upstream source references are preserved above.
