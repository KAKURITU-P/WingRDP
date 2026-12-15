# SWingRDP v1.1.2 証明書名不一致ピン留め：比較・引継ぎ資料

作成日: 2026-12-15

## 0. 位置づけ

SWingRDP v1.1.2 は専任開発チームが公開済みです。本資料は、同じ実機報告に対して
並行して作成した監査用ブランチと、公開済み v1.1.2 の実装を比較し、相違点・
テスト・改善候補を記録するものです。

- 専任チーム実装（公開済み）: タグ `v1.1.2`、コミット `5a5c443ddf8bf824fc1b1a9db9fa8594828e4500`
  （修正コミット `211610d Allow explicit pinning after a certificate name mismatch`）
- 監査用実装（未マージ・未公開）: ブランチ `feature/certificate-name-pinning-policy`、
  コミット `7fb8a11bcab672a928b18445a79788b3d6ef7ab6`
- 監査用worktree: `H:\AIcoder\SWingRDP-policy`
- 共通の基点: `8a62fbd`（SWingRDP v1.1.1）

監査用ブランチは比較・技術監査用として保全し、SWingRDPのmainへのマージや
Release公開は行いません。SWingRDPの公開済み成果物は変更しません。

## 1. 共通の結論

両実装は独立に、同じ方針へ到達しています。

- 名前不一致（`HOST_MISMATCH`）を `canTrust` / ネイティブ `hardReject` から除外する。
- 名前不一致の警告はダイアログに残す。
- 利用者が別経路で確認したSHA-256を入力し、提示値と完全一致した場合だけ承認する。
- 表示中の指紋を入力欄へ自動入力しない。
- 期限切れ、有効期間前、期間判定不能、端点不一致、リダイレクト、
  ゲートウェイ、旧セキュリティ、解析不能は引き続き拒否する。
- 接続成功後にのみ信頼情報を保存する。
- 接続先単位の信頼ストアと削除操作を維持する。

ネイティブの `hardReject` は両実装とも次の集合です。

```text
EXPIRED | NOT_YET_VALID | ENDPOINT_MISMATCH | REDIRECT |
GATEWAY | LEGACY | UNPARSED | TIME_INVALID
```

## 2. 実装差異

| 観点 | v1.1.2（専任チーム） | 監査用ブランチ |
| --- | --- | --- |
| `canTrust` | 名前不一致を除外 | 名前不一致を除外（同等） |
| 照合用API | `canConfirm(input)` が `canTrust` も内包 | `confirmsFingerprint(input)` は完全一致のみ。呼出側が `canTrust` と併用 |
| 指紋入力欄 | あり（`ux_certificate_compare_hint`） | あり（`ux_certificate_confirm_hint`） |
| 一致時の表示 | 静的な説明文 | 「一致」「不一致」をリアルタイム表示 |
| コピー操作 | 「表示中のSHA-256をコピー」ボタンあり | なし（表示値の自己貼り付けを助長しないため） |
| ダイアログ構成 | 独自 `ScrollView` に詳細・コピー・入力・説明を配置 | `setMessage(details)` + 入力パネル（ラベル・入力・状態） |
| 端点再確認 | ボタン有効化条件とクリック時に `matchesEndpoint()` | クリック時に接続設定と照合。ネイティブもhost/portを検査 |
| 肯定ボタン | 生成後 `OnClickListener` を差し替え | Builderのリスナーで入力値を渡す |
| 文字列追加 | 5件 | 7件（既存の検証ヒントも更新） |
| JVM試験 | 14件 | 15件 |
| 文書更新 | `certificate-verification.md` 44行、`known-limitations.md` | `certificate-verification.md` 24行 |
| バージョン | 1.1.2 / 24（公開済み） | 1.1.2 / 24（比較用、未公開） |

## 3. テストの比較

両実装とも次を確認しています。

- 未信頼チェーンの明示承認
- 名前不一致の明示承認
- 自己署名＋名前不一致
- 期限切れ・有効期間前・期間不明・リダイレクト・ゲートウェイ・
  旧方式・端点不一致・解析不能の拒否
- 不正指紋の拒否
- 変更検出
- 端点表記

専任チーム固有:

- `hardFailuresRejectEvenWithTheDisplayedFingerprint`
  - 各hard failureについて `canConfirm(pin)` が false であることを確認。
  - `canConfirm` が `canTrust` を内包する設計なので、単独APIでも安全側。

監査用ブランチ固有:

- `hostnameMismatchDoesNotOverrideExpiryOrOtherHardFailures`
  - 名前不一致と期限切れ・端点不一致・リダイレクトの複合を確認。
- `onlyTheExactEnteredFingerprintConfirmsTheCertificate`
  - 大文字・コロン区切りを正規化し、空・不正・別指紋を拒否。

## 4. 改善候補

### 専任チーム実装から取り込む価値がある点

1. **照合APIに `canTrust` を内包する。**
   `canConfirm()` 単独では承認不可条件を通過できないため、将来の呼出側の
   誤用に強い。WingRDPでも次回のポリシー変更時に同じ形へ寄せる価値がある。
2. **ボタン有効化条件に端点一致を含める。**
   UI操作の早い段階で別接続先への誤適用を防ぐ。

### 監査用ブランチの利点

1. 一致・不一致のリアルタイム表示で、入力ミスを利用者へ返せる。
2. コピー操作を置かないことで、ダイアログ内の値をそのまま貼り付ける
   自己確認を助長しない。
3. `canTrust` と指紋一致判定を分離し、ポリシー判定を個別に試験できる。

### WingRDPへの示唆

WingRDP v1.5.1 は `confirmsFingerprint()` と `canTrust` を呼出側で併用しています。
現状の呼出箇所は両方を確認し、ネイティブもhard rejectするため安全ですが、
次回変更時は `canConfirm()` のように単一APIで閉じることを推奨します。

## 5. 未検証・制約

- 両実装とも、実機でのダイアログ表示、指紋入力、貼り付け、ライト/ダーク、
  小型画面、TLS接続経路は本環境では未検証。
- 名前不一致の承認は、利用者が本当に別経路で指紋を照合したかに依存する
  （TOFU型の限界）。UIは完全一致入力を要求するが、値をコピーして貼り付ける
  操作までは防げない。
- Androidのユーザー追加CAはOpenSSLから参照できない。
- ピンは葉証明書単位で、失効・中間CA期限切れは明示判断に包含される。
- 同一セッション内の完全同一PEM再利用は残る。
- 有効期間判定は端末時計に依存する。

## 6. 保全情報

- worktree: `H:\AIcoder\SWingRDP-policy`
- ブランチ: `feature/certificate-name-pinning-policy`
- コミット: `7fb8a11bcab672a928b18445a79788b3d6ef7ab6`
- 親: `8a62fbd`（v1.1.1）
- 状態: ローカルのみ。Push・マージ・タグ・Releaseなし。
- 比較用APK: `H:\AIcoder\SWingRDP-policy\build\release-v1.1.2\SWingRDP.apk`
- APK SHA-256: `6A656A6CDAA5F57047BF8695DD6AA6FC6D85DB4043EFE03B9DEB2E4E4667A199`

このブランチとAPKは、専任チームの公開済み v1.1.2 を置き換えるものではありません。
