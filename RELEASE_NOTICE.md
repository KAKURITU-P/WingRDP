# リリースノート / Release notes

## v1.4.2 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **実験的機能**: 詳細設定の「実験的機能を有効化する」下に **「スイベルモードを強制しない」ON/OFF**を追加。**既定OFF**。
- **セカンド画面不要**: ON時、セカンド画面が無い場合でもRDPをメイン画面で開始します。従来の「スイベル待ち」で止まりません。スイベル案内も表示しません。pending connectionでも開始できます。
- **Pad起動**: セカンド画面が無い場合はPad自動起動をスキップ。セカンド画面がある場合は、ON/OFFに関わらず従来どおりセカンド画面へPadを起動します。
- **変更しないもの**: OS側でスイベルモードへ切り替える操作は行いません。`requestedOrientation` のlandscape強制も維持。RDP / Input protocol / JNIは変更ありません。
- **バックアップ**: backup JSONに optional `swivelModeForceDisabled` を追加。従来backupは読み込み可能で、未指定時はOFF。
- **実機確認**: ON/OFF、セカンド画面無しでのRDP開始、Pad条件、スイベル案内、backup関連の実装確認。v1.4.2での追加実機確認はユーザー側でOK確認済み。
- バージョンは `versionCode 36` / `versionName 1.4.2` です。

### English

- **Experimental**: Added **Don't require swivel mode** ON/OFF under **Enable experimental features** in Settings. **Off by default**.
- **No secondary display required**: When on, RDP can start on the main display if no secondary display is available instead of waiting for swivel. The swivel guide is hidden. Pending connections can start.
- **Pad launch**: If no secondary display is available, Pad auto-launch is skipped. If a secondary display exists, Pad is launched there regardless of this toggle.
- **Unchanged**: The app does not switch the OS into swivel mode itself. Landscape `requestedOrientation` forcing remains. RDP, input protocol and JNI are unchanged.
- **Backup**: Optional `swivelModeForceDisabled` was added to backup JSON. Older backups remain readable and default it to off.
- **Verification**: ON/OFF, RDP startup without a secondary display, Pad conditions, swivel guidance and backup wiring checked. Real-device check for this v1.4.2 addition is user-confirmed.
- Version: `versionCode 36` / `versionName 1.4.2`.

## v1.4.1 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **RDP-UDPトグル**: 詳細設定に `RDP-UDP 通信` を追加。**既定OFF**。ONでFreeRDP3の reliable UDP multitransport（`TRANSPORT_TYPE_UDP_FECR` + `SOFTSYNC_TCP_TO_UDP`、`/multitransport:udp` 相当）を要求します。TCPフォールバックは維持。OFF時はmultitransportを明示無効化します。lossy UDP / `TRANSPORT_TYPE_UDP_PREFERRED` は使いません。
- **FreeRDP3 UDP対応**: FreeRDP 3.34.2 を `WITH_RDPEUDP=ON` で再ビルドし、同梱 `libfreerdp3` / `libfreerdp-client3` / `libwinpr3` を更新。音声出力は引き続き OpenSL ES `sys:opensles`、`WITH_AAUDIO=OFF`。FreeRDP3ではUDP multitransportを **experimental** と表示しています。
- **条件**: 接続先が reliable UDP (UDPFECR) を提示し、UDP到達性があり、direct TLS（gateway/proxy無し）である必要があります。利用できない場合はTCPのままです。UDP優先ではなく、UDP経路が使える場合に限り追加transportとして動作します。
- **バックアップ**: backup JSONに optional `rdpUdpEnabled` を追加。従来backupは読み込み可能で、未指定時はOFF。既存の `audioPlayback` / `audioQuality` / `connectionQuality` / `qualityCustom` 等は維持。JNI内部引数はRDP-UDP用に1項目追加。Input protocolは変更しません。
- **実機検証**: ONで `RDP-UDP connected` / `setting up a reliable UDP tunnel` / `UDP multitransport tunnel ready` / `protocol version 0x0101` / `MTU 1232` を確認。OFFではmultitransport系ログが出ずTCP経路。音声・GFX・`desktop resized`・clipboard活動・no crash・no invalid flagsを確認済みです。全回帰は引き続き実施してください。
- バージョンは `versionCode 35` / `versionName 1.4.1` です。

### English

- **RDP-UDP toggle**: Added `RDP-UDP transport` in Settings, **off by default**. When enabled it requests FreeRDP3 reliable UDP multitransport (`TRANSPORT_TYPE_UDP_FECR` + `SOFTSYNC_TCP_TO_UDP`, matching `/multitransport:udp`). TCP fallback remains. When disabled it explicitly disables multitransport. Lossy UDP and `TRANSPORT_TYPE_UDP_PREFERRED` are not requested.
- **FreeRDP3 UDP support**: Rebuilt FreeRDP 3.34.2 with `WITH_RDPEUDP=ON`, refreshing bundled `libfreerdp3`, `libfreerdp-client3` and `libwinpr3`. Audio output remains OpenSL ES `sys:opensles`; `WITH_AAUDIO=OFF`. FreeRDP3 marks UDP multitransport **experimental**.
- **Requirements**: Server reliable UDP (UDPFECR) offer, UDP reachability, direct TLS (no gateway/proxy); otherwise FreeRDP stays on TCP. This adds a UDP transport when available, not UDP-preferred static-channel tunneling.
- **Backup**: Optional `rdpUdpEnabled` was added to backup JSON. Older backups remain readable and default it to off. Existing `audioPlayback`, `audioQuality`, `connectionQuality`, `qualityCustom`, etc. remain. One JNI-internal argument was added for RDP-UDP; input protocol is unchanged.
- **Real-device verification**: With the toggle on, `RDP-UDP connected`, `setting up a reliable UDP tunnel`, `UDP multitransport tunnel ready`, `protocol version 0x0101`, `MTU 1232`. With it off, no multitransport logs; TCP path. Audio, GFX, `desktop resized`, clipboard activity, no crash, no invalid flags verified. Full regression testing still recommended.
- Version: `versionCode 35` / `versionName 1.4.1`.

