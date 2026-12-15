# SWingRDP向け技術還元：サーバー証明書検証の改善

WingRDP v1.5.0 で実装した証明書検証・信頼管理を、SWingRDPへ移植できる形でまとめた資料です。
SWingRDP v1.0.0（`4474541`）の既存実装を出発点とし、その設計を維持しつつ、
検証エラーの扱いと確認画面の情報を改善しています。

## 1. 改善の要点

1. FreeRDPの標準検証を維持し、失敗時だけアプリのコールバックへ到達させる。
2. SHA-256の例外承認は、有効期間内・要求host/port一致・利用者による指紋の完全一致入力がある場合だけ許可する。名前不一致は警告を残したまま許可できる。
3. 期限切れ、リダイレクト、ゲートウェイ、旧セキュリティ、解析不能などはピンでも拒否する。
4. 証明書の主体・発行者・有効期間・変更前指紋を確認画面へ渡す。
5. 信頼情報を接続先プリセットから分離し、`host:port` 単位で管理・削除できるようにする。
6. 破損した信頼情報は「信頼なし」として扱い、承認へフォールバックしない。
7. 旧 `known_hosts` とRDP Securityによる検証迂回を塞ぐ。

## 2. 関連ソースファイル

### WingRDP v1.5.0（移植元）

| ファイル | 役割 |
| --- | --- |
| `main-client/src/main/cpp/wingrdp.c` | FreeRDP設定、X.509解析、ピン照合、拒否情報の記録、JNI |
| `main-client/src/main/java/com/wingrdp/main/FreerdpSession.kt` | JNIコールバック宣言 |
| `main-client/src/main/java/com/wingrdp/main/CertificateRejection.kt` | 拒否情報と承認可否ポリシー |
| `main-client/src/main/java/com/wingrdp/main/CertificateTrust.kt` | 純粋な信頼ストア（保存形式・検証・スコープ） |
| `main-client/src/main/java/com/wingrdp/main/CertificateTrustStore.kt` | Android SharedPreferences アダプター |
| `main-client/src/main/java/com/wingrdp/main/MainActivity.kt` | 確認ダイアログ、再試行、接続成功後の保存 |
| `main-client/src/main/java/com/wingrdp/main/SettingsActivity.kt` | 登録済み信頼の確認・削除 |
| `main-client/src/main/res/values*/strings.xml` | 英語・日本語UI |
| `main-client/src/test/java/com/wingrdp/main/CertificateTrustTest.kt` | 信頼ストアの試験 |
| `main-client/src/test/java/com/wingrdp/main/CertificateRejectionTest.kt` | 承認可否ポリシーの試験 |
| `docs/certificate-verification.md` | 設計・信頼モデル・制約 |

### SWingRDP v1.0.0（移植先の参考）

| ファイル | 参考内容 |
| --- | --- |
| `app/src/main/cpp/wingrdp.c` | `VerifyCertificateEx`、`certificate_pin_equals`、セッション限定承認 |
| `app/src/main/cpp/certificate_pin.h` | 指紋の正規化・比較 |
| `app/src/main/java/dev/swingrdp/integration/RdpController.java` | 拒否報告、承認後再試行、接続成功後保存 |
| `app/src/main/java/dev/swingrdp/integration/DisplayActivity.kt` | 確認ダイアログ |
| `app/src/main/java/dev/swingrdp/integration/ConnectionPage.kt` | プリセットとピンの対応 |
| `app/src/main/java/dev/swingrdp/integration/ProfileStore.kt` | 暗号化プロファイル保存 |
| `app/src/test-device/LocalSmoke.java` | ローカルTLSサーバーによる実機試験資産 |

## 3. JNIコールバック仕様

WingRDP v1.5.0 の `com.wingrdp.main.FreerdpSession` は次の契約です。

```java
// nativeConnect の末尾に、この接続先で承認済みのSHA-256（未登録なら null）
private native int nativeConnect(..., String trustedFingerprint);

// 接続成功。ピンによる例外を使った場合だけ true。
public void onConnected(boolean certificateExceptionUsed);

// 標準検証に失敗した証明書の詳細。接続はこの後に切断される。
public void onCertificateRejected(
    String host, int port, String fingerprint,
    String subject, String issuer,
    String notBefore, String notAfter,
    int flags, int reasons);
```

