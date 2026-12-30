[DOWNI](../README.md) / Installation

# Install DOWNI 4.3.1

**[Download the Android APK](https://github.com/MansoorjAhmad/Downi/releases/download/v4.3.1/DOWNI-v4.3.1-release.apk)** · 27.8 MB · Build 71

Requires Android 7.0 or later on ARM64 or ARMv7. Both architectures are in the same file.

## First install

1. Download `DOWNI-v4.3.1-release.apk` from the [official release](https://github.com/MansoorjAhmad/Downi/releases/tag/v4.3.1). The checksum and source archives are separate files.
2. [Verify the APK](#verify-the-apk) and open it from Downloads.
3. If Android asks, allow the browser or file manager you used to install apps. On older Android versions the setting may be called **Unknown sources**. You can turn this permission off after installing.
4. Tap **Install**, open DOWNI and [try your first capture](using-downi.md).

## Updating DOWNI

Download the official APK above and install it over your current official build. You don't need to uninstall first.

**Why an in-app update can fail.** The updater in 4.3.1 stores one incorrect byte in its signing certificate fingerprint. Earlier 4.x builds may also reject a correctly signed update. The published 4.3.1 APK itself has a valid signature. The source correction cannot change copies already installed.

If you see a signing error, download the official APK directly and verify it below. Let Android check the signature during installation. If Android rejects the update, stop and [report the exact error](https://github.com/MansoorjAhmad/Downi/issues/new/choose). Keep the installed copy and its data intact.

## Verify the APK

The published file is **27,831,411 bytes**. Compare its full SHA-256 with the [checksum file](https://github.com/MansoorjAhmad/Downi/releases/download/v4.3.1/DOWNI-v4.3.1-release.apk.sha256). If they differ, discard the download.

```text
e9fc38542b917e1129eb05ffd9bcb68acc7215d48d11ee7b5ad00b6206a0f44d
```

<details>
<summary>Calculate the file hash on a computer</summary>

Run the command for your system in the folder containing the APK.

**Windows PowerShell**

```powershell
Get-FileHash -Algorithm SHA256 .\DOWNI-v4.3.1-release.apk
```

**macOS**

```sh
shasum -a 256 DOWNI-v4.3.1-release.apk
```

**Linux** · Download the checksum to the same folder first.

```sh
sha256sum --check DOWNI-v4.3.1-release.apk.sha256
```

</details>

<details>
<summary>Check the signing certificate with Android SDK Build Tools</summary>

```sh
apksigner verify --print-certs DOWNI-v4.3.1-release.apk
```

The signer certificate SHA-256 is distinct from the file hash. Compare the certificate digest with the value below.

```text
431131731d7b26dadd6dc6ffa3ef337853f30a63decbb863bcec2a61bb0785e5
```

The package name is `com.omnidownloader.app`.

</details>
