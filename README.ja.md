# WingRDP

[English](README.md) | [ポータル](https://kakuritu-p.github.io/W2IN-Family/)

LG Wing の2つの画面を PC 遠隔操作に使えます。メイン画面に Windows のリモートデスクトップ、セカンド画面にキーボードとタッチパッドを表示するため、操作パネルでデスクトップを隠さずに操作できます。

- **こんな用途に**: LG Wing のスイベルモードで Windows PC を RDP 操作したい方。
- **できること**: 2画面分離表示/操作、JIS/US キーボード、タッチパッドジェスチャー、接続プリセット保存、互換カスタム Input の利用。

<img src="docs/images/desktop-standard.png" alt="LG Wing のメイン画面にリモートデスクトップ、セカンド画面に Input パネルを表示した WingRDP" width="480">

*WingRDP: メイン画面でリモートデスクトップ、セカンド画面で Input パネルを操作します。*

## はじめに

- **ダウンロード**: [最新リリース](https://github.com/KAKURITU-P/WingRDP/releases/latest)（Display APK と Input APK の両方）
- **動作環境**: スイベルモード/セカンド画面を使える LG Wing、リモートデスクトップが有効な Windows PC
- **インストール**: `WingRDP-Display.apk` と `WingRDP-Input.apk` の両方をインストールし、LG Wing をスイベルモードにします。

インストール前にリリースページの APK を確認してください。安定版の APK 名は固定です: `WingRDP-Display.apk` / `WingRDP-Input.apk`。

## 概要

WingRDP は LG Wing の2画面向けに設計された RDP クライアントです。Display アプリが FreeRDP で Windows PC に接続してメイン画面にリモートデスクトップを表示し、Input アプリがセカンド画面にキーボードとタッチパッドを提供します。Input は互換性のあるカスタム Input アプリに置き換えられます。

表示言語とキーボード配列（JIS / US）は Display の「詳細設定」で変更できます。初期値は端末設定に従い、日本語設定では日本語+JIS、それ以外では英語+US になります。

## 主な機能

- **2画面RDP操作**: メイン画面にリモートデスクトップ、セカンド画面にキーボードとタッチパッド。
- **キーボード/タッチパッド**: JIS/US 配列、修飾キー、ファンクション/記号レイヤー、タップ/ドラッグ/スクロール、ポインター速度・スクロール設定。
- **接続設定**: プリセット保存、`host:port` / `DOMAIN\user` 入力、解像度・画質、RDP-UDP（任意）・リモート音声、バックアップ/インポート。
- **カスタム Input**: 設定から自動起動する Input アプリを選択可能。互換カスタム Input はローカル TCP で Display に RDP 入力を送信できます。
- **更新確認**: アプリ内の更新確認と、Obtainium 用の固定 APK 名。
- **Android 操作モード（実験的）**: 公式 Input アプリで Android 端末自体を操作する任意モード（Shizuku 必須、RDP とは独立、既定は無効）。

## 互換性

| 項目 | 要件・補足 |
| --- | --- |
| 端末 | スイベルモードのセカンド画面が使える LG Wing |
| PC | リモートデスクトップが有効で、LAN/VPN から到達できる Windows PC |
| アプリ | Display APK と Input APK の両方をインストール |
| Input プロトコル | 互換カスタム Input 用ローカル TCP `127.0.0.1:3390`（RDP 入力のみ） |
| 言語 | 日本語 / 英語 |

## 使い方

### インストール
1. [GitHub Releases](https://github.com/KAKURITU-P/WingRDP/releases) から **Display APK と Input APK の両方**をダウンロードします。
2. LG Wing に両方の APK をインストールします。Androidから許可を求められたら、このAPKを開いたアプリにインストールを許可してください。
3. LG Wing をスイベルモードにします。

このアプリは LG Wing のセカンド画面を前提にしています。

> **重要（署名鍵の変更）**: 新しいリリースのAPKはこれまでのデバッグ鍵とは異なる署名鍵を使います。上書き更新できないため、既存ユーザーは **WingRDP（表示）と WingRDP（入力）の両方を一度アンインストールしてから** 新しいAPKをインストールしてください。アンインストールすると保存した接続先プリセットと設定は消えるため、事前に控えを取ってください。

### 接続する
1. **WingRDP (Display)** を開きます。
2. 保存済み接続先があれば「接続先プリセット」から選びます。初回はホスト名またはIPアドレス（`host:port` 形式も可。省略時は 3389）、ユーザー名（`DOMAIN\user` 形式も可）、パスワードを入力し、リモート解像度を選びます。
3. 初回の接続先を保存するには、プリセット名を入力して「接続先を保存」を押します。認証情報は端末内の暗号化ストレージに保存されます。
4. 「接続」を押します。スイベルして下画面を検出するとRDP接続を開始し、「詳細設定」で選んだ入力アプリ（未選択なら **WingRDP (Input)**）が下画面に開きます。

接続先のWindows PCでリモートデスクトップ接続を有効にし、スマホからPCへ到達できるネットワーク（同一LANまたはVPN）を用意してください。

<img src="docs/images/connection-settings.webp" alt="接続先プリセットを管理する接続設定画面" width="240">

*接続設定: 保存した接続先プリセットと接続オプションを管理します。*

### 使用例

<img src="docs/images/WingRDP-task-manager-standard.png" alt="リモートデスクトップのタスクマネージャーを表示したまま、セカンド画面で Input を操作" width="400">

*例: リモート PC のタスクマネージャーを操作し、Input パネルはセカンド画面に表示したままにできます。*

### 詳細設定
Display の「詳細設定」から以下を変更できます。

- **表示言語**: 端末設定に従う / 日本語 / 英語
- **キーボード配列**: 端末設定に従う / JIS / US
- **テーマ**: 端末に合わせる / ダークモード / ホワイトモード。Display と WingRDP Input の両方に適用されます
- **接続品質**: 自動 / バランス / 低帯域 / カスタム
- **RDP-UDP 通信**: 接続先が提示した場合に reliable UDP multitransport を使います。失敗時は TCP へフォールバックします。UDP の到達性が必要。**既定OFF**。FreeRDP では UDP multitransport を **experimental** としています
- **リモート音声**: オン / オフ
- **リモート音声の品質**: 標準 / 低帯域。リモート音声がオンのとき有効
- **カーソル速度** / **スクロール速度**: タッチパッドのポインター移動と、2本指／右端スクロールの速さを調整します
- **自然スクロール**: スクロール方向を反転します
- **スクロール慣性**: 指を離した後も少しスクロールを続けます
- **RDP 接続中は画面を消灯しない**: セッション接続中に画面がスリープしないようにします
- **自動起動する入力アプリ**: 「追加」でアプリを登録し、既定または追加したアプリから選択。未選択（既定）なら WingRDP Input を起動します
- **バックアップ**: 接続先プリセット（ポート・ドメイン・解像度を含む）と上記設定を JSON に書き出し／読み込みします
- **アプリ情報**: 「更新を確認」と「サードパーティライセンス」はここにあります
- **実験的機能 / スイベルモードを強制しない**: ON時、セカンド画面が無い場合でもメイン画面でRDPを開始し、スイベル案内を出しません。セカンド画面がある場合はPadをそこへ起動。**既定OFF**

「接続」と「設定を保存して戻る」は水色の強調ボタンです。変更を破棄して戻る場合は「保存せずに戻る」を押してください。

言語・配列・テーマは入力アプリへ `config` イベントで通知されます。設定を変更したら、入力アプリを再接続すると反映されます（WingRDP Input は設定画面を閉じると再接続されます）。自作 Input を選べば下画面へ自動起動もできますし、手動で起動して接続することもできます。

### カスタム Input の例（VN / FX）

上画面のリモートデスクトップを表示したまま、下画面の操作パネルを用途に応じて選べます。

| VN 向け | 自由配置 |
| --- | --- |
| <img src="docs/images/desktop-vn.png" alt="WingRDPad VN を組み合わせた WingRDP" width="240"> | <img src="docs/images/desktop-fx.png" alt="WingRDPad FX を組み合わせた WingRDP" width="240"> |
| WingRDPad VN | WingRDPad FX |

### バックアップ
Display の「詳細設定」にある **「バックアップを書き出す」** で、接続先プリセットと詳細設定を JSON ファイルに保存できます。書き出し時にパスワード込み／なしを選べます（込みの場合は平文 JSON になるため保管場所に注意してください）。同じ画面の **「バックアップを読み込む」** で復元できます。

署名鍵変更に伴う移行手順は [RELEASE_NOTICE.md](RELEASE_NOTICE.md) を参照してください。

## 操作する

### キーボード

- 通常はQWERTY配列です。最下段に Ctrl・Alt・Win があります。
- `?123` で記号キー、`ABC` で英字キーに戻ります。
- `Fn` でF1〜F12、矢印、Home/End、Page Up/Downなどに切り替わります。
- キー左上に薄く表示された記号は、キーを長押しして入力できます。
- Ctrl / Alt / Shift / Win はタップで修飾キーを固定でき、もう一度タップするとそのキー単体を入力して解除します。Shift / Alt / Win は次のキー入力後に自動解除されます（Win+D / Alt+Tab など）。Ctrl は固定が続くので、使い終わったらもう一度タップしてください。
- `Fn` と `?123` / `ABC` は排他的なレイヤー切替です（同時には有効になりません）。
- 配列は Display の「詳細設定」で JIS / US / 端末設定に従う から選べます。

### タッチパッド

- 中央を1本指で動かす: ポインター移動
- 1本指でタップ: 左クリック
- 2本指でタップ: 右クリック
- 1本指で長押しして動かす: ドラッグ
- 右端の帯を1本指で上下に動かす: スクロール
- 2本指で動かす: スクロール

### Input画面のボタン

- **Dispタッチ ON/OFF**: 上画面をタップしてリモートPCをクリックする操作の有効/無効を切り替えます。Input側のタッチパッド操作には影響しません。
- **振動 ON/OFF**: キーボードやタッチパッドの触覚フィードバックを切り替えます。
- **切断**: RDP接続を終了します。

### Android 操作モード（実験的）
[Shizuku](https://shizuku.rikka.app/) を使って、WingPad のキーボード・トラックパッドから Android 端末自体を操作できます。RDP とは独立した実験的機能です。

- 事前に Shizuku をインストールして起動しておきます。
- 詳細設定の **「実験的機能を有効化する」** を ON にして保存すると、接続画面に **「Android操作（実験的）」** が現れます。これを押して ON にします。もう一度押すまで ON のままです（Input が切断されたり RDP 接続中になったりすると OFF になります）。
- ON の間、正規の WingRDP Input が端末にとって **本物の USB マウス・キーボード** として見えます。ポインターは Android 自身がメインディスプレイに描き、入力欄をクリックしてもソフトキーボード（Gboard など）は出ません。
- ON の間、Input のキーボードは **US 配列** に切り替わります（OFF にすると、詳細設定で選んだ配列に戻ります）。Wing は物理キーボード用の JIS 配列を持たず、接続したキーボードを常に US 配列として解釈するためです。RDP 接続中はいつもの配列のままです。
- そのため Android 操作中は 半角/全角 と ￥ のキーは使えません。日本語入力への切り替えは、本体の画面で行ってください。
- 正規の WingRDP Input だけが操作できます。Display と同一署名のアプリだけが接続できる署名権限付き Binder サービスで受け取るため、TCP で接続する自作 Input からは Android を操作できません（RDP の操作のみ）。
- 仮想デバイスを作れない端末では、従来の方式（矢印カーソルの表示）で動きます。その場合はオーバーレイ権限が必要で、Shizuku から自動で許可を試み、できなければ「他のアプリの上に重ねて表示」の設定画面が開きます。
- 端末や OS のバージョンによっては、注入できないキーや座標があります。実験的機能としてお試しください。

### 更新する
Display画面の **「詳細設定」→「アプリ情報」→「更新を確認」** を押します。新しいバージョンが見つかると公式GitHubリリースページが開きます。更新時も Display APK と Input APK の両方をダウンロードしてインストールしてください。

### Obtainium で自動更新する

[Obtainium](https://github.com/ImranR98/Obtainium) を使うと、GitHub Releases の安定版を自動で通知・インストールできます。安定版の APK 名はバージョン番号を含まない `WingRDP-Display.apk` / `WingRDP-Input.apk` に固定されています。

- [WingRDP (Display) - Obtainium で追加](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.wingrdp.main%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FKAKURITU-P%2FWingRDP%22%2C%22author%22%3A%22KAKURITU-P%22%2C%22name%22%3A%22WingRDP%EF%BC%88%E8%A1%A8%E7%A4%BA%EF%BC%89%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22includeDrafts%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseTitlesFilter%5C%22%3Afalse%2C%5C%22filterReleaseNotesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseNotesFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22sortMethodChoice%5C%22%3A%5C%22date%5C%22%2C%5C%22useLatestAssetDateAsReleaseDate%5C%22%3Afalse%2C%5C%22releaseTitleAsVersion%5C%22%3Afalse%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22matchGroupToUse%5C%22%3A%5C%22%5C%22%2C%5C%22versionDetection%5C%22%3Atrue%2C%5C%22releaseDateAsVersion%5C%22%3Afalse%2C%5C%22useVersionCodeAsOSVersion%5C%22%3Afalse%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22includeZips%5C%22%3Afalse%2C%5C%22zippedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22includeTarballs%5C%22%3Afalse%2C%5C%22tarballedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22minimumUpdateAgeDays%5C%22%3A%5C%22%5C%22%2C%5C%22exemptFromBackgroundUpdates%5C%22%3Afalse%2C%5C%22skipUpdateNotifications%5C%22%3Afalse%2C%5C%22refreshBeforeDownload%5C%22%3Afalse%2C%5C%22detectionDateAsReleaseDate%5C%22%3Afalse%2C%5C%22trackOnly%5C%22%3Afalse%2C%5C%22appName%5C%22%3A%5C%22%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22%5C%22%2C%5C%22installerMode%5C%22%3A%5C%22%5C%22%2C%5C%22shizukuPretendToBeGooglePlay%5C%22%3Afalse%2C%5C%22allowInsecure%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22%5C%22%2C%5C%22about%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleRelease%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleVersion%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFailedChecks%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthArchived%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFilteredReleases%5C%22%3A%5C%22%5C%22%7D%22%2C%22overrideSource%22%3Anull%7D
)
- [WingRDP (Input) - Obtainium で追加](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.wingrdp.pad%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FKAKURITU-P%2FWingRDP%22%2C%22author%22%3A%22KAKURITU-P%22%2C%22name%22%3A%22WingRDP%EF%BC%88%E5%85%A5%E5%8A%9B%EF%BC%89%22%2C%22preferredApkIndex%22%3A1%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22includeDrafts%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseTitlesFilter%5C%22%3Afalse%2C%5C%22filterReleaseNotesByRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertReleaseNotesFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22sortMethodChoice%5C%22%3A%5C%22date%5C%22%2C%5C%22useLatestAssetDateAsReleaseDate%5C%22%3Afalse%2C%5C%22releaseTitleAsVersion%5C%22%3Afalse%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22matchGroupToUse%5C%22%3A%5C%22%5C%22%2C%5C%22versionDetection%5C%22%3Atrue%2C%5C%22releaseDateAsVersion%5C%22%3Afalse%2C%5C%22useVersionCodeAsOSVersion%5C%22%3Afalse%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22includeZips%5C%22%3Afalse%2C%5C%22zippedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22includeTarballs%5C%22%3Afalse%2C%5C%22tarballedApkFilterRegEx%5C%22%3A%5C%22%5C%22%2C%5C%22minimumUpdateAgeDays%5C%22%3A%5C%22%5C%22%2C%5C%22exemptFromBackgroundUpdates%5C%22%3Afalse%2C%5C%22skipUpdateNotifications%5C%22%3Afalse%2C%5C%22refreshBeforeDownload%5C%22%3Afalse%2C%5C%22detectionDateAsReleaseDate%5C%22%3Afalse%2C%5C%22trackOnly%5C%22%3Afalse%2C%5C%22appName%5C%22%3A%5C%22%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22%5C%22%2C%5C%22installerMode%5C%22%3A%5C%22%5C%22%2C%5C%22shizukuPretendToBeGooglePlay%5C%22%3Afalse%2C%5C%22allowInsecure%5C%22%3Afalse%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22%5C%22%2C%5C%22about%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleRelease%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthStaleVersion%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFailedChecks%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthArchived%5C%22%3A%5C%22%5C%22%2C%5C%22updateHealthFilteredReleases%5C%22%3A%5C%22%5C%22%7D%22%2C%22overrideSource%22%3Anull%7D
)


1. Obtainium で GitHub ソースとして `https://github.com/KAKURITU-P/WingRDP` を追加します
2. APK フィルタに `WingRDP-Display.apk` を指定して Display を登録します
3. 同じ URL をもう一度追加し、APK フィルタに `WingRDP-Input.apk` を指定して Input を登録します
4. **「Include prereleases」はオフ**のままにしてください（クラッシュ調査用の debug プレリリースを拾わないため）

> 旧 debug 鍵版からの移行は一度だけ手動が必要です。先に「バックアップを書き出す」で設定を保存し、Display と Input の両方をアンインストールしてから安定版をインストールし、バックアップを読み込んでください（[署名鍵の変更](#インストール)を参照）。

## セキュリティと制限

- **署名鍵の変更**: 現在のリリースは旧デバッグビルドと異なる署名鍵を使用します。上書き更新はできないため、新しい APK を入れる前に Display と Input の両方をアンインストールしてください。アンインストールすると保存済みプリセット/設定は消えるため、事前にバックアップしてください。
- **カスタム Input / ローカル TCP**: ローカル TCP 入力チャネル（`127.0.0.1:3390`）は互換カスタム Input 用であり、認証された公開インターフェースではありません。署名保護された Android 操作経路を使えるのは公式の署名済み WingRDP Input のみです。
- **RDP-UDP 通信**: 任意設定で既定は無効です。UDP の到達性とサーバー側対応が必要です。
- **Android 操作モード**: 実験的機能で、Shizuku が必要です。端末/OS バージョンによって動作が異なる場合があり、一部のキー/座標は注入できないことがあります。

## 困ったとき

- **Inputが起動せずに落ちてしまう**: LG Wing本体の「セカンドスクリーンアプリ」の設定にWingRDP（Input）が追加されているか確認してください。
- **Inputが上画面に出る**: WingRDP Inputを下画面で起動してください。上画面に出た場合は、WingRDPのアプリ一覧からInputを開き直します。
- **セカンド画面が見つからない**: LG WingをスイベルモードにしてからDisplayアプリを開き直します。
- **PCに接続できない**: PCのリモートデスクトップ設定、ホストとポート（既定 3389）、ユーザー名・パスワード、Windowsファイアウォール、LAN/VPN接続を確認します。
- **APKの更新に失敗する（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`）**: 署名鍵が変わったため、DisplayとInputの両方をアンインストールしてから新しいAPKを入れ直してください。プリセットと設定は消えます。

## 補足

- FreeRDP 3.34.2 で RDPGFX / RemoteFX / optional reliable UDP multitransport を使います。RDP映像はサーバーがH.264を選択した場合にMediaCodecでハードウェアデコードします。音声出力はFreeRDPのOpenSL ESを使用します。
- RDP 接続中は、テキストのクリップボード内容を双方向で共有します。
- 接続済みの RDP セッションが予期せず切れた場合、指数バックオフで最大10回まで自動再接続します。「切断」を押すと自動再接続は中止されます。
- H.264を使うかどうかは接続先サーバーとのネゴシエーションによります。
- 開発・ビルド手順は [BUILDING.md](BUILDING.md) を参照してください。
- 独自のInputアプリを作る場合は、[入力プロトコル仕様とKotlinサンプル](docs/INPUT_PROTOCOL.ja.md)を参照してください。「詳細設定」で自作アプリを自動起動先に選ぶか、手動で起動して接続します。
- 過去のバージョン別リリースノートは [docs/release-notes](docs/release-notes/README.md) にまとめています。

## 関連プロジェクト

- [WingRDPad VN](https://github.com/KAKURITU-P/WingRDPad-VN) - ビジュアルノベル向けカスタム Input（レガシー TCP）。
- [WingRDPad FX](https://github.com/KAKURITU-P/WingRDPad-FX) - カスタマイズ可能なパッド Input（レガシー TCP）。
- [SWingRDP](https://github.com/KAKURITU-P/SWingRDP) - LG Wing に依存せず WingRDP の Input 資産を再利用する Android RDP クライアント。
- [W2IN Family ポータル](https://kakuritu-p.github.io/W2IN-Family/)

## ドキュメントと開発

- 利用者/開発者向け: [BUILDING.md](BUILDING.md)、[docs/INPUT_PROTOCOL.ja.md](docs/INPUT_PROTOCOL.ja.md)、[RELEASE_NOTICE.md](RELEASE_NOTICE.md)
- リリースノート: [GitHub Releases](https://github.com/KAKURITU-P/WingRDP/releases) と [docs/release-notes](docs/release-notes/README.md)

## ライセンスと帰属

本プロジェクトは **Apache License 2.0** で配布します。

- [LICENSE](LICENSE)
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- [RELEASE_NOTICE.md](RELEASE_NOTICE.md)

## サードパーティライセンス

Displayアプリの接続先フォームにある「サードパーティライセンス」から、同梱しているFreeRDPとOpenSSLのライセンス全文を確認できます。詳細と第三者ライセンス文書は [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) を参照してください。