## v1.4.0 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **正式リリース**: v1.3.8からのFreeRDP3移行を、音声再生・GFX描画を実機で確認した `v1.4.0` として正式公開します。新機能（RDP-UDP等）は含みません。
- **FreeRDP 3.34.2移行**: FreeRDP 2.11.2からFreeRDP 3.34.2へ更新し、FreeRDP3系のセキュリティ・不具合修正を取り込みました。3.33.1より前のFreeRDPに報告された脆弱性への対応を含みます。
- **ネイティブ構成**: Android NDKを26.3.11579264から29.0.14206865へ更新。FreeRDP2用 `libfreerdp2` / `libfreerdp-client2` / `libwinpr2` をFreeRDP3用 `libfreerdp3` / `libfreerdp-client3` / `libwinpr3` に置き換えました。
- **OpenSL ES音声出力**: リモート音声出力はFreeRDP 3.34.2のOpenSL ES backend（`sys:opensles`）を明示選択します。FreeRDP3のAAudio backendは無効化しています。既存の音声ON/OFF・低帯域（`quality:medium`）設定は維持し、音声形式を絞り込んで無音になる問題を避けます。
- **FreeRDP3初期化**: FreeRDP3が `PreConnect` 後にchannelを作り直すため `LoadChannels = freerdp_client_load_channels` を設定。`DesktopResize` で `gdi_resize()` を呼び、rdpsnd / cliprdr / RDPGFX、RDPGFX Reset Graphics PDUを安全に処理します。
- **GFX / 描画**: RDPGFX、MediaCodecによるH.264（接続先が対応・送信する場合）、RemoteFX、Software GDI描画を維持。`DesktopResize`、描画stride、画面リサイズ周りのFreeRDP3移行を修正しました。
- **クリップボード・入力・互換性**: テキストのみのclipboardを維持。CLIPRDRのformat-list flagを修正。WingRDPのJNI、Inputプロトコル、設定バックアップ（backup JSON）形式はv1.3.8から変更していません。
- バージョンは `versionCode 34` / `versionName 1.4.0` です。

### English

- **Stable release**: Publishing `v1.4.0` as the stable FreeRDP3 migration release from v1.3.8, with audio playback and GFX rendering verified on a real device. No new features (such as RDP-UDP) are included.
- **FreeRDP 3.34.2 migration**: Updated FreeRDP from 2.11.2 to 3.34.2, including upstream FreeRDP3 security and bug fixes. Fixes for vulnerabilities reported in FreeRDP versions older than 3.33.1 are included.
- **Native packaging**: Updated Android NDK from 26.3.11579264 to 29.0.14206865. Replaced FreeRDP2 `libfreerdp2`, `libfreerdp-client2` and `libwinpr2` with FreeRDP3 `libfreerdp3`, `libfreerdp-client3` and `libwinpr3`.
- **OpenSL ES output**: Remote audio output explicitly selects FreeRDP 3.34.2's OpenSL ES backend (`sys:opensles`); FreeRDP3 AAudio output is disabled. Existing audio on/off and Low bandwidth (`quality:medium`) settings are retained; audio formats are not pinned strictly, avoiding silence on hosts without a matching format.
- **FreeRDP3 initialization**: Set `LoadChannels = freerdp_client_load_channels` because FreeRDP3 recreates the channel manager after `PreConnect`. `DesktopResize` calls `gdi_resize()`. rdpsnd, cliprdr and RDPGFX are restored, and RDPGFX Reset Graphics PDU is handled safely.
- **GFX / rendering**: RDPGFX, MediaCodec H.264 (when offered and sent by the server), RemoteFX and Software GDI rendering are retained. `DesktopResize`, rendering-stride and desktop-resize handling were corrected for FreeRDP3.
- **Clipboard / input / compatibility**: Text-only clipboard remains. CLIPRDR format-list flags are corrected. WingRDP JNI, input protocol and backup JSON format are unchanged from v1.3.8.
- Version: `versionCode 34` / `versionName 1.4.0`.

## v1.4.0-pre4 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **プレリリース**: `v1.4.0-pre3` でも音声が出なかった問題を修正した `v1.4.0-pre4` です。実機で音声再生とGFX描画を確認済みです。
- **FreeRDP3再ビルド**: OpenSL ES backend だけを残すため `WITH_AAUDIO=OFF` で FreeRDP 3.34.2 を再ビルドし、APK同梱の `libfreerdp3` / `libfreerdp-client3` / `libwinpr3` を更新しました（旧libが入ったままになる問題を修正）。
- **channel初期化の修正**: FreeRDP3が `PreConnect` 後にchannelを作り直す際、`LoadChannels` 未設定で rdpsnd / cliprdr / RDPGFX が失われていました。`freerdp_client_load_channels` を設定し、音声・クリップボード・GFXを復帰させました。
- **GFXクラッシュの修正**: `DesktopResize` コールバックを追加し、RDPGFXのReset Graphics PDUで落ちる問題を修正しました。
- バージョンは `versionCode 33` / `versionName 1.4.0-pre4` です。

