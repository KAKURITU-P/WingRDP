# TODO / 引継ぎメモ（2026-11-29 時点）

## プロジェクト概要

- LG Wing スイベルモード専用 RDP クライアント（FreeRDP 2.11 ベース）
- 2 アプリ構成:
  - `main-client/` = **WingRDP (display)** — 上画面に RDP セッション表示
  - `input-pad/` = **WingRDP (input)** — 下画面にキーボード＋タッチパッド
- 入力転送: アプリ間ローカル TCP `127.0.0.1:3390`（行区切り JSON）
- **LG Wing 以外の端末は動作想定外**（Display 4 = 1080x1240 固定前提）
- **WingRDP (input) はセカンドスクリーンに表示されていないと動作しない**
  （メイン画面に表示されると入力が RDP に届かない。誤配置時は自動で再配置される）
- リリース済み: [v1.1.0](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.1.0)
  （JIS/US 配列切替、更新確認、日英操作マニュアル、APK 2つ添付）
- 公開予定: v1.1.1（旧 debug 鍵で署名する bridge リリース）→ v1.2.0（正規鍵へ移行）

## 環境

| 項目 | 場所 |
|---|---|
| ワークスペース（プロジェクト） | `C:\Users\kobai\.zcode\workspace\draft-2bdbbc7d-bfd5-4046-be5a-e5a4c0dc6e41` |
| Android SDK / NDK 26.3 / CMake 3.22.1 | `H:\AIcoder\LGWingRDP\android-sdk` |
| OpenSSL 1.1.1w ソース | `H:\AIcoder\LGWingRDP\openssl-src-111`（libcrypto.a / libssl.a は `<root>/lib/` にも配置） |
| FreeRDP 2.11.2 ソース | `H:\AIcoder\LGWingRDP\freerdp` |
| FreeRDP ビルド成果物 | `H:\AIcoder\LGWingRDP\freerdp-build-arm64\install` |
| Strawberry Perl portable | `H:\AIcoder\LGWingRDP\perl`（perl-libs = MSYS perl 用モジュール補填） |
| Gradle ユーザーホーム | `H:\AIcoder\LGWingRDP\gradle-home` |
| JDK 17 | `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot` |
| 実機 | LG Wing LM-F100N（Android 13）、セカンド画面 = **Display 4**（1080x1240） |

ビルドコマンド:
```bash
export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
export GRADLE_USER_HOME="H:/AIcoder/LGWingRDP/gradle-home"
./gradlew assembleDebug
```

## 完了済み

- 環境構築（JDK / SDK / NDK / CMake / Gradle / Strawberry Perl）
- OpenSSL 1.1.1w の arm64 クロスビルド（libcrypto.a / libssl.a）
- FreeRDP 2.11.2 の arm64 クロスビルド（libfreerdp2.so / libwinpr2.so、core のみ）
- JNI 統合（wingrdp.c: 接続/イベントループ/入力キュー/GDI blit/カーソル転送）
- RDP 接続（NLA/TLS）・画面描画（実画面解像度 1:1）・マウスカーソル描画
- キーボード（上部ツールバー＋QWERTY 配置、Ctrl/Alt/Win 最下段、記号/Fn レイヤー、触覚 ON/OFF 設定）
- タッチパッド（移動/タップ/2 本指タップ/スクロール/長押しドラッグ）
- Disp 側 RDP 表示の immersive 全画面化（切断時はシステムバーを復帰）
- Input 側に Disp タッチ ON/OFF を追加（状態保存・再接続時同期。OFF は Disp の画面タップのみ無効）
- タッチパッド右端に1本指スクロール帯を追加（中央はポインター、2本指スクロールも継続）
- 接続先プロファイル管理、パッド自動起動、切断ボタン（input 側）
- 日本語・英語 UI（日本語端末は日本語、それ以外の端末は英語）
- Dispに手動更新確認（最新安定版を確認し、公式GitHubリリースページを開く）
- READMEを日英の利用者向け操作マニュアル化、ビルド手順を `BUILDING.md` に分離
- v1.0.0 リリース
- v1.0.1 リリース（更新確認、操作マニュアル、APK 2つ添付）
- スイベル案内画像、Fn トグル UI 崩れ修正、切断時クラッシュ修正
- LICENSE（Apache 2.0）、README（クロスビルド手順込み）、リリース v0.1.0
- Disp に詳細設定（表示言語 / キーボード配列 / 自動起動する入力アプリ）を追加し、`config` イベントで Input へ通知
- 自作 Input をインストール済みアプリから選んで自動起動可能に（未選択時は WingRDP Input にフォールバック）
- 接続先プリセットと詳細設定のバックアップ書き出し／読み込みを追加（パスワード込み／なしを選択可）
- 専用リリース鍵（JKS / RSA 3072）を生成し、署名情報を `local.properties` に分離（bridge ビルドは `WINGRDP_USE_DEBUG_SIGNING=true`）
- クリップボード共有（テキスト）、RDP 接続中の画面消灯抑止、異常切断時の自動再接続（指数バックオフ・最大10回）、スクロール速度／自然スクロール設定を追加（バックアップにも保存）

