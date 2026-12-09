# TODO / 引継ぎメモ（2026-12-09 v1.4.1 時点）

## 現在地

- プロジェクト: LG Wing スイベルモード専用 RDP クライアント
- FreeRDP **3.34.2**（FreeRDP3移行済み）
- Android NDK **29.0.14206865**
- 2 アプリ構成:
  - `main-client/` = **WingRDP (Display)** — RDPセッション表示
  - `input-pad/` = **WingRDP (Input)** — キーボード + タッチパッド
- アプリ間入力: local TCP `127.0.0.1:3390`（行区切り JSON）
- **LG Wing 以外の端末は動作想定外**
- **Input はセカンドスクリーン（Display 4）に表示されていないと動作しない**
- `main` / original project は未変更。feature release用branchはrelease後削除。

### Release

- **WingRDP v1.4.1 published**
- tag `v1.4.1`
- `versionCode 35` / `versionName 1.4.1`
- GitHub Release:
  - `WingRDP-Display.apk`
  - `WingRDP-Input.apk`
  - digest / size確認済み
- `releases/latest = v1.4.1`
- previous stable `v1.4.0`
- original stable `v1.3.8`（FreeRDP 2.11.2）からのFreeRDP3移行

### v1.4.0 / v1.4.1 実装済み

- FreeRDP 2.11.2 → FreeRDP 3.34.2
- FreeRDP2 lib → `libfreerdp3` / `libfreerdp-client3` / `libwinpr3`
- `WITH_OPENSLES=ON`
- **`WITH_AAUDIO=OFF`**
- remote audio `sys:opensles`（OpenSL ES）
- FreeRDP3 `LoadChannels = freerdp_client_load_channels`
- FreeRDP3 `DesktopResize` → `gdi_resize()`
- RDPGFX + MediaCodec H.264 + RemoteFX + Software GDI
- cliprdr reliability / format-list flag
- render source stride / desktop resize
- reconnect-safe WLog
- **RDP-UDP optional**（v1.4.1、既定OFF）
  - `WITH_RDPEUDP=ON`
  - `FreeRDP_SupportMultitransport`
  - `FreeRDP_SupportMultitransportUdp`
  - `FreeRDP_MultitransportFlags = TRANSPORT_TYPE_UDP_FECR | SOFTSYNC_TCP_TO_UDP`
  - FreeRDP3 `/multitransport:udp` 相当
  - TCP fallback
  - no lossy UDP / no `TRANSPORT_TYPE_UDP_PREFERRED`
  - backup JSON `rdpUdpEnabled`
  - FreeRDP3 marks UDP multitransport **experimental**

## 環境

| 項目 | 場所 / 値 |
|---|---|
| WingRDP worktree | `H:\AIcoder\Bionic\WingRDP-freerdp3` |
| Original project（触らない） | `D:\windows\Documents\デフォルトプロジェクト\LG-WING-SwivelMode-RDP-Client` |
| Android SDK | `H:\AIcoder\LGWingRDP\android-sdk` |
| NDK | `29.0.14206865` |
| FreeRDP source | `C:\Users\kobai\AppData\Local\Temp\opencode\freerdp3` |
| FreeRDP build | `C:\Users\kobai\AppData\Local\Temp\opencode\freerdp3-build-arm64-ndk29-opensles-udp` |
| FreeRDP prefix | `H:\AIcoder\LGWingRDP\freerdp3-link-prefix-opensles-udp` |
| FreeRDP version | `3.34.2` |
| OpenSSL | `1.1.1w` (`H:\AIcoder\LGWingRDP\openssl-src-111`) |
| JDK | 17 |
| compileSdk / targetSdk / minSdk | 34 / 34 / 28 |

### App build

```powershell
$env:JAVA_TOOL_OPTIONS='-Dfile.encoding=UTF-8'
.\gradlew.bat --no-daemon `
  "-PFREERDP_INSTALL_ROOT=H:/AIcoder/LGWingRDP/freerdp3-link-prefix-opensles-udp" `
  :main-client:assembleRelease :input-pad:assembleRelease
```