### English

- **Pre-release**: `v1.4.0-pre4` fixes the audio playback problem that remained in `v1.4.0-pre3`. Audio playback and GFX rendering were verified on a real device.
- **FreeRDP3 rebuild**: Rebuilt FreeRDP 3.34.2 with `WITH_AAUDIO=OFF` so OpenSL ES is the only audio backend, and refreshed the bundled `libfreerdp3`, `libfreerdp-client3` and `libwinpr3` (the APK had been carrying the old libraries).
- **Channel initialization fix**: FreeRDP3 recreates the channel manager after `PreConnect`; without `LoadChannels`, rdpsnd / cliprdr / RDPGFX were dropped. Set `freerdp_client_load_channels` to restore audio, clipboard and GFX.
- **GFX crash fix**: Added a `DesktopResize` callback so the RDPGFX Reset Graphics PDU no longer aborts the process.
- Version: `versionCode 33` / `versionName 1.4.0-pre4`.

## v1.4.0-pre3 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **プレリリース**: FreeRDP3移行版の音声不具合を切り分ける `v1.4.0-pre3` です。v1.3.8（FreeRDP2 + OpenSL ES）では音声が再生されるが `v1.4.0` 系では音声が出ない報告に対して、backend切り分けを行います。
- **OpenSL ES音声出力**: FreeRDP3のリモート音声backendを、FreeRDP3.34.2同梱のOpenSL ES backend（`sys:opensles`）へ明示選択するようにしました（`v1.4.0-pre2` の `sys:aaudio` から変更）。
- FreeRDP3 core、既存の音声ON/OFF・低帯域設定、JNI・Inputプロトコル・バックアップ形式は変更していません。
- バージョンは `versionCode 32` / `versionName 1.4.0-pre3` です。

### English

- **Pre-release**: `v1.4.0-pre3` continues isolating audio playback problems in the FreeRDP3 migration. Reports indicate audio plays in v1.3.8 (FreeRDP2 + OpenSL ES) but not in v1.4.0, so the backend is being checked.
- **OpenSL ES output**: Explicitly selects FreeRDP3.34.2's OpenSL ES backend (`sys:opensles`) for remote audio output (changed from `sys:aaudio` in `v1.4.0-pre2`).
- FreeRDP3 core, existing audio on/off and low-bandwidth settings, JNI, input protocol and backup JSON format are unchanged.
- Version: `versionCode 32` / `versionName 1.4.0-pre3`.

## v1.4.0-pre2 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **プレリリース**: `v1.4.0-pre1` の音声再生不具合を調査し、`v1.4.0-pre2` として切り分けます。実機での音声確認をお願いします。
- **AAudio音声出力**: FreeRDP3のリモート音声出力backendとして、FreeRDP3.34.2同梱のAAudio backend（`sys:aaudio`）を明示選択するようにしました。
- **低帯域音声**: 既存の「低帯域」設定では、音声形式を絞り込まず `quality:medium` のみを送る従来動作を維持しました。
- バージョンは `versionCode 31` / `versionName 1.4.0-pre2` です。

### English

- **Pre-release**: Investigating audio playback problems reported in `v1.4.0-pre1`; this ships as `v1.4.0-pre2`. Please check audio on a real device.
- **AAudio output**: Explicitly selects FreeRDP3.34.2's AAudio backend (`sys:aaudio`) for remote audio output.
- **Low-bandwidth audio**: The existing Low bandwidth setting still sends only `quality:medium`, without restricting audio formats.
- Version: `versionCode 31` / `versionName 1.4.0-pre2`.

## v1.4.0-pre1 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **プレリリース**: 本バージョンはV1.4.0のプレリリースです。安定版へ上げる前に実機での回帰確認を進めています。
- **FreeRDP 3.34.2移行**: FreeRDP 2.11.2からFreeRDP 3.34.2へ更新し、FreeRDP3系のセキュリティ・不具合修正を取り込みました。3.33.1より前のFreeRDPに報告された脆弱性への対応を含みます。
- **ネイティブ構成**: Android NDKを29.0.14206865へ更新。FreeRDP2用ライブラリをFreeRDP3用 `libfreerdp3` / `libfreerdp-client3` / `libwinpr3` に置き換えました。
- **互換性**: WingRDPのJNI・入力プロトコル・設定バックアップ形式は変更していません。新機能（RDP-UDP等）は含みません。
- バージョンは `versionCode 30` / `versionName 1.4.0-pre1` です。

### English

- **Pre-release**: This version is a V1.4.0 pre-release. Real-device regression checks are in progress before promoting it to a stable release.
- **FreeRDP 3.34.2 migration**: Updated FreeRDP from 2.11.2 to 3.34.2, including upstream FreeRDP3 security and bug fixes. Fixes for vulnerabilities reported in FreeRDP versions older than 3.33.1 are included.
- **Native packaging**: Updated Android NDK to 29.0.14206865. Replaced FreeRDP2 native libraries with FreeRDP3 `libfreerdp3`, `libfreerdp-client3` and `libwinpr3`.
- **Compatibility**: WingRDP JNI, input protocol and backup JSON format are unchanged. No new features (such as RDP-UDP) are included.
- Version: `versionCode 30` / `versionName 1.4.0-pre1`.

