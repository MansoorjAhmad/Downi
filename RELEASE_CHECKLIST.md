# DOWNI release checklist (v4.1.0+)

Since Q1, the in-app updater **refuses any release that does not publish a SHA-256 checksum** and **refuses any APK not signed by the pinned release certificate** (`43:11:31:73:…:85:E5`).

## Required in every GitHub release

1. Body must contain a line:
   ```
   SHA256: <64 hex characters of the signed release APK>
   ```
   or attach a `<name>.sha256` asset containing that line.
2. Compute after signing, never before:
   ```powershell
   Get-FileHash -Algorithm SHA256 DOWNI-v4.1.0-release.apk
   ```
3. Verify the signing certificate:
   ```powershell
   keytool -list -v -keystore <store> -alias <alias> | Select-String SHA256
   ```
   It must equal `43:11:31:73:1D:7B:26:DA:DD:6D:C6:FF:A3:EF:33:78:53:F3:0A:63:DE:CB:B8:63:BC:EC:2A:61:BB:07:85:E5`.
4. `versionName` / `versionCode` come only from `android/app/build.gradle`.
5. Run all gates in `v4.1.0_PLAN.md` §8 before tagging. Tagging/publishing remains owner-only.
