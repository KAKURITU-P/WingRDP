# WingRDP

> 📖 日本語版は [README.ja.md](./README.ja.md) をご覧ください。

An RDP client for the LG Wing in swivel mode. It shows your Windows PC on the main display and a keyboard and touchpad on the secondary display.

Latest release: [V1.4.2](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.4.2)

Display language and keyboard layout (JIS / US) can be changed in **Settings** in the Display app. By default they follow the device setting: Japanese devices get Japanese + JIS, all others get English + US.

## Install

1. Download **both the Display APK and the Input APK** from [GitHub Releases](https://github.com/KAKURITU-P/WingRDP/releases).
2. Install both APKs on your LG Wing. If Android asks, allow the app you used to open the APK to install apps.
3. Open the phone into swivel mode.

This app expects the LG Wing secondary display.

> **Important (signing key change)**: New releases are signed with a different key than the old debug builds. In-place updates are not possible: existing users must **uninstall both WingRDP (Display) and WingRDP (Input)** before installing the new APKs. Uninstalling removes saved presets and settings, so write them down first.

## Connect

1. Open **WingRDP (Display)**.
2. Select a saved connection from **Connection presets**, or enter the host name/IP address (`host:port` is also accepted; 3389 by default), username (`DOMAIN\user` is also accepted), and password, then choose a remote resolution.
3. To save a connection, enter a preset name and tap **Save connection**. Credentials are stored in encrypted storage on the phone.
4. Tap **Connect**. The RDP connection starts once the lower display is detected, then the input app selected in **Settings** opens there (**WingRDP (Input)** when nothing is selected).

Enable Remote Desktop on the Windows PC and make sure the phone can reach it over the same LAN or a VPN.

## Settings

Open **Settings** in the Display app to change:

- **Display language**: follow device / Japanese / English
- **Keyboard layout**: follow device / JIS / US
- **Theme**: follow device / dark / light. Applied to both Display and WingRDP Input.
- **Connection quality**: automatic / balanced / low bandwidth / custom
- **RDP-UDP transport**: optional reliable UDP multitransport when offered by the server. Falls back to TCP. Requires UDP reachability; **off by default**. FreeRDP marks UDP multitransport **experimental**
- **Remote audio**: on / off
- **Remote audio quality**: standard / low bandwidth, available when remote audio is on
- **Cursor speed** and **scroll speed**: adjust trackpad pointer and two-finger / scroll-strip scrolling speed
- **Natural scrolling**: reverse the scroll direction
- **Scroll inertia**: keep scrolling briefly after lifting fingers
- **Keep screen on during RDP**: prevent the display from sleeping while a session is connected
- **Auto-launch input app**: add apps via **Add**, then choose from the default or your added apps; the default launches WingRDP Input
- **Backup**: export/import connection presets (including port, domain and resolution) and the settings above as JSON
- **App info**: **Check for updates** and **Third-party licenses** live here
- **Experimental / Don't require swivel mode**: when on, RDP can start on the main screen if no secondary display is available; the swivel guide is hidden. Pad auto-launch still uses a secondary display when present. Off by default

**Connect** and **Save settings & return** use a light-blue primary button. Use **Back without saving** to discard changes.

Language, keyboard layout and theme are pushed to the input client with a `config` event. Reconnect the input app to apply changes (WingRDP Input reconnects when you leave Settings). A custom input app can be auto-launched on the lower display or started manually.

## Backup

Use **Export backup** in Display's **Settings** to save connection presets and Display settings to a JSON file. You can choose whether to include passwords (an included backup contains plain-text credentials, so store it safely). Use **Import backup** on the same screen to restore them.

See [RELEASE_NOTICE.md](RELEASE_NOTICE.md) for the migration steps when moving to the release-key build.

## Controls

### Keyboard

- The layout follows the device language: JIS for Japanese, US for other languages. Ctrl, Alt, and Win are on the bottom row.
- Tap `?123` for symbols; tap `ABC` to return to letters.
- Tap `Fn` for F1–F12, arrow keys, Home/End, Page Up/Down, and other editing keys.
- Long-press a key to type the faint symbol shown in its upper-left corner.
- Tap Ctrl / Alt / Shift / Win to latch a modifier; tap it again to send that key alone and unlatch it. Shift / Alt / Win unlatch automatically after the next key (e.g. Win+D or Alt+Tab). Ctrl stays latched, so tap it again when finished.
- `Fn` and `?123` / `ABC` are exclusive layer switches; only one can be active at a time.
- Choose JIS, US, or follow the device setting in Display **Settings**.

### Touchpad

- Move one finger in the center: move the pointer
- Tap once: left click
- Tap with two fingers: right click
- Long-press and move: drag
- Move one finger vertically in the right-edge strip: scroll
- Move two fingers: scroll

### Input controls

- **Display touch ON/OFF**: Enable or disable tapping the main display to click the remote PC. This does not affect the Input touchpad.
- **Haptics ON/OFF**: Toggle keyboard and touchpad vibration.
- **Disconnect**: End the RDP session.

## Android control mode

Use [Shizuku](https://shizuku.rikka.app/) to control the Android device itself from the WingPad keyboard and touchpad. This is an experimental feature separate from RDP.

- Install and start Shizuku beforehand.
- In Display, turn on **Enable experimental features** in Settings and save. The connection screen then shows **Android control (experimental)**; tap it to turn on. It stays on until you tap it again (it also turns off when the Input app disconnects or an RDP session starts).
- While it is on, the official WingRDP Input looks to the device like a **physical USB mouse and keyboard**. Android draws its own pointer, and tapping a text field does not bring up the soft keyboard (Gboard and similar).
- While it is on, the Input keyboard switches to the **US layout** (and returns to the layout chosen in settings when off). The device has no JIS layout for physical keyboards and always resolves attached keyboards as US. RDP sessions keep the usual layout.
- Because of that, the half/full-width and yen keys are not available during Android control. Switch the Japanese input method on the device itself.
- Only the official WingRDP Input can control Android. Display receives input through a signature-protected Binder service, so a custom Input connected over TCP can control RDP only.
- On devices where the virtual devices cannot be created, it falls back to the previous method, which shows an arrow pointer and needs the overlay permission (granted through Shizuku when possible; otherwise the "Display over other apps" settings screen opens).
- Some keys or coordinates may not be injectable depending on the device and OS version. Treat it as experimental.

## Check for updates

Tap **Settings → App info → Check for updates** in the Display app. If a newer release is available, the official GitHub release page opens. Download and install both the Display and Input APKs when updating.

### Automatic updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) can track stable GitHub releases for you. Stable APK filenames are fixed without a version number: `WingRDP-Display.apk` and `WingRDP-Input.apk`.

- [Add WingRDP (Display) to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.wingrdp.main%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FKAKURITU-P%2FWingRDP%22%2C%22author%22%3A%22KAKURITU-P%22%2C%22name%22%3A%22WingRDP%EF%BC%88%E8%A1%A8%E7%A4%BA%EF%BC%89%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22includeDrafts%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseTitlesFilter%5C%22%3Afalse%2C%5C%22filterReleaseNotesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseNotesFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22sortMethodChoice%5C%22%3A%5C%22date%5C%22%2C%5C%22useLatestAssetDateAsReleaseDate%5C%22%3Afalse%2C%5C%22releaseTitleAsVersion%5C%22%3Afalse%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22matchGroupToUse%5C%22%3A%5C%22%5C%22%2C%5C%22versionDetection%5C%22%3Atrue%2C%5C%22releaseDateAsVersion%5C%22%3Afalse%2C%5C%22useVersionCodeAsOSVersion%5C%22%3Afalse%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22includeZips%5C%22%3Afalse%2C%5C%22zippedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22includeTarballs%5C%22%3Afalse%2C%5C%22tarballedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22minimumUpdateAgeDays%5C%22%3A%5C%22%5C%22%2C%5C%22exemptFromBackgroundUpdates%5C%22%3Afalse%2C%5C%22skipUpdateNotifications%5C%22%3Afalse%2C%5C%22refreshBeforeDownload%5C%22%3Afalse%2C%5C%22detectionDateAsReleaseDate%5C%22%3Afalse%2C%5C%22trackOnly%5C%22%3Afalse%2C%5C%22appName%5C%22%3A%5C%22%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22%5C%22%2C%5C%22installerMode%5C%22%3A%5C%22%5C%22%2C%5C%22shizukuPretendToBeGooglePlay%5C%22%3Afalse%2C%5C%22allowInsecure%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22%5C%22%2C%5C%22about%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleRelease%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleVersion%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFailedChecks%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthArchived%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFilteredReleases%5C%22%3A%5C%22%5C%22%7D%22%2C%22overrideSource%22%3Anull%7D)
- [Add WingRDP (Input) to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.wingrdp.pad%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FKAKURITU-P%2FWingRDP%22%2C%22author%22%3A%22KAKURITU-P%22%2C%22name%22%3A%22WingRDP%EF%BC%88%E5%85%A5%E5%8A%9B%EF%BC%89%22%2C%22preferredApkIndex%22%3A1%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22includeDrafts%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseTitlesFilter%5C%22%3Afalse%2C%5C%22filterReleaseNotesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseNotesFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22sortMethodChoice%5C%22%3A%5C%22date%5C%22%2C%5C%22useLatestAssetDateAsReleaseDate%5C%22%3Afalse%2C%5C%22releaseTitleAsVersion%5C%22%3Afalse%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22matchGroupToUse%5C%22%3A%5C%22%5C%22%2C%5C%22versionDetection%5C%22%3Atrue%2C%5C%22releaseDateAsVersion%5C%22%3Afalse%2C%5C%22useVersionCodeAsOSVersion%5C%22%3Afalse%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22includeZips%5C%22%3Afalse%2C%5C%22zippedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22includeTarballs%5C%22%3Afalse%2C%5C%22tarballedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22minimumUpdateAgeDays%5C%22%3A%5C%22%5C%22%2C%5C%22exemptFromBackgroundUpdates%5C%22%3Afalse%2C%5C%22skipUpdateNotifications%5C%22%3Afalse%2C%5C%22refreshBeforeDownload%5C%22%3Afalse%2C%5C%22detectionDateAsReleaseDate%5C%22%3Afalse%2C%5C%22trackOnly%5C%22%3Afalse%2C%5C%22appName%5C%22%3A%5C%22%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22%5C%22%2C%5C%22installerMode%5C%22%3A%5C%22%5C%22%2C%5C%22shizukuPretendToBeGooglePlay%5C%22%3Afalse%2C%5C%22allowInsecure%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22%5C%22%2C%5C%22about%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleRelease%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleVersion%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFailedChecks%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthArchived%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFilteredReleases%5C%22%3A%5C%22%5C%22%7D%22%2C%22overrideSource%22%3Anull%7D)


1. In Obtainium, add `https://github.com/KAKURITU-P/WingRDP` as a GitHub source.
2. Set the APK filter to `WingRDP-Display.apk` and register the Display app.
3. Add the same URL again, set the APK filter to `WingRDP-Input.apk`, and register the Input app.
4. Leave **Include prereleases** off so the debug crash-investigation builds are ignored.

> Migrating from the old debug-key build still requires one manual step: export a backup first, uninstall both Display and Input, install the stable build, then import the backup (see [the signing key note](#install)).

## Troubleshooting

- **Input crashes without launching**: Check if WingRDP (Input) is added to the "Second Screen Apps" settings on your LG Wing.
- **Input opens on the main display**: Move it to the lower display, or reopen WingRDP Input from the app list while the phone is in swivel mode.
- **No secondary display is found**: Put the LG Wing in swivel mode, then reopen the Display app.
- **Cannot connect to the PC**: Check Remote Desktop settings, the host and port (3389 by default), username and password, Windows Firewall, and LAN/VPN connectivity.
- **APK update fails (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`)**: The signing key changed. Uninstall both Display and Input, then install the new APKs. Presets and settings are removed.

## Notes

- FreeRDP 3.34.2 provides RDPGFX / RemoteFX / optional reliable UDP multitransport. MediaCodec hardware-decodes H.264 when the server negotiates and sends H.264. Audio uses FreeRDP OpenSL ES.
- Plain-text clipboard content is shared in both directions while an RDP session is connected.
- If an established RDP session drops unexpectedly, WingRDP reconnects automatically with exponential backoff (up to 10 attempts). Pressing **Disconnect** stops reconnection.
- The negotiated codec depends on the RDP server.
- Developer and build instructions are in [BUILDING.md](BUILDING.md).
- To build a custom Input app, see the [input protocol specification and Kotlin sample](docs/INPUT_PROTOCOL.md). Select it as the auto-launch app in Settings, or launch it manually; it connects to Display directly.
- Archived per-version release notes are collected in [docs/release-notes](docs/release-notes/README.md).

## Related projects

WingRDP is the parent project in this family. It ships the Display app and the official Input app together, defines the input protocol, and pushes settings to Input clients via `config`.

Its child/sister custom Input projects are:

- [WingRDPad VN](https://github.com/KAKURITU-P/WingRDPad-VN) — Vol.1, a visual-novel-specialized Input app (TCP client).
- [WingRDPad FX](https://github.com/KAKURITU-P/WingRDPad-FX) — Vol.2 / FLX UI, a freely arrangeable generic pad (TCP client).

Both custom Inputs connect over TCP (`127.0.0.1:3390`, untrusted/RDP-only) and are developed and released independently of WingRDP releases.

## Third-party licenses

Open the Display app's connection form and tap **Third-party licenses** to view the full license texts bundled for FreeRDP and OpenSSL. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for versions and license details.