## v1.3.8 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **低帯域音声の修正**: リモート音声を「低帯域」にしたときに無音になる場合がある問題を修正しました（v1.3.7 プレリリースに対する修正）。音声形式を厳密に指定せず、品質モードのヒントのみを送るようにしました。
- バージョンは `versionCode 29` / `versionName 1.3.8` です。

### English

- **Low-bandwidth audio fix**: Fixed remote audio staying silent in Low bandwidth mode on some hosts (fixes the v1.3.7 pre-release). The audio format is no longer pinned strictly; only a quality-mode hint is sent.
- Version: `versionCode 29` / `versionName 1.3.8`.

## v1.3.7 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **プレリリース**: 本バージョンはプレリリースです。正式版として公開する前に実機での確認を進めています。
- **リモート音声の低帯域モード**: 「詳細設定」にリモート音声の品質（標準／低帯域）を追加しました。低帯域を選ぶとモノラル・低レートの音声を要求し、音声の帯域を抑えられます。接続先が対応する形式を提示しない場合は無音になることがあるため、その場合は「標準」をお使いください。
- バージョンは `versionCode 28` / `versionName 1.3.7` です。

### English

- **Pre-release**: This version is a pre-release. It is being checked on a real device before being published as a stable release.
- **Low-bandwidth remote audio**: Added a remote audio quality setting (Standard / Low bandwidth) in Settings. Low bandwidth requests mono, lower-rate audio to reduce audio bandwidth. If the host does not offer a matching format, audio may stay silent; use Standard in that case.
- Version: `versionCode 28` / `versionName 1.3.7`.

## v1.3.6 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **ログの接続元表示**: 隠しログで、正規 Input（Binder）とカスタム Input（TCP）の接続・切断を区別して表示するようにしました。片方が切断されても、もう一方の接続状態は消えません。
- **ログの自動スクロール**: ログが末尾に追従するようになりました。過去のログを読むために上にスクロールしている間は引き戻されず、ログを開いたときは末尾を表示します。
- **キー名表示**: キー入力イベントのログで、スキャンコードに対応するキー名を表示するようにしました（例: `KEY A sc=0x1E DOWN`）。修飾キーの単発入力や Unicode 入力も読みやすく表示します。
- バージョンは `versionCode 27` / `versionName 1.3.6` です。

### English

- **Input source in the log**: The hidden log now distinguishes connections and disconnections of the official Input (Binder) and custom Input (TCP). Disconnecting one no longer hides the other.
- **Log auto-scroll**: The log now follows the tail. It does not yank you back while you scroll up to read older lines, and opening the log shows the tail.
- **Key names in the log**: Key events now show the key name for the scancode (e.g. `KEY A sc=0x1E DOWN`). Modifier taps and Unicode input are also shown in a readable form.
- Version: `versionCode 27` / `versionName 1.3.6`.

## v1.3.5 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **スクロール慣性**: タッチパッドの2本指スクロール／右端スクロール帯を離したあと、慣性でスクロールが続くようにしました。「詳細設定」でオン／オフできます（既定はオフ）。
- スクロール慣性の設定はバックアップにも保存され、Display から Input へ `config` で伝達されます。
- **更新確認**: リポジトリ名変更後も更新を確認できるよう、リリースURLの検証方法を堅牢化しました。
- バージョンは `versionCode 26` / `versionName 1.3.5` です。

### English

- **Scroll inertia**: Two-finger scrolling and the right-edge scroll strip now keep scrolling with inertia after you lift your fingers. You can toggle this in **Settings** (disabled by default).
- The scroll inertia setting is included in backups and is sent to the Input app via the `config` event.
- **Update check**: Release URL validation was hardened so update checks keep working after a repository rename.
- Version: `versionCode 26` / `versionName 1.3.5`.

## v1.3.4 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- **クリップボード共有（テキスト）**: RDP 接続中、Android 側とリモート PC の間でコピーしたテキストを双方向に共有します。
- **画面消灯抑止**: RDP 接続中は画面がスリープしないようにしました。「詳細設定」でオン／オフできます（既定はオン）。
- **自動再接続**: 接続済みのセッションが予期せず切れた場合、指数バックオフ（約2秒から最大30秒）で最大10回まで自動再接続します。「切断」を押した場合は再接続しません。
- **スクロール設定**: タッチパッドの「スクロール速度」と「自然スクロール（方向反転）」を「詳細設定」から変更できるようにしました。
- 新しい設定はバックアップにも保存されます。
- バージョンは `versionCode 25` / `versionName 1.3.4` です。

### English

- **Clipboard sharing (text)**: Copying plain text on either side now syncs it in both directions while an RDP session is connected.
- **Keep screen on**: The display no longer sleeps during an RDP session. You can toggle this in **Settings** (enabled by default).
- **Automatic reconnect**: If an established session drops unexpectedly, WingRDP retries with exponential backoff (about 2 seconds up to 30 seconds) for up to 10 attempts. Pressing **Disconnect** disables reconnection.
- **Scroll settings**: **Scroll speed** and **Natural scrolling (reverse direction)** are now available in **Settings**.
- The new settings are included in backups.
- Version: `versionCode 25` / `versionName 1.3.4`.