### FreeRDP3 rebuild flags（検証済み）

```text
ANDROID_ABI=arm64-v8a
ANDROID_PLATFORM=android-28
CMAKE_BUILD_TYPE=Release
WITH_OPENSSL=ON
WITH_MBEDTLS=OFF
WITH_CLIENT=ON
WITH_CLIENT_COMMON=ON
WITH_SERVER=OFF
WITH_CHANNELS=ON
WITH_CLIENT_CHANNELS=ON
WITH_SERVER_CHANNELS=OFF
WITH_MEDIACODEC=ON
WITH_OPENSLES=ON
WITH_AAUDIO=OFF
WITH_RDPEUDP=ON
WITH_FFMPEG=OFF
WITH_SWSCALE=OFF
WITH_CAIRO=OFF
WITH_OPENH264=OFF
WITH_DSP_FFMPEG=OFF
WITH_DSP_EXPERIMENTAL=OFF
WITH_KRB5=OFF
WITH_PCSC=OFF
WITH_CUPS=OFF
WITH_AAD=OFF
WITH_GSM=OFF
WITH_JPEG=OFF
WITH_PNG=OFF
WITH_MANPAGES=OFF
BUILD_TESTING=OFF
```

FreeRDP3の `libfreerdp3` / `libfreerdp-client3` / `libwinpr3` を `main-client/src/main/jniLibs/arm64-v8a/` へ反映する。

## 完了済み（要点）

- 環境構築、OpenSSL 1.1.1w arm64、FreeRDP3 Android arm64
- JNI、GDI/RDPGFX rendering、cursor、input queue、clipboard text
- keyboard / touchpad、Input auto-launch、connection presets
- backup JSON、optional password、`rdpUdpEnabled`
- profile encryption（Android Keystore-backed EncryptedSharedPreferences）
- audio output、audio ON/OFF、low-bandwidth `quality:medium`
- auto reconnect、keep screen on、scroll speed / natural scroll
- release key、release signing、version/tag/assets
- v1.4.0-pre1..pre4 → v1.4.0 → v1.4.1 release
- v1.3.8以前のreleases、v1.2.x / v1.3.x releases

## 残タスク

### v1.4.1 full regression

- [ ] audio ON/OFF / standard / low-bandwidth
- [ ] H.264 hardware decode / RemoteFX / GFX
- [ ] rendering + desktop resize regression
- [ ] clipboard actual copy/paste（both directions）
- [ ] backup export/import restore + older backup `rdpUdpEnabled=false`
- [ ] reconnect（RDP-UDP OFF/ON）
- [ ] connection quality presets + remote audio field testing（LTE、latency、音ズレ、画質）

### RDP-UDP verification

- [x] OFF時はmultitransportを要求しない
- [x] ON時 reliable UDP + Soft-Sync tunnel ready（`protocol version 0x0101`, `MTU 1232`）
- [x] audio / GFX / cliprdr logs continue on tested server
- [ ] server reliable UDP offered / not offered
- [ ] UDP blocked → **TCP fallback explicitly verified**
- [ ] UDP reachability / firewall / Windows-side RDP-UDP
- [ ] direct TLS vs gateway / proxy
- [ ] server-specific regression
- [ ] FreeRDP experimental issue tracking

### Code / docs

- [ ] `Authenticate` → `AuthenticateEx`
- [ ] `BUILDING.md` FreeRDP3 rebuild手順を完全再現手順まで補完
- [ ] Trackpad acceleration curve / two-finger scroll speed実機調整
- [ ] Input haptics / Disp touch settings をbackup対象にするか判断
- [ ] `nativeUnicodeKey` supplementary Unicode / surrogate-pair対応か判断
- [ ] `CF_TEXT` fallback時のANSI / UTF-8変換確認

## 再発注意

### FreeRDP3

- **`freerdp_context_new`（core）だけではclient channelsは読み込まれない。**
  FreeRDP3は `PreConnect` 後にchannel managerを作り直す。`instance->LoadChannels = freerdp_client_load_channels` を必ず設定する。