## 残タスク（Phase 4）

- [x] **プロファイル暗号化**（EncryptedSharedPreferences）
  - `ProfileStore.kt` を Android Keystore-backed `EncryptedSharedPreferences` に移行。
    旧 `wingrdp_profiles` の JSON は初回読み込み時に暗号化領域へ移し、暗号化保存成功後に旧平文領域を消去する。
- [x] **H.264 ハードデコード**（FreeRDP の RDPGFX Graphics Pipeline と Android MediaCodec を有効化）
- [x] **リモートオーディオ**（rdpsnd チャンネル＋FreeRDP OpenSL ES 出力。Android AudioTrack ではなく NDK 音声 API を利用）
- [ ] パッド加速カーブと2本指スクロール速度の実機調整（スクロール係数1.5、小数デルタ累積とRDP負方向ホイール符号化を修正。最終的な体感調整は継続）
- [ ] 接続品質プリセット（自動/バランス/低帯域）とリモート音声ON/OFFの実機確認（LTEでの体感・音ズレ・画質劣化を確認）
- [x] `=` キー（記号レイヤーの `-` を置き換え、Unicode 入力イベントで送信）
- [x] I ビーム切替（全ポインタコールバック登録＋FreeRDP の PointerCached ハンドラ温存で実装済み。実機最終確認のみ ADB 接続待ち）
- [x] リリース用 release ビルド設定（FreeRDP install prefix を Gradle property 化）
- [x] v1.0.1 Release 作成、APK 2つを添付
- [x] v1.1.1（bridge / 旧 debug 鍵）を公開（[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.1.1)）
- [x] v1.2.0（正規鍵）を公開（[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.0)／移行手順は [RELEASE_NOTICE.md](RELEASE_NOTICE.md)）
- [x] Win/Alt の一時固定解除と US 配列のヒント・記号重複を修正（[v1.2.1 Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.1)）
- [x] 縦画面の詳細設定で出る白い余白と保存ボタンの分かりにくさを修正（[v1.2.2 Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.2)）
- [x] v1.2.3（host:port / DOMAIN\user / 解像度 / ライト・ダークテーマ、設定 UI 整理、Obtainium 対応）を公開（`versionCode` 13／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.3)）
- [x] v1.2.4（アスペクト比を保つリモート画面表示 / RDP サーバーのカーソル画像表示）を公開（`versionCode` 14／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.4)）
- [x] v1.2.5（アプリ追加候補の可視性修正 / 左クリック・ドラッグ操作 / Windows カーソル形状対応）を公開（`versionCode` 15／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.5)）
- [x] v1.2.6（Android 10 起動修正 / タッチパッド円の復元）を公開（`versionCode` 16／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.6)）
- [x] v1.2.7（カーソル速度スライダー / タッチパッド操作整理）を公開（`versionCode` 17／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.7)）
- [x] v1.2.8（Input 再起動抑制）を公開（`versionCode` 18／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.2.8)）
- [ ] v1.2.9（トラックパッドクリック/ドラッグ改善・接続品質/音声設定）をプレリリース確認中（`versionCode` 19）
- [x] v1.3.0（Shizuku による Android 操作モード。正規 Input を仮想 USB マウス/キーボードとして積末へ接続、5 秒自動 OFF を廃止、Input の自動再接続）を公開（`versionCode` 21／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.3.0)）
- [x] v1.3.0（Shizuku による Android 操作モード。正規 Input を仮想 USB マウス/キーボードとして積末へ接続、5 秒自動 OFF を廃止、Input の自動再接続）を公開（`versionCode` 21／[GitHub Release](https://github.com/KAKURITU-P/WingRDP/releases/tag/v1.3.0)）
- [x] `versionCode` / `versionName` を 10 / 1.2.0 へ更新
- [ ] Input 側の振動 / Dispタッチ設定もバックアップ対象にするか判断（現状は Display のプリセットと詳細設定のみ）

## 開発中のハマりどころ（再発注意）

- **OpenSSL ビルド**:
  - MSYS perl はモジュール不足（Locale::Maketext::Simple 等）→ Strawberry Perl portable 使用
    か、Strawberry の `Locale/Maketext*.pm` を PERL5LIB ディレクトリにコピー
  - Windows ネイティブ perl は 15-android.conf のパス判定（`/` 区切り）と不整合 → MSYS perl を使う
  - NDK に `aarch64-linux-android-gcc` ラッパーが無い → clang をコピーして補完
  - `no-docs`/`no-apps` は OpenSSL 3.0 では unsupported（1.1.1w は OK）
  - **生成ヘッダが 0 バイトで残ると make が通らない** → 空ヘッダ削除して再実行
  - **ar のコマンドライン長制限** → response file（`llvm-ar rcs libcrypto.a @objs.txt`）
  - Makefile の `$(PERL)` に `-I<perl-libs>` を渡す方式が安定
  - eng_padlock が arm64 ビルドに含まれず未解決シンボル → dummy `engine_load_padlock_int`
    を追加（**ターゲット指定の clang でコンパイルすること**。ホスト x86 object だと
    「neither ET_REL」エラー）
- **FreeRDP ビルド**:
  - client/common は WITH_CLIENT=OFF でもビルドされる → 全体ビルドではなく
    `ninja libfreerdp/libfreerdp2.so winpr/libwinpr/libwinpr2.so` で core のみ
  - install は手動構成（lib と include。生成ヘッダ `wtypes.h` も必要）
- **JNI**:
  - GetMethodID のシグネチャ文字列不一致は CheckJNI abort で即死
    （`onCursorBitmap` で `[BIII` → `[BIIII` の typo が発生実績あり）
  - **WingContext は freerdp_context_new が確保した context をそのまま使う**
    （別途 calloc すると channels が NULL になり `channels_check_fds` で SIGSEGV）
  - **freerdp_context_free は context を free する** → 自前 free と二重解放に注意
  - 入力系 JNI は g_session_lock を保持したままキュー push（UAF 競合回避）
- **セカンド画面**:
  - `WindowInsetsController.hide` は未対応端末 → try-catch 必須（クラッシュ実績あり）
  - exported=false の Activity へ `am start --display` は SecurityException
  - **ActivityOptions.setLaunchDisplayId には FLAG_ACTIVITY_NEW_TASK 必須**
    （無いと呼び出し元タスクごとセカンド画面へ移動して display 側アプリが消える）
  - 縦画面（回転解除）で起動した場合、server 未初期化のまま onDestroy が呼ばれる
    → lateinit チェック必須
- **タッチパッド**:
  - 2 本指タップ後の最後の指 UP で左クリック誤発 → multiTapDone フラグで抑制

## 配列設計の決定事項（経緯）

- 現行: 上部ツールバー（半/全・Esc・Tab・?123・,・.・ー・Fn）、QWERTY 本体、
  最下段（Ctrl・Alt・Win・Space・Enter）
- `?123` は記号レイヤー（JIS スキャンコードで送信）、`Fn` はファンクション/編集レイヤーを切り替える
- 長押し記号は Gboard 準拠（q=% w=￥ e=| r=^ t=[ y=] u=< i=> o={ p=}、
  a=@ s=# d=$ f=_ g=& h=- j=( k=) l=~、x=" c=' v=: b=; n=! m=?）
  - **f=_ は「ろ」キー Shift（0x73+S）で送る**（0x0D+S は l=~ と重複のため）
- 無変換/変換/CAPS(通常)/NumLk/Print/ScrLk/Menu は削除済み
- Fn レイヤー重複排除（Esc は行 1 のみ、行 4・5 は通常と同一で Fn ON 中も英字可）

## 参照

- `README.md` / `README.ja.md` — 利用者向け操作マニュアル（英日）
- `BUILDING.md` — 開発・ビルド手順
- `LICENSE` — Apache License 2.0
- README: `README.md`（英語）、`README.ja.md`（日本語）
- リリース: [GitHub Releases](https://github.com/KAKURITU-P/WingRDP/releases)
- リポジトリ: https://github.com/KAKURITU-P/WingRDP