JVM記述子（`javap -s` で確認済み）:

```text
onConnected:              (Z)V
onCertificateRejected:    (Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;
                          Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;II)V
nativeConnect:            (Landroid/view/Surface;Ljava/lang/String;ILjava/lang/String;
                          Ljava/lang/String;Ljava/lang/String;IILjava/lang/String;IIZIZ
                          Ljava/lang/String;)I
```

スレッド規約:

- ネイティブコールバックはFreeRDPセッションスレッドから呼ばれる。
- `onCertificateRejected` は `onDisconnected` より先に呼ばれる。
- Android UIは `runOnUiThread` で更新する。
- 承認可否の判断はUIスレッド、ピン文字列の受け渡しは `nativeConnect` の引数で行う。

### reasons ビット

| ビット | 値 | 意味 |
| --- | --- | --- |
| `HOST_MISMATCH` | 1 | 証明書名が接続先と一致しない |
| `EXPIRED` | 2 | 有効期間終了 |
| `NOT_YET_VALID` | 4 | 有効期間開始前 |
| `CHANGED` | 8 | FreeRDPが既存証明書との変更を検出 |
| `PIN_MISMATCH` | 16 | 保存済みピンと不一致 |
| `ENDPOINT_MISMATCH` | 32 | コールバックのhost/portが要求と不一致 |
| `REDIRECT` | 64 | リダイレクト接続 |
| `GATEWAY` | 128 | ゲートウェイ接続 |
| `LEGACY` | 256 | 旧セキュリティモード |
| `UNPARSED` | 512 | 証明書を解析できない |
| `TIME_INVALID` | 1024 | 有効期間を判定できない |
| `UNVERIFIED` | 2048 | 名前・期間は妥当だがチェーンが未信頼 |

## 4. FreeRDP・OpenSSLの設定

```c
freerdp_settings_set_bool(s, FreeRDP_NlaSecurity, TRUE);
freerdp_settings_set_bool(s, FreeRDP_TlsSecurity, TRUE);
freerdp_settings_set_bool(s, FreeRDP_RdpSecurity, FALSE); // TLSなしの迂回を禁止
freerdp_settings_set_bool(s, FreeRDP_IgnoreCertificate, FALSE);
freerdp_settings_set_bool(s, FreeRDP_AutoAcceptCertificate, FALSE);
instance->VerifyX509Certificate = wing_verify_x509_cert;
```

- `VerifyX509Certificate` はPEM本体を受け取れるため、`VerifyCertificateEx` より情報が多い。
- コールバックが `2` を返すとセッション限定承認となり、`known_hosts` へ書き込まれない。
- `1` は `known_hosts` へ保存されるため使用しない。`0` は拒否。
- `AuthenticationLevel` はFreeRDP既定の `2` のまま。`0` にすると `tls.c` が検証をスキップする。
- `CertificateAcceptedFingerprints` や `ExternalCertificateManagement` は設定しない。
- OpenSSLのシステムCA探索のため、`SSL_CERT_DIR` に
  `/system/etc/security/cacerts` と `/apex/com.android.conscrypt/cacerts` を設定する。
- FreeRDPの `ConfigPath` は専用ディレクトリへ分離する（後述）。
- OpenSSLのヘッダーだけをビルドへ渡す。AndroidではFreeRDPがOpenSSLシンボルを公開しているため、
  追加のOpenSSL共有ライブラリは同梱しない。

Gradle/CMake:

```kotlin
arguments += listOf(
  "-DFREERDP_INSTALL_ROOT=...",
  "-DOPENSSL_INCLUDE_DIR=...",
)
```

## 5. 証明書解析・検証条件

`wing_verify_x509_cert()` の処理:

1. `BIO_new_mem_buf` + `PEM_read_bio_X509` で先頭証明書を読む。
2. `X509_digest(cert, EVP_sha256(), ...)` で64文字小文字hexのSHA-256を作る。
3. `X509_NAME_print_ex(..., XN_FLAG_RFC2253)` で主体・発行者を文字列化する。
4. `X509_get0_notBefore/notAfter` と `ASN1_TIME_to_tm` でUTC表示を作り、
   `X509_cmp_current_time` で期限切れ・開始前・判定不能を求める。
5. `X509_check_host` と `X509_check_ip_asc` でCN/SAN/IP SANを確認する。
   `[IPv6]` の括弧と末尾ドットは正規化して再試行する。
6. コールバックのhost/portを `ServerHostname/ServerPort` と比較する。
7. FreeRDPの `VERIFY_CERT_FLAG_*` を reasons へ変換する。
8. 保存済みピンがある場合は正規化して比較する。

承認条件:

```text
ピンが存在し、SHA-256が完全一致
かつ 利用者が別経路で確認したSHA-256を入力し、提示値と完全一致
かつ 期限内（開始済み・未失効・期間判定可能）
かつ host/portが要求と一致
かつ リダイレクト・ゲートウェイ・旧方式・解析不能でない
=> 2（今回のセッションのみ承認）

名前不一致は上記の拒否条件に含めない。IPアドレス・VPN・別名接続では
証明書名が一致しないことがあるため、警告を表示したうえで明示的な指紋照合に限り許可する。
```

それ以外は `0` を返して拒否し、詳細を `WingContext` に記録する。

さらに、コールバック拒否後に `freerdp_connect()` が成功を返した場合は、
接続を破棄して失敗扱いにする（fail closed）。

## 6. 信頼ストアの構造

Android SharedPreferences:

- ファイル: `wingrdp_certificate_trust`
- キー: `trusted_certificates_json`

JSON配列の各要素:

```json
{
  "host": "server.example",
  "port": 3389,
  "fingerprint": "64文字の小文字hex",
  "subject": "CN=...",
  "issuer": "CN=...",
  "savedAt": 1730000000000
}
```

検証規則:

- hostはtrim・小文字化・末尾ドット除去・IPv6括弧除去。空白・制御文字は無効。
- portは `1..65535`。
- fingerprintはコロン・空白を除去し、64文字のhexだけ許可。
- 不正要素は無視し、`ignored` として数える。
- JSON全体が壊れている場合は `unreadable=true`、信頼0件。
- 同じ `host:port` に異なる指紋が複数ある場合は、その接続先を信頼しない。
- 最大256件。
- 保存失敗は呼び出し元へ `false` を返す。
- パスワードや秘密鍵は保存しない。

プリセットとの関係:

- 信頼はプリセット名ではなく `host:port` に紐付く。
- プリセット編集・削除で信頼は移動・削除されない。
- バックアップには含めない（別端末へ信頼判断だけを移さないため）。
- 設定画面から個別削除・全削除できる。

## 7. UIと接続ライフサイクル

1. 接続開始時、`CertificateTrust` から `host:port` のピンを取得して `nativeConnect` へ渡す。
2. ネイティブ検証失敗時:
   - 接続を拒否
   - `onCertificateRejected(...)` を呼ぶ
   - `onDisconnected("certificate rejected: <fp>")` を呼ぶ
3. UIは切断完了後にダイアログを表示する。
   - 接続先、SHA-256、主体、発行者、有効期間、理由、変更前指紋
   - 名前不一致の説明を常に表示
   - 承認可能な場合だけ、指紋入力欄と肯定ボタンを表示
   - 肯定ボタンは、入力したSHA-256が提示値と完全一致するまで無効
   - 表示中の指紋は入力欄へ自動入力しない
4. 承認時:
   - 入力指紋の一致、ダイアログの証明書、現在の接続先host/portを再照合
   - `pendingTrust` にメモリ保持
   - 同じ接続設定で再試行
5. `onConnected(certificateExceptionUsed=true)` かつ `pendingTrust` が接続先と一致した場合だけ、
   信頼ストアへ保存する。
6. キャンセル・Back・ダイアログ破棄では再試行しない。
7. 証明書拒否時は自動再接続しない。
8. Activity再生成時に承認状態を復元しない（再度確認する）。