## v1.3.3 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- カスタム画質で接続タイプを変更すると、その接続に合った推奨値（H.264 / RemoteFX / 圧縮 / エフェクト無効化 / フォントスムージング / デスクトップコンポジション）が自動で適用されるようにしました。適用後も各項目は個別に変更できます。
- ドキュメントの第一言語を英語に統一しました。日本語版は `README.ja.md` にあります。
- バージョンは `versionCode 24` / `versionName 1.3.3` です。

### English

- Changing the connection type in Custom quality now applies recommended values for H.264, RemoteFX, compression, disabling wallpaper/themes/animations, font smoothing and desktop composition automatically. Every option can still be adjusted afterwards.
- English is now the primary documentation language; the Japanese README is at `README.ja.md`.
- Version: `versionCode 24` / `versionName 1.3.3`.

## v1.3.2 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- 接続品質に **「カスタム」** を追加しました。接続タイプ（自動 / LAN / ブロードバンド高・低 / WAN / モデム）、H.264、RemoteFX、圧縮、壁紙・テーマ・アニメの無効化、フォントスムージング、デスクトップコンポジションを個別に設定できます。
- **RDP 接続中は画面を横向きに固定**しました。接続すると自動で横向きになり、切断すると縦の接続画面に戻ります。
- 自動解像度は横向きの画面サイズで接続します。
- カスタム画質の設定はバックアップにも保存されます。
- バージョンは `versionCode 23` / `versionName 1.3.2` です。

### English

- Added **Custom connection quality**. You can set the connection type (auto / LAN / broadband high or low / WAN / modem), H.264, RemoteFX, compression, disabling wallpaper, themes and animations, font smoothing and desktop composition individually.
- **RDP sessions now stay in landscape.** The screen rotates automatically when connecting and returns to the portrait connection form when disconnected.
- Auto resolution now uses the landscape display size.
- Custom quality settings are included in backups.
- Version: `versionCode 23` / `versionName 1.3.2`.

## v1.3.1 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- Android 操作モードで、パッドに触れてサブ画面へフォーカスが移ると、キーボード入力がメイン画面に届かず文字が入らない問題を修正しました。キーは常にメイン画面（display 0）へ明示して送ります。
- Android 操作モードで、Shift を押していない英字が大文字で入力される問題を修正しました。Shift を押したときだけ大文字になります。
- サブ画面のパッドがフォーカスを取れるようにし、ステータスバーとナビゲーションバーを隠すようにしました。下端のトラックパッド操作がホームジェスチャとして誤検出されにくくなります。
- RDP 接続中のキーボード／マウス操作は従来どおりです。
- Android 操作モードは引き続き実験的機能です。
- バージョンは `versionCode 22` / `versionName 1.3.1` です。

### English

- Fixed Android control mode losing keyboard input when touching the pad moved focus to the secondary display. Keys are now always injected into the main display (display 0).
- Fixed unshifted letters being sent as uppercase in Android control mode. Letters are uppercase only while Shift is held.
- The secondary-display pad can now take focus and hide the status and navigation bars, so trackpad input along the bottom edge is less likely to trigger the home gesture by mistake.
- Android control mode remains experimental.
- Version: `versionCode 22` / `versionName 1.3.1`.

## v1.3.0 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

Display と Input の両方を同じバージョンで使ってください。Shizuku は Android 操作モードを使うときだけ必要です。
Use both APKs from the same release. Shizuku is needed only for Android control mode.

### 日本語

- Shizuku を使った **「Android 操作モード」** を追加しました。詳細設定の「実験的機能を有効化する」を ON にすると接続画面に現れる「Android操作（実験的）」を ON にすると、WingPad から端末自体を操作できます。
- ON は、もう一度ボタンを押すまで続きます（Input の切断時や RDP 接続中には OFF になります）。これまでのプレリリースにあった「5 秒で自動 OFF」は廃止しました。
- ON の間、正規の WingRDP Input は端末にとって **本物の USB マウス・キーボード** として見えます。ポインターは Android 自身が描くため、入力欄をクリックしてもソフトキーボード（Gboard など）は出ません。左右クリック・スクロールも物理マウスと同じように効きます。
- RDP と Android 操作は同時に使えません。RDP 接続中に Android 操作を ON にすると、RDP を切断してから有効になります。
- ON の間、Input のキーボードは US 配列に切り替わります（OFF で通常の配列に戻ります）。Wing は物理キーボード用の JIS 配列を持たず、キーボードを常に US として解釈するためです。RDP 接続中は普段の配列です。Android 操作中は 半角/全角 と ￥ のキーは使えません。
- 仮想デバイスを作れない端末では、従来の方式（矢印カーソル表示・オーバーレイ権限が必要）に自動で切り替わります。
- 公式 Input の接続方式を、Display と同一署名のアプリだけが接続できる **署名権限付き Binder サービス** に変更しました。Android 13 では別アプリ間の abstract LocalSocket が SELinux（MCS）により拒否されるためです。イベントの JSON 形式は従来どおりです。
- Input は、Display が更新・再インストールされた後や入力の送信に失敗した後に、自動で接続し直すようになりました。
- TCP（`127.0.0.1:3390`）で接続する自作 Input は従来どおり RDP の操作に使えますが、Android の操作はできません。
- バージョンは `versionCode 21` / `versionName 1.3.0` です。

### English

