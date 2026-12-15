# SWingRDP担当チーム向け：証明書確認ダイアログの表示領域対策

WingRDP v1.5.2候補で修正した、証明書確認ダイアログの横画面レイアウト問題の技術情報です。
SWingRDPのソースは変更していません。同様の症状が出る場合の移植資料として共有します。

## 症状

LG WING横画面で、証明書確認ダイアログの説明文が画面を占有し、
指紋入力欄と承認・キャンセルボタンが表示領域外へ押し出されて操作できない。

## 原因

- `AlertDialog` のウィンドウ高さが表示内容に応じて拡大し、可視フレームで制限されていなかった。
- 証明書情報・警告・入力欄をすべて同じコンテンツ領域へ置いていた。
- キーボード表示時にウィンドウを再計測する処理がなく、ボタンがIMEの下へ隠れ得た。
- 名前不一致の短い理由と長い説明が重複して表示され、縦方向の消費を増やしていた。

## 修正方針（WingRDP v1.5.2候補）

1. ダイアログの幅・高さを可視ウィンドウから計算する。
   - 幅: `min(frameWidth - margin, 640dp)`
   - 高さ: `min(frameHeight * 0.92, 680dp)`
2. スクロール領域の最大高さを `frameHeight - 132dp` 程度に制限する。
3. 証明書情報・警告・指紋入力・一致状態を `BoundedScrollView` に入れる。
4. 承認・キャンセルは `AlertDialog` のボタンパネル（スクロール外）に固定する。
5. `SOFT_INPUT_ADJUST_RESIZE` を設定し、`OnGlobalLayoutListener` で
   フレームが変わるたびに幅・高さ・スクロール上限を再計算する。
6. 指紋入力へ `IME_FLAG_NO_EXTRACT_UI` を設定し、横画面の全画面エディタを避ける。
7. 名前不一致の説明は入力欄の直前に一度だけ表示し、理由一覧から短い重複行を除く。

## 実装の骨子

```kotlin
private class BoundedScrollView(context: Context) : ScrollView(context) {
    var maxHeight: Int = Int.MAX_VALUE
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val bounded = if (maxHeight == Int.MAX_VALUE) heightMeasureSpec
        else android.view.View.MeasureSpec.makeMeasureSpec(
            maxHeight, android.view.View.MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, bounded)
    }
}

// show() 後:
window.setSoftInputMode(SOFT_INPUT_ADJUST_RESIZE or SOFT_INPUT_STATE_UNSPECIFIED)
decor.viewTreeObserver.addOnGlobalLayoutListener {
    val frame = Rect()
    decor.getWindowVisibleDisplayFrame(frame)
    window.setLayout(dialogWidth(frame), dialogHeight(frame))
    scroll.maxHeight = scrollHeight(frame)
}
```

寸法計算は `CertificateDialogBounds` として純粋関数へ分離し、JVM試験で
横画面・縦画面・小型ウィンドウ・極小フレームを確認しています。

## 検証チェックリスト（実機）

- 横画面、縦画面
- 小型ウィンドウ／マルチウィンドウ
- 文字サイズ最大
- キーボード表示・非表示
- 指紋の長文表示、入力、貼り付け
- 承認不可条件でボタンが無効
- キャンセル・Backで再接続しない

## セキュリティ不変条件

レイアウト修正のために次を緩和しないでください。

- 標準PKI検証を先に実行する。
- 名前不一致は警告として残す。
- 別経路で確認したSHA-256の完全一致入力を要求する。
- 表示中の指紋を入力欄へ自動入力しない。
- 期限切れ、有効期間前、期間判定不能、解析不能、端点不一致、
  リダイレクト、ゲートウェイ、旧セキュリティは拒否する。
- 接続成功後にのみ信頼を保存する。
- 拒否・キャンセル後に自動再接続しない。
