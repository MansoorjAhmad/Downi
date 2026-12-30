[DOWNI](../README.md) / Privacy

# What DOWNI accesses

DOWNI 4.3.1 resolves links, manages the queue, combines compatible streams and plays saved media on your device. It does not require a DOWNI account or imported browser cookies.

## When the app connects

- **Previews and downloads.** The source platform, thumbnail hosts and media servers can receive requests, including the link or item ID and your network address. A preview can make a request before you tap Capture. TikTok resolution can use the third-party service TikWM.
- **Updates.** Update and engine pack checks contact GitHub. The app can download release files from GitHub’s delivery network.
- **Optional tools.** SponsorBlock lookups use a video ID hash prefix. Running network diagnostics contacts test services and source platforms.

**Clipboard Link Detection** is enabled by default. Turn it off in Settings if you prefer to share links explicitly. **Local Diagnostics Log** is opt-in and stores counters on your device. Review anything you copy before sharing it. Queue and Vault history can contain media titles and URLs.

## Android permissions

| Access | Purpose |
| --- | --- |
| Internet and network state | Load metadata, transfer files and check connectivity. |
| Notifications | Show progress and completion. Android versions with a notification prompt ask when a capture starts. |
| Foreground services and wake lock | Support long transfers and media playback in the background. |
| Storage | Save through Android’s media system or your chosen folder. The manifest also declares legacy write access through Android 10 (API 29). |
| Install packages | Hand a verified update to Android’s installer. Android controls installation. |
| Boot completed | Allow scheduled background work to be restored after a restart. |

The release manifest requests neither accessibility service access nor broad access to all files. Android libraries add some background-work permissions during packaging.