- Added **Android control mode** powered by Shizuku. Turn on **Enable experimental features** in the Display settings, then turn on **Android control (experimental)** on the connection screen to control the device itself from the WingPad.
- It stays on until you tap the button again (it also turns off when the Input app disconnects or an RDP session starts). The 5 second auto-off of the pre-release is removed.
- While it is on, the official WingRDP Input looks to the device like a **physical USB mouse and keyboard**. Android draws its own pointer, so tapping a text field does not bring up the soft keyboard (Gboard and similar). Left/right clicks and scrolling work like a real mouse.
- RDP and Android control are exclusive. Turning Android control on while RDP is connected disconnects the RDP session first.
- While it is on, the Input keyboard switches to the US layout (back to the usual layout when off), because the device always resolves keyboards as US. RDP sessions keep the usual layout. The half/full-width and yen keys are not available during Android control.
- On devices where the virtual devices cannot be created, it falls back to the previous method (arrow pointer, overlay permission required).
- The official Input connects through a **signature-protected Binder service** that only apps signed with the same key can bind, because Android 13 rejects cross-app abstract LocalSockets under SELinux (MCS). The JSON event format is unchanged.
- Input reconnects by itself after Display is updated or re-installed, and after a failed send.
- Custom Input clients that connect over TCP (`127.0.0.1:3390`) can still control RDP, but cannot control Android.
- Version: `versionCode 21` / `versionName 1.3.0`.

## v1.2.10-pre — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- Input のトラックパッドで、下部の右クリックボタンを押したまま上の移動エリアを別指で動かすと、右クリックドラッグできるようにしました。左クリックボタン押下中も同様に移動できます。
- キーボードのタッチ判定を、矩形境界ではなくキー矩形までの距離ベースに変更し、Space付近で c/v など隣接キーが誤反応しにくくしました。
- キーボードとトラックパッドの間に少し余白を追加し、トラックパッド操作時に Space を誤タップしにくくしました。
- 直前に文字キー入力がない状態で Space を押し始めた場合、すぐ動かしたときだけトラックパッド操作として扱い、タップ/長押しは通常の Space 入力になるようにしました。Spaceからドラッグ開始した場合は誤右クリックを発生させません。

### English

- On the Input trackpad, you can now right-click-drag by holding the bottom-right click button and moving another finger in the upper movement area. The same movement works while holding the bottom-left click button.
- Changed keyboard hit detection to nearest-key-rectangle distance to reduce accidental c/v presses near Space.
- Added a small gap between the keyboard and trackpad to make accidental Space taps less likely.
- If Space is pressed when there was no recent non-Space key tap, only immediate movement is treated as trackpad input; tap/hold still sends normal Space. Dragging from Space no longer triggers an accidental right-click.

## v1.1.1 — 橋渡しリリース / Bridge release（旧 debug 鍵で署名 / signed with the old debug key）

### 日本語

既存ユーザーは上書き更新できます。

- Display に「詳細設定」（表示言語／キーボード配列／自動起動する入力アプリ）を追加しました。
- 接続先プリセットと詳細設定を JSON で書き出し／読み込みできるバックアップ機能を追加しました。
- `config` イベントで表示言語とキーボード配列を入力アプリへ通知するようにしました。
- ダーク背景で文字が見にくくなる設定画面と入力側トグルの配色を修正しました。

**正規鍵版 v1.2.0 への移行手順**

1. まず v1.1.1 に更新します。
2. Display の「詳細設定」→「バックアップを書き出す」で JSON を保存します。パスワード込みなら再入力は不要ですが、平文 JSON のため保管場所に注意してください。
3. **WingRDP（表示）と WingRDP（入力）の両方をアンインストール**します。
4. 正規鍵で署名された v1.2.0 の Display APK と Input APK をインストールします。
5. Display の「詳細設定」→「バックアップを読み込む」で保存した JSON を選択します。

パスワードなしで書き出した場合は、読み込み後に接続フォームで再入力してください。

### English

Existing users can update in place.

- Added **Settings** to Display for UI language, keyboard layout, and the auto-launched input app.
- Added JSON backup export/import for connection presets and Display settings.
- Display now sends UI language and keyboard layout to the input app through a `config` event.
- Improved text and toggle contrast on dark backgrounds.

**Migration to v1.2.0, signed with the release key**

1. Update to v1.1.1 first.
2. In Display, open **Settings → Export backup** and save the JSON file. Choose to include passwords to avoid re-entering them; the JSON is unencrypted, so store it safely.
3. **Uninstall both WingRDP (Display) and WingRDP (Input).**
4. Install the v1.2.0 Display and Input APKs signed with the release key.
5. In Display, open **Settings → Import backup** and select the saved JSON file.

If you exported without passwords, enter them again in the connection form after importing.

## v1.2.0 — 正規鍵リリース / Release-key build

### 日本語

**重要：旧鍵で署名されたアプリには上書き更新できません。** 上記の移行手順を行ってください。

- 署名鍵を WingRDP 専用の正規リリース鍵に変更しました（`CN=WingRDP, O=KAKURITU-P, C=JP`）。
- バックアップの書き出し／読み込みを Display の「詳細設定」へ移動しました。
- ダーク背景で文字が見にくかった設定画面の選択肢と入力側トグルの配色を修正しました。
- バージョンは `versionCode 10` / `versionName 1.2.0` です。

### English

**Important: this release cannot update apps signed with the old key in place.** Follow the migration steps in the v1.1.1 notes above.

