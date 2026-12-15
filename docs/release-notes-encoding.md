# Release Notes の文字コード検証

## 背景

WingRDP v1.5.0 の Release Notes で、日本語セクション全体と英語セクションの `→` が
文字化けしました。本文の公開スクリプトが Windows PowerShell 5.1 の
`Get-Content -Raw` を Encoding 指定なしで使い、UTF-8 の Markdown を
ANSI（CP932）として読んだことが原因です。化けた文字列をそのまま UTF-8 で
GitHub API へ送ったため、公開本文に定着しました。

v1.5.1 では読み込みを `-Encoding UTF8` にしたため文字化けしていません。
v1.5.0 の本文は、当時の UTF-8 原本から復元し、タグ・APK・署名・ハッシュ・
公開日時・Pre-release 属性を変えずに PATCH しました。

## ルール

1. Release Notes は UTF-8（BOM なし）の Markdown ファイルとして保存する。
2. 読み込みは必ず UTF-8 を明示する。
   - PowerShell: `[IO.File]::ReadAllText($path, [Text.Encoding]::UTF8)`
   - または `Get-Content -Raw -Encoding UTF8`
3. GitHub CLI を使う場合は `gh release create --notes-file`、
   既存 Release の編集は `gh release edit --notes-file` を使う。
4. API を使う場合は、JSON を UTF-8 バイト列にして
   `Content-Type: application/json; charset=utf-8` で送る。
5. コンソールの表示やパイプ経由の文字列を本文の正本にしない。
6. 公開後に API から本文を再取得し、ローカルの Markdown と完全一致を確認する。
7. 次も確認する。
   - U+FFFD（置換文字）が無い
   - 日本語・英語の見出しが残っている
   - `→` などの非ASCII記号が残っている
   - 改行と Markdown 構文が保持されている
8. 既存 Release を編集する場合は、本文以外を変更しない。
   タグ、Release 名、Pre-release 属性、公開日時、APK、SHA-256 を前後で比較する。

## 検証スクリプト

`tools/Verify-ReleaseNotes.ps1` は、ローカルの Markdown と公開済み Release 本文を
比較します。

```powershell
.\tools\Verify-ReleaseNotes.ps1 -Tag v1.5.0 -Markdown .\build\v1.5.0\release-notes-ja.md
```

- 厳密な UTF-8 デコード（不正バイトで失敗）
- U+FFFD の検出
- GitHub API から本文を取得して完全一致を確認
- トークンは環境変数 `GH_TOKEN` または既存の git credential から取得し、表示しない

## 復元手順

文字化けを見つけた場合は、次の優先順で正本を探します。

1. 当時の UTF-8 Markdown 原本
2. リリースコミットや作業記録
3. 正常な英語版

当時の変更内容や未検証事項を推測で書き換えず、本文だけを PATCH します。