## 8. 旧 known_hosts への対策

FreeRDPは `ConfigPath/certs/known_hosts` に一致する証明書があると、
コールバックを呼ばずに `accept_certificate = 2` とすることがある。
これはアプリの信頼判断を迂回する。

対策:

- `FreeRDP_ConfigPath` を `filesDir/freerdp-cert-config` へ設定する。
- 旧 `filesDir/.config/freerdp` は削除せず、参照しないだけにする。
- コールバックは常に `2` を返し、`known_hosts` を書かない。
- ライセンスストアも新しい `ConfigPath` を使うが、再交渉可能でユーザーデータは削除しない。

残存: 同一セッション内の `AcceptedCert` は、完全に同一のPEMであれば
リダイレクト先でも再利用され得る。永続ストアはhost:port単位のまま。

## 9. テストケース

WingRDPで追加したJVM試験（25件）:

### `CertificateTrustTest`

- host/portスコープ
- 大文字小文字・IPv6括弧・末尾ドットの正規化
- 端点変更時に旧ピンを継承しない
- 同一端点の証明書変更は置換、別端点は保持
- 個別削除・全削除
- 不正な指紋・host・portを保存しない
- 書込み失敗を報告
- 壊れたJSONは信頼0件
- 不正要素だけを無視
- 矛盾する重複ピンは信頼しない
- encode/decode往復

### `CertificateRejectionTest`

- 未信頼チェーンは明示承認可能
- ホスト名不一致は警告付きで明示承認可能
- 自己署名かつホスト名不一致も明示承認可能
- 期限切れ・開始前・期間不明・リダイレクト・
  ゲートウェイ・旧方式・端点不一致・解析不能は承認不可
- 不正な指紋は承認不可
- 入力指紋が完全一致した場合だけ照合成立
- 変更前ピンとの一致・不一致
- 複合理由でも強い失敗が優先
- IPv4・ホスト名・IPv6の表示

### 実機向けに残る試験

- ローカルTLSサーバーで `VerifyX509Certificate` が実際に呼ばれること
- システムCAで検証成功時にダイアログが出ないこと
- 自己署名の初回確認・承認・再接続
- 証明書変更時の再確認
- 期限切れ・名前不一致の拒否
- 旧known_hostsを置いた状態で迂回しないこと
- リダイレクト時の `AcceptedCert` 再利用
- 拒否後の自動再接続抑止

## 10. 残存制約

- Androidのユーザー追加CAはOpenSSLから見えない。
- ピンは葉証明書単位のため、失効・中間CA期限切れは明示信頼に包含される。
- 同一セッション内の完全同一PEM再利用は残る。
- 有効期間判定は端末時計に依存する。
- 信頼ストアは暗号化しない（秘密情報を含まない）。
- 旧RDP Securityはv1.5.0で無効化した。RDP Securityしか対応しないサーバーは接続できない。
- WingRDP v1.5.0時点でLG WING実機・ローカルTLSサーバーによるネイティブ経路の実行試験は未実施。

## 11. SWingRDPへ移植する際のチェックリスト

- [ ] `wing_check_cert()` にホスト名・期限・エンドポイントの強制拒否を追加する。
- [ ] ピン照合だけで `VERIFY_CERT_FLAG_MISMATCH` を通過させない。
- [ ] 可能なら `VerifyX509Certificate` へ移行し、PEMを直接解析する。
- [ ] 確認画面へ主体・発行者・有効期間・理由・変更前指紋を渡す。
- [ ] 信頼情報をプリセットから分離するか、少なくともプリセットのhost変更時に確実に破棄する。
- [ ] 破損データを信頼0件として扱う。
- [ ] `ConfigPath` を専用化し、旧known_hostsを参照しない。
- [ ] `RdpSecurity` を無効化する（SWingRDP v1.0.0は既に無効）。
- [ ] 接続成功後にのみ信頼を保存する。
- [ ] 拒否時に自動再接続しない。
- [ ] 端末上のローカルTLS試験を追加する。
- [ ] 既存の無条件受諾コードを残さない。