- Switched to the dedicated WingRDP release signing key (`CN=WingRDP, O=KAKURITU-P, C=JP`).
- Moved backup export/import into **Settings** in the Display app.
- Improved text and toggle contrast on dark backgrounds.
- Version: `versionCode 10` / `versionName 1.2.0`.

## v1.2.1 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- `Win+D` / `Win+E` / `Alt+Tab` などの一回きりのシステムキー操作後に、修飾キーが次のキー入力まで残る問題を修正しました。
- `Shift` / `Alt` / `Win` は次のキー入力後に自動解除し、`Ctrl` は `Ctrl+C` → `Ctrl+V` のような連続操作のため固定を維持します。
- 修飾キーを 2 回タップして単独入力する操作は従来どおりです。
- US 配列の記号ヒントと記号レイヤーの重複を修正し、`:` `"` `<` `>` `?` を長押しで入力できるようにしました。JIS 配列のキー配置は変更していません。

### English

- Fixed one-shot system key combinations such as `Win+D`, `Win+E`, and `Alt+Tab` leaving modifiers latched for the next key.
- `Shift`, `Alt`, and `Win` now unlatch after the next key; `Ctrl` remains latched for sequences such as `Ctrl+C` → `Ctrl+V`.
- Double-tapping a modifier to send it by itself continues to work as before.
- Corrected US-layout symbol hints and duplicates, and enabled long-press input for `:` `"` `<` `>` `?`. The JIS key layout is unchanged.

## v1.2.2 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- 縦画面の「詳細設定」で項目の下に白い空白が表示される問題を修正しました。ScrollView の背景色を揃え、表示領域を埋めるようにしました。
- 「設定を保存」を「設定を保存して戻る」に変更し、保存完了時にトーストを表示するようにしました。保存後に接続画面へ戻る動作は従来どおりです。

### English

- Fixed the white blank area below Settings items in portrait mode by matching the ScrollView background and filling the viewport.
- Renamed **Save settings** to **Save settings & return** and added a confirmation toast. Saving still returns to the connection screen.

## v1.2.9-pre — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- Input のトラックパッド下部に左/右クリック領域（スペースバー相当の高さ）を追加しました。押しっぱなしにも対応します。
- トラックパッド上部の長押しを、左クリック押下＋ドラッグに変更しました。指を離すと左ボタンを離します。上部タップの左クリック、2本指タップ右クリック、右端/2本指スクロールは維持しています。
- Display の詳細設定に「接続品質」プリセット（自動/バランス/低帯域）と「リモート音声」ON/OFF を追加しました。LTE など帯域が厳しい環境向けの調整です。設定はバックアップにも含まれ、次回接続から反映されます。

### English

- Added left/right click areas at the bottom of the Input trackpad (about the height of the spacebar). Press-and-hold is supported.
- Changed top-trackpad long press to left-button hold + drag. Releasing the finger releases the left button. Top tap left click, two-finger tap right click, and right-edge/two-finger scrolling are retained.
- Added Display settings for connection quality presets (Auto/Balanced/Low bandwidth) and remote audio ON/OFF. These are intended for constrained networks such as LTE. Settings are included in backups and apply on the next connection.

## v1.2.8 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- Display と Input の接続が確立済みの場合、Swivel の再検出などで Input を再起動しないようにしました。不要な再起動と接続の途切れを防ぎます。

### English

- Avoided relaunching WingRDP Input when the Display-to-Input connection is already established. This prevents unnecessary restarts and connection drops during swivel re-detection.

## v1.2.7 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- Display の詳細設定にカーソル速度スライダー（0.5〜3.0）を追加しました。設定はバックアップにも含まれ、Input へ `config` イベントで通知されます。
- Input のタッチパッド操作を整理しました。左端の左クリック領域を削除し、移動無しの長押しで右クリックするようにしました。2本指タップによる右クリックも維持しています。
- タッチパッドのガイド円を元のサイズ・位置・テキストに戻しました。
- Android 10 で Input が起動時にクラッシュする問題を修正しました（Activity.display は API 30 以降のため、Android 10 では windowManager.defaultDisplay を使用）。
- Display のアプリ追加画面で、Android 11 以降にランチャーアプリが一部しか表示されない問題を修正しました。

### English

- Added a cursor speed slider (0.5 to 3.0) to Display Settings. The value is included in backups and pushed to Input via the `config` event.
- Simplified Input trackpad gestures: removed the left-click strip and made long-press without movement a right click. Two-finger tap right click is retained.
- Restored the original trackpad guide circle size, position, and label.
- Fixed Input crashing on startup on Android 10 (API 29). Activity.display is API 30+, so the app now uses windowManager.defaultDisplay on Android 10.
- Fixed the Add input app picker showing only a subset of launcher apps on Android 11 and later.

## v1.2.6 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- Android 10（API 29）で Input が起動時にクラッシュする問題を修正しました。Activity.display は API 30 以降のみのため、Android 10 では windowManager.defaultDisplay を使う互換処理に切り替えました。
- Input のタッチパッド左端16%を左クリック領域にし、押したまま別指を動かすと左ドラッグできるようにしました。クリック指の微小なブレは 10dp のデッドゾーンで抑えます。
- タッチパッドのガイド円を元のサイズ・位置・テキストに戻しました。
- Display のアプリ追加画面で、Android 11 以降にランチャーアプリが一部しか表示されない問題を修正しました。