- `PreConnect` で `freerdp_client_load_addins(instance->context->channels, s)` を呼び、channelをsettingsへ登録する。それだけでは不十分。
- `LoadChannels` が無いと `rdpsnd` / `cliprdr` / `RDPGFX` が消え、音声が出ず、clipboard/GFXも初期化されない。
- `DesktopResize` 未設定でRDPGFX Reset Graphics PDU時に `WINPR_ASSERT(update->DesktopResize)`。`gdi_resize()` を呼ぶ。
- `gdi_graphics_pipeline_init()` はRDPGFX connected時。`context->GetSurfaceIds` はFreeRDP3 pluginが設定する。
- `rdpsnd` backendは `sys:opensles`。AAudioは無効。FreeRDP3では `sys` 未指定時AAudio優先のため明示する。
- `rdpsnd` は static + dynamic 登録済み。低帯域は `quality:medium`、音声formatを固定して無音になる問題を避ける。
- `CLIPRDR_FORMAT_LIST.common.msgFlags = 0`。`CB_RESPONSE_OK` を立てるとFreeRDP3 invalid-flags警告。
- UDP有効時 `SupportMultitransport*` + flagsを明示。OFF時はFreeRDP3 default ONでもfalse/0へ戻す。
- FreeRDP3 `WITH_RDPEUDP` はexperimental。UDP failureはTCP継続。
- `WINGRDP` FreeRDP3 libsは `jniLibs` にtracked。FreeRDP再ビルドだけではAPKは更新されない。prefixからcopyする。

### JNI

- `GetMethodID` signature typoはCheckJNI abort。`onCursorBitmap` は `[BIIII`。
- `WingContext` は `freerdp_context_new` が確保した context をそのまま使う。
- `freerdp_context_free` がcontextをfreeする。自前 `free` 禁止。
- input JNIは `g_session_lock` を保持してqueue push（UAF回避）。
- FreeRDP authentication `password` をlogに出さない。一時secretはworktreeへcopyしてもcommitせず、終了後delete。
- JNI internal args追加時はKotlin external / native宣言 / call site / testsを揃える。

### Build

- NDK26.3ではFreeRDP3 `h264_mediacodec.c` の `AMEDIACODEC_BUFFER_FLAG_KEY_FRAME` 不在。NDK29を使う。
- `WITH_AAUDIO=OFF` でOpenSL ESのみ。
- `WITH_MEDIACODEC=ON` はFreeRDP experimental H.264/AAC注意。H.264利用はserver negotiation。
- release APKはDisplay + Input同version。
- `local.properties` / `keystore/wingrdp-release.jks` はgitignored、原本は元プロジェクト。作業完了後worktree copy削除。
- `git diff --check`、`aapt dump badging`、`apksigner verify`、SHA-256、GitHub asset digest、`releases/latest`。

### Second screen

- `WindowInsetsController.hide` は未対応端末でtry/catch。
- `exported=false` Activityへ `am start --display` はSecurityException。
- `ActivityOptions.setLaunchDisplayId` には `FLAG_ACTIVITY_NEW_TASK`。
- 縦画面起動時 `lateinit` check。
- Input auto-launchで `FLAG_ACTIVITY_NEW_TASK` 必須。

### Input

- two-finger tap後 last UPで左クリック誤発抑制。
- wheel signed 9-bit / `WheelRotationMask`。
- Unicode input currently BMP。
- `feature/vn-input`（WingRDP-VN-Input worktree）は別worktreeの途中作業。触らない。
- Visual Novel専用別appは `KAKURITU-P/WingRDPad-VN`。sister `WingRDPad-FX`。別repoで独立release。

## 参照

- `README.md` / `README.ja.md`
- `BUILDING.md`
- `RELEASE_NOTICE.md`
- `THIRD_PARTY_NOTICES.md`
- `docs/INPUT_PROTOCOL.md` / `docs/INPUT_PROTOCOL.ja.md`
- GitHub Releases: https://github.com/KAKURITU-P/WingRDP/releases
- Repo: https://github.com/KAKURITU-P/WingRDP
