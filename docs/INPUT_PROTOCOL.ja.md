# WingRDP 入力プロトコル

この資料では、WingRDP Displayが受け取るローカル入力プロトコルを説明します。別途起動するAndroidアプリから、独自のキーボード、タッチパッド、ゲームコントローラーなどを作れます。

English version: [INPUT_PROTOCOL.md](INPUT_PROTOCOL.md)

## 使い方

1. WingRDP Displayをインストールして起動します。
2. リモートPCへ接続し、RDPセッションをつないだままにします。
3. 自作Inputアプリを別途起動します。WingRDP Inputと同じパッケージ名にしたり、Displayから起動したりする必要はありません。
4. 同じAndroid端末上から `127.0.0.1:3390` に接続し、改行区切りのJSONイベントを送ります。

サーバーはIPv4ループバックだけで待ち受けます。公式のWingRDP Inputは署名権限付きの別Binderチャネルを使うため、公式Inputを起動したままカスタムクライアントも接続できます。認証とイベント応答はありません。端末内のローカル接続で使ってください。TCPクライアントからのイベントはRDPセッションの操作にのみ使え、ShizukuによるAndroidへの注入はできません。

## 形式と接続開始

- 通信: Androidのループバックを使うTCP、`127.0.0.1:3390`（RDP操作のみ）
- 文字コード: UTF-8のJSON。1行に1イベント（末尾に `\n`）
- 最初に `hello` イベントを送ります。現在のサーバーが利用するのは `displayTouch` です。それ以外のhelloフィールドは情報用です。
- サーバーは接続直後に `config` イベントを1回送ります。それ以外のプロトコル応答はありません。TCP接続に成功しても、RDPセッションが準備済みとは限りません。
- 未接続中のイベントはWingRDP Display側で保存されません。切断後は再接続して、もう一度 `hello` を送ってください。

送信例:

```text
{"t":"hello","app":"my-input","v":1,"displayTouch":true}
{"t":"key","sc":30,"down":true,"c":0,"s":0,"a":0,"w":0,"e":0}
{"t":"key","sc":30,"down":false,"c":0,"s":0,"a":0,"w":0,"e":0}
```

## イベント一覧

記載のないフィールドは無視されます。未知のイベント種別も無視されます。

| `t` | フィールド | 動作 |
| --- | --- | --- |
| `hello` | `app` 文字列、`v` 整数、`displayTouch` 真偽値 | クライアントを通知します。メイン画面のタップによるクリックを有効にします。省略時は `true` です。 |
| `key` | `sc` 整数、`down` 真偽値、`e` 0/1、`c`/`s`/`a`/`w` 0/1 | キーボードのスキャンコードを押下・解放します。`e:1` は拡張（E0）コードです。修飾フラグは順にCtrl、Shift、Alt、Windowsキーです。 |
| `tapmod` | `sc` 整数、`e` 0/1 | 指定コードを押してすぐ解放します。修飾キーの単発入力に使います。 |
| `unicode` | `cp` BMP範囲のUnicodeコードポイント整数 | 物理キーイベントに適さない文字をUnicode文字として送ります。現在のDisplay実装では `U+FFFF` を超える値は無視されます。 |
| `mouse` | `dx`, `dy` 整数 | リモートポインターを相対移動します。現在のDisplayは各値に2を掛けてから移動します。 |
| `tap` | `btn`: `left` または `right` | マウスクリックを1回送ります。`right` 以外は左クリックとして扱います。 |
| `btn` | `btn`: `left` または `right`、`down` 真偽値 | マウスボタンの押下・解放を送ります。必ず対応する解放イベントも送ってください。 |
| `scroll` | `dx`, `dy` 整数 | 横・縦スクロールを送ります。0はその軸の移動なし、符号は方向、絶対値はホイール量です。 |
| `display_touch` | `enabled` 真偽値 | メイン画面のタップによるクリックを有効・無効にします。 |
| `disconnect` | — | WingRDP DisplayにRDPセッションの切断を要求します。 |

## Display → Input のイベント

クライアントは接続直後に以下のイベントを1回受け取ります。自作クライアントは無視しても動作します。