### English

- Fixed Input crashing on startup on Android 10 (API 29). Activity.display is API 30+, so the app now uses windowManager.defaultDisplay on Android 10.
- Made the leftmost 16% of the Input trackpad a left-click strip. Holding it while moving another finger performs a left drag; a 10dp dead zone filters small movements of the click finger.
- Restored the original trackpad guide circle size, position, and label.
- Fixed the Add input app picker showing only a subset of launcher apps on Android 11 and later.

## v1.2.5 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- Windows / RDP サーバーが送るカーソル画像とホットスポットを使うようにしました。カーソルの新規画像とキャッシュからの切替を反映し、Color / Large Pointer と20個のカーソルキャッシュを有効にしました。
- カーソルのマスク変換や JNI 連携の失敗を調査できるログを追加しました。サーバーが画像なしの既定カーソルを指定した場合はフォールバック矢印を使います。
- Display の「自動起動する入力アプリ」追加画面に、Android 11 以降でランチャーアプリが一部しか表示されない問題を修正しました。全アプリ閲覧権限は要求せず、ランチャーから起動できるアプリを検索対象にします。
- Input のタッチパッド左端16%を左クリック領域にしました。押したまま別の指で操作すると左ドラッグでき、クリック指の微小なブレは10dpのデッドゾーンで抑えます。
- タッチパッドのガイド円を移動領域へ配置し、左クリック／移動／スクロール／2本指タップの案内を追加しました。既存の右端スクロール、2本指スクロール、右クリック、長押しドラッグは維持しています。

### English

- Display now uses cursor images and hotspots sent by the Windows/RDP server. New and cached cursor shapes are applied, with Color Pointer, Large Pointer, and a 20-entry pointer cache enabled.
- Added diagnostics for cursor mask conversion and JNI delivery failures. The fallback arrow remains for a server-requested default pointer without a bitmap.
- Fixed the **Add input app** picker showing only a subset of launcher apps on Android 11 and later. The picker now queries launchable apps without requesting broad all-packages visibility.
- Made the leftmost 16% of the Input trackpad a left-click strip. Holding it while moving another finger performs a left drag; a 10dp dead zone filters small movements of the click finger.
- Moved the guide circle into the pointer-movement area and added labels for left click, movement, scrolling, and two-finger right click. Existing edge scrolling, two-finger scrolling, right click, and long-press drag are preserved.

## v1.2.4 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- リモート画面が表示領域に合わせて縦横別々に引き伸ばされる問題を修正しました。アスペクト比を保って表示し、余白は黒帯になります。
- 画面サイズの変更時にも、表示領域をアスペクト比に合わせて再計算するようにしました。
- カーソルの縦横比も維持し、RDP サーバーから届く Windows カーソル画像とホットスポットを使うようにしました。画像が送られない既定ポインターはフォールバック矢印を表示します。

### English

- Fixed the remote desktop being stretched independently in each dimension. It now preserves its aspect ratio and uses black letterboxing for unused space.
- Recalculates the fitted display area when the available screen size changes.
- Preserves cursor proportions and displays Windows cursor images and hotspots received from the RDP server. A fallback arrow is used when the server requests the default pointer without sending an image.

## v1.2.3 — v1.2.0以降から上書き更新可 / In-place update from v1.2.0 or later（同じ正規鍵 / same release key）

### 日本語

- ホスト欄で `host:port` 形式をサポートしました（ポート省略時は 3389）。
- ユーザー名欄の `DOMAIN\user` をドメインとユーザー名に分けて接続するようにしました。
- リモート解像度を「自動／1920×1080／1600×900／1280×720／任意」から選べるようにしました。
- 接続先プリセットとバックアップにポート・ドメイン・解像度を含めました。旧形式のデータも読み込めます。
- テーマを「端末に合わせる／ダークモード／ホワイトモード」から選べるようにしました。Display と WingRDP Input の両方に適用されます。
- 「更新を確認」と「オープンソースライセンス」を詳細設定の「アプリ情報」へ移動しました。
- 「保存せずに戻る」を追加し、「接続」と「設定を保存して戻る」を強調表示しました。
- 接続画面のプリセット選択を枠付きのボックスデザインに揃えました。
- 自動起動する入力アプリを既定アプリまたは登録済みアプリから選択し、追加／削除できるようにしました。
- Obtainium 向けに安定版 APK 名を `WingRDP-Display.apk` / `WingRDP-Input.apk` に固定しました。Obtainium には各 APK 用に2つ登録し、**Include prereleases はオフ**にしてください。

### English

- Added `host:port` support in the host field (port 3389 when omitted).
- The username field now accepts `DOMAIN\user` and passes the domain and username separately.
- Added remote-resolution presets: Auto / 1920×1080 / 1600×900 / 1280×720 / Custom.
- Connection presets and backups now include port, domain, and resolution. Older data remains supported.
- Added Follow device / Dark / Light theme selection for both Display and WingRDP Input.
- Moved **Check for updates** and **Open source licenses** to **App info** in Settings.
- Added **Back without saving** and emphasized **Connect** and **Save settings & return**.
- Matched the connection preset selector to the boxed design used in Settings.
- Auto-launch input apps can now be selected from the default app and registered apps, which can be added or removed.
- Fixed stable APK names as `WingRDP-Display.apk` / `WingRDP-Input.apk` for Obtainium. Register both APKs separately and keep **Include prereleases** disabled.
