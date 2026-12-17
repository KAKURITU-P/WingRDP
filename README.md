# WingRDP

[日本語](README.ja.md) | [Portal](https://kakuritu-p.github.io/W2IN-Family/)

Use your LG Wing's two screens for PC remote control: the remote Windows desktop stays on the main screen while a keyboard and touchpad stay on the second screen. Built for LG Wing users who want to operate a Windows PC without covering the desktop with on-screen controls.

- **Good for**: LG Wing swivel-mode users controlling a Windows PC over RDP.
- **What you get**: Split display/input on two physical screens, with JIS/US keyboard, touchpad gestures, saved connection presets, and optional custom Input apps.

<img src="docs/images/desktop-standard.png" alt="WingRDP on an LG Wing: the remote desktop on the main screen and the Input panel on the second screen" width="480">

*WingRDP on the LG Wing: the remote desktop uses the main screen, and the Input panel uses the second screen.*

## Get started

- **Download**: [Latest release](https://github.com/KAKURITU-P/WingRDP/releases/latest) (download both Display and Input APKs)
- **Requirements**: LG Wing (swivel mode / secondary display), a Windows PC with Remote Desktop enabled
- **Install**: Install both `WingRDP-Display.apk` and `WingRDP-Input.apk`, then open the phone in swivel mode.

Verify the APKs on the release page before installing. Stable release filenames are fixed: `WingRDP-Display.apk` and `WingRDP-Input.apk`.

## Overview

WingRDP is an RDP client designed for the LG Wing's two screens. The Display app connects to a Windows PC over RDP (FreeRDP) and shows the remote desktop on the main screen. The Input app provides a keyboard and touchpad on the secondary screen and can be replaced by a compatible custom Input app.

## Key features

- **Two-screen RDP control**: Remote desktop on the main display, keyboard and touchpad on the secondary display.
- **Keyboard and touchpad**: JIS/US layouts, modifier keys, function/symbol layers, tap/drag/scroll gestures, and adjustable pointer/scroll settings.
- **Connection settings**: Saved presets, `host:port` / `DOMAIN\user` input, remote resolution, quality, optional RDP-UDP transport, remote audio, and backup/import.
- **Custom Input apps**: Select an auto-launch Input app in Settings. Compatible custom Inputs can connect to Display over local TCP for RDP input.
- **Update checks**: In-app update check and fixed APK names for Obtainium tracking.
- **Android control mode (experimental)**: Optional Shizuku-based mode for controlling the Android device itself with the official Input app. It is separate from RDP and off by default.

## Compatibility

| Item | Requirement / note |
| --- | --- |
| Device | LG Wing with swivel-mode secondary display |
| PC | Windows PC with Remote Desktop enabled and reachable over LAN/VPN |
| Apps | Install both Display and Input APKs |
| Input protocol | Local TCP `127.0.0.1:3390` for compatible custom Input apps (RDP input only) |
| Languages | Japanese / English |

## Usage

1. Open **WingRDP (Display)** and enter/select a connection (host, username, password, resolution). Save a preset if needed.
2. Tap **Connect**. After the secondary display is detected, the selected Input app opens on the lower display.
3. Use the Input app keyboard/touchpad to operate the remote PC. Use **Disp touch ON/OFF**, **Haptics ON/OFF**, and **Disconnect** as needed.
4. Open **Settings** for language, keyboard layout, theme, quality, audio, scroll/cursor options, backup, and custom Input app selection.

For detailed controls and settings, see [docs/INPUT_PROTOCOL.md](docs/INPUT_PROTOCOL.md) and [docs/release-notes](docs/release-notes/README.md).

<img src="docs/images/connection-settings.webp" alt="Connection settings with saved connection presets" width="240">

*Connection settings: manage saved presets and connection options.*

### Example

<img src="docs/images/WingRDP-task-manager-standard.png" alt="Task Manager running on the remote desktop while the Input panel stays on the second screen" width="400">

*Example: Task Manager on the remote PC, with the Input panel still on the second screen.*

### Custom Input examples

The remote desktop stays on the upper screen; choose the lower-screen Input panel for the task.

| VN-oriented | Freely arranged |
| --- | --- |
| <img src="docs/images/desktop-vn.png" alt="WingRDP with the WingRDPad VN custom Input" width="240"> | <img src="docs/images/desktop-fx.png" alt="WingRDP with the WingRDPad FX custom Input" width="240"> |
| WingRDPad VN | WingRDPad FX |

## Security and limitations

- **Signing key change**: Current releases use a different signing key than old debug builds. In-place update is not possible; uninstall both Display and Input before installing the new APKs. Uninstalling removes saved presets/settings, so back them up first.
- **Custom Input / local TCP**: The local TCP input channel (`127.0.0.1:3390`) is for compatible custom Inputs and is not an authenticated public interface. Only the official signed WingRDP Input can use the signature-protected Android control path.
- **RDP-UDP transport**: Optional and off by default; requires UDP reachability and depends on server support.
- **Android control mode**: Experimental, requires Shizuku, and behavior may vary by device/OS version. Some keys/coordinates may not be injectable.
- **Troubleshooting**: If Input crashes or opens on the main display, check LG Wing second-screen app settings and relaunch in swivel mode. If connection fails, check Remote Desktop, host/port (default 3389), credentials, firewall, and LAN/VPN.

## Related projects

- [WingRDPad VN](https://github.com/KAKURITU-P/WingRDPad-VN) - Visual-novel-oriented custom Input (legacy TCP).
- [WingRDPad FX](https://github.com/KAKURITU-P/WingRDPad-FX) - Customizable pad Input (legacy TCP).
- [SWingRDP](https://github.com/KAKURITU-P/SWingRDP) - Android RDP client that reuses WingRDP Input assets without depending on the LG Wing.
- [W2IN Family portal](https://kakuritu-p.github.io/W2IN-Family/)

## Documentation and development

- User/developer notes: [BUILDING.md](BUILDING.md), [docs/INPUT_PROTOCOL.md](docs/INPUT_PROTOCOL.md), [RELEASE_NOTICE.md](RELEASE_NOTICE.md)
- Release notes: [GitHub Releases](https://github.com/KAKURITU-P/WingRDP/releases) and [docs/release-notes](docs/release-notes/README.md)

## License and notices

Apache License 2.0. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