| `t` | フィールド | 動作 |
| --- | --- | --- |
| `config` | `uiLanguage`（`""` / `ja` / `en`）、`keyboardLayout`（`""` / `jis` / `us`）、`theme`（`""` / `dark` / `light`）、`cursorSpeed`（0.5〜3.0）、`scrollSpeed`（0.5〜3.0）、`naturalScroll`（真偽値）、`scrollInertia`（真偽値） | Display の詳細設定を通知します。`""` は端末設定に従うことを意味します。WingRDP Input は値を保存し、表示とタッチパッドへ反映します。 |

### キーボードのスキャンコード

`sc` はWindows Set 1のキーボードスキャンコードです。AndroidのキーコードやUSB HID usageとは異なります。たとえば `A` は `30`（`0x1E`）、`Enter` は `28`（`0x1C`）です。右側の修飾キーやナビゲーションキーなど、拡張E0キーには `e:1` を指定します。通常キーは押下イベントの後に解放イベントを送ります。

`key` の押下イベントに修飾フラグを付けると、Displayは修飾キーを先に押してから通常キーを押します。解放時には通常キーを解放し、その後で有効な修飾キーを解放します。修飾キーを複数キーにわたって保持する場合は、修飾キー自体のdown/upイベントを送り、通常キーの修飾フラグは0にしてください。

## Android Kotlinの最小サンプル

自作アプリのマニフェストに `INTERNET` 権限を追加します。ソケット処理はUIスレッドではなくワーカースレッドで実行してください。

```kotlin
import java.net.Socket

fun sendTestA() {
    Thread {
        Socket("127.0.0.1", 3390).use { socket ->
            val out = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
            fun send(json: String) {
                out.write(json)
                out.write("\n")
                out.flush()
            }

            send("""{"t":"hello","app":"my-input","v":1,"displayTouch":true}""")
            send("""{"t":"key","sc":30,"down":true,"c":0,"s":0,"a":0,"w":0,"e":0}""")
            send("""{"t":"key","sc":30,"down":false,"c":0,"s":0,"a":0,"w":0,"e":0}""")
        }
    }.start()
}
```

この例は接続して `A` を入力した後、ソケットを閉じます。実際のInputアプリでは、利用中は接続を維持し、切断時に再接続し、フォーカスを失った時や切断時には押したままのキーやマウスボタンを解放してください。

## 起動できるサンプルアプリ

リポジトリには、独立したAndroidアプリ [`input-sample/`](../input-sample/) もあります。WingRDP Inputとは異なるパッケージID（`com.wingrdp.sampleinput`）を使い、`A`、Enter、左クリック、スクロール用のボタンを備えています。自動接続・再接続するため、WingRDP Inputと並べてインストールし、手動で起動して試せます。同時接続できるInputは1つなので、先にWingRDP Inputを閉じてください。

リポジトリのルートでビルドしてインストールします。

```powershell
./gradlew.bat :input-sample:assembleDebug
adb install -r input-sample/build/outputs/apk/debug/input-sample-debug.apk
```

WingRDP DisplayでRDP接続した状態で **WingRDP Input Sample** を起動してください。

## バージョンと互換性

初期プロトコルのバージョンは `1` です。`hello` に `v: 1` を含めてください。現在の受信側は `t` でイベントを振り分け、未知のイベント種別を無視します。新しいイベント種別に依存する場合は、対象となるWingRDP Displayリリースで利用できるか確認してください。

## 実装箇所

- 受信サーバー: [`InputServer.kt`](../main-client/src/main/java/com/wingrdp/main/InputServer.kt)
- 詳細設定と `config` の内容: [`AppSettings.kt`](../main-client/src/main/java/com/wingrdp/main/AppSettings.kt)
- イベント処理: [`MainActivity.kt`](../main-client/src/main/java/com/wingrdp/main/MainActivity.kt)
- 同梱クライアントとシリアライザー: [`PadClient.kt`](../input-pad/src/main/java/com/wingrdp/pad/PadClient.kt)、[`EventJson.kt`](../input-pad/src/main/java/com/wingrdp/pad/EventJson.kt)

リポジトリはApache License 2.0で公開しています。再配布条件は [`LICENSE`](../LICENSE) と[サードパーティ notices](../THIRD_PARTY_NOTICES.md)を確認してください。
