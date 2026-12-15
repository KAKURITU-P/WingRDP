# Server certificate verification and trust

This document describes the certificate review backported from SWingRDP v1.0.0
(`4474541`) and adapted to WingRDP's FreeRDP 3.34.2 / JNI architecture.

## Previous behavior

WingRDP set `FreeRDP_IgnoreCertificate = TRUE` and its verification callback
returned `2` unconditionally. Every server certificate was accepted, including
changed certificates, expired certificates and certificates issued for a
different host.

## Behavior after this change

FreeRDP's normal verification still runs first. A certificate that validates
against the Android system CA directory and matches the requested hostname
connects without any extra prompt.

`FreeRDP_IgnoreCertificate` and `FreeRDP_AutoAcceptCertificate` are both off.
When normal verification fails, the `VerifyX509Certificate` callback receives
the server certificate in PEM form and applies this policy:

| Condition | Result |
| --- | --- |
| Callback host/port differs from the requested server/port | Reject |
| Certificate name does not match the server (OpenSSL `X509_check_host` / `X509_check_ip_asc`, or FreeRDP's mismatch flag) | Reject unless the exact SHA-256 is entered by the user; the mismatch stays visible |
| Certificate is expired, not yet valid, or its validity cannot be read | Reject |
| Redirected, gateway, or legacy-security connection | Reject |
| Certificate cannot be parsed | Reject |
| A saved SHA-256 matches and none of the above applies | Accept this session only |
| No saved SHA-256, or a different SHA-256 | Reject and report details |

Accepting returns `2`, which tells FreeRDP to accept the certificate for this
session only. WingRDP never writes FreeRDP's `known_hosts` file.

## Trust model

- **PKI first.** System-trusted certificates are never pinned and never prompt.
- **Explicit exception second.** A SHA-256 exception is only offered for a
  certificate whose validity period is current and whose endpoint matches the
  request. A name mismatch is allowed but is never hidden: it is explained as a
  normal consequence of IP, VPN or alias connections, and the user must type or
  paste the SHA-256 obtained through a separate trusted channel. The displayed
  fingerprint is never copied into that field automatically. The dialog says
  that displaying a certificate is not proof of identity.
- **Independent confirmation required.** The trust button stays disabled until
  the normalized entered fingerprint exactly equals the offered fingerprint.
  The same check is repeated before the retry is started.
- **Endpoint scoped.** Exceptions are stored for a normalized `host:port`, not
  for a connection preset. Editing or deleting a preset cannot move an exception
  to another server, and two presets may reuse one exception.
- **Session scoped until success.** The approved pin is used for one retry. It is
  written to the trust store only after that connection succeeds. A failed
  authentication or network attempt does not save trust.
- **Change is visible.** A different certificate for an endpoint with a saved
  pin shows the old and new SHA-256 and requires a new decision. The old pin is
  replaced only after the new connection succeeds.
- **Reject means abort.** Cancel, Back and dialog dismissal leave the connection
  stopped. Certificate rejection never enters the automatic reconnect loop.
- **No implicit approval.** There is no auto-approve path after Activity
  recreation or process death; the user is asked again.
- **Fail closed.** Malformed JSON, invalid fingerprints, invalid ports,
  duplicate endpoint entries with conflicting pins, and unreadable records
  yield no trust. They never yield an approval.

## Review dialog layout

The review dialog is sized from the currently visible window frame, not from
the full display:

- Width is capped at `640dp` and at the frame width minus margins.
- Height is `92%` of the frame, capped at `680dp`.
- Certificate details, the name-mismatch warning, the SHA-256 input and the
  live match status live inside a `BoundedScrollView` whose height reserves
  space for the title and button panel.
- The content uses `20dp` horizontal padding, matching the SWingRDP review
  dialog, and a compact vertical rhythm (2-12dp). The fingerprint is shown in
  a selectable monospace value.
- Secondary details are collapsible. They start folded only in landscape for a
  trustable, unchanged certificate. They are expanded in portrait, for any
  non-trustable certificate (so the reasons stay visible), and for a changed
  certificate (so the previously saved SHA-256 stays visible). In landscape the
  subject/issuer and validity pairs are arranged in two columns.
- The scroll view has a small vertical padding and `clipToPadding=false`, so
  text is not clipped at the top or bottom edge.
- Approve and Cancel/Close belong to the AlertDialog button panel outside the
  scroll area, so they stay reachable while the content scrolls.
- `SOFT_INPUT_ADJUST_RESIZE` and a global-layout listener recompute the bounds
  when the IME opens or closes. The fingerprint field uses
  `IME_FLAG_NO_EXTRACT_UI` so landscape typing does not replace the dialog with
  a full-screen extract editor.
- The name-mismatch explanation appears once, above the fingerprint field; the
  short hostname reason is omitted from the reason list to avoid duplication.

These are layout changes only. The exact entered-fingerprint check, the
disabled approve button, the hard rejections and the save-after-success rule
are unchanged.

## Manual trust option (VPN / IP connections)

For connections where the certificate names the Windows computer but the user
reaches it through an IP address, VPN or alias, the review dialog offers an
optional manual-trust path in addition to independent verification:

- A checkbox acknowledges: "I am using a trusted network such as a VPN and
  understand the risk of trusting a certificate I have not verified."
- The checkbox starts unchecked for every new dialog and is never persisted.
- The "Copy displayed SHA-256" action stays disabled until the checkbox is
  checked. It writes the value to the clipboard only; it never fills the input.
- The user must paste the value into the confirmation field manually. The
  Connect button still requires an exact match and is never enabled
  automatically.
- Once the copy action is used, the match status and the button label say that
  this is manual trust, not independent verification.
- The dialog states that using a VPN does not prove the certificate is
  authentic, and that copying the displayed value is not an independent check.

Hard rejections are unchanged: expired, not-yet-valid, unknown validity,
unparsed, endpoint mismatch, redirect, gateway and legacy connections cannot be
approved even after the checkbox is checked. Trust is still endpoint scoped and
is saved only after the connection succeeds.

## Storage and preset relationship

Trust lives in the app-private `wingrdp_certificate_trust` preferences as a
validated JSON list containing host, port, SHA-256, subject, issuer and a
timestamp. It contains no password or private key. It is deliberately not part
of `BackupManager` exports: importing trust onto another device would move a
security decision without its context. Backups therefore restore presets but
not certificate exceptions.

`ProfileStore` was not changed. Existing presets and the encrypted credential
store remain compatible. The Settings screen lists saved exceptions and can
remove one or all of them.

## FreeRDP integration details

- A dedicated `FreeRDP_ConfigPath` (`filesDir/freerdp-cert-config`) is used so a
  stale `known_hosts` entry from an older WingRDP version cannot approve a
  certificate without reaching the callback. The old directory is left intact
  but is no longer consulted.
- `SSL_CERT_DIR` points OpenSSL at the Android system CA directories
  (`/system/etc/security/cacerts` and the Conscrypt APEX path when present).
- The callback parses the PEM with OpenSSL, which is already linked into
  `libfreerdp3.so`; no extra shared library is bundled.
- `VerifyX509Certificate` is preferred over `VerifyCertificateEx` because it
  supplies the certificate itself, allowing subject, issuer, validity period
  and IP SAN checks. FreeRDP's `VerifyCertificateEx` only supplies strings.

## Bypass audit

Checked against FreeRDP 3.34.2 (`tls.c`, `nego.c`, `certificate.c`) and the
WingRDP native source:

- `IgnoreCertificate` and `AutoAcceptCertificate` are explicitly off. WingRDP
  does not set `AuthenticationLevel`, so FreeRDP's default of `2` applies and
  the `AuthenticationLevel == 0` skip in `tls.c` is not reachable.
- `ExternalCertificateManagement` and `CertificateAcceptedFingerprints` are not
  set by WingRDP; the `VerifyX509Certificate` callback is registered.
- The FreeRDP certificate store uses a dedicated `ConfigPath`, so an old
  `known_hosts` entry cannot reach the `match == 0` auto-accept branch.
- RDP Security is no longer offered. If a server selects `PROTOCOL_RDP`,
  FreeRDP's negotiation fails instead of connecting without TLS.
- The native session aborts if `freerdp_connect()` reports success after the
  certificate callback rejected the server.
- Redirect and gateway flags are rejected whenever verification reaches the
  callback. A redirect target whose certificate passes normal PKI verification
  does not reach the callback and is unaffected.
- Within one session FreeRDP may reuse an accepted certificate (`AcceptedCert`)
  for a redirect only when the exact PEM is identical. This is the same
  certificate the user approved; the persistent trust store remains endpoint
  scoped.

## Security limitations

- OpenSSL sees the system CA store, not user-installed Android CAs. A server
  using a private or user-installed CA will be treated as untrusted and will
  require the explicit fingerprint flow.
- The pin trusts one exact leaf certificate. Chain-level errors such as
  revocation or an expired intermediate CA are therefore covered by the user's
  explicit decision rather than re-checked separately.
- Legacy RDP Security is no longer offered (`FreeRDP_RdpSecurity = FALSE`).
  It has no TLS certificate, so allowing it would let a server or an active
  attacker bypass certificate verification by selecting it. Servers that only
  support RDP Security can no longer connect; TLS or NLA is required. This is
  an intentional compatibility change in v1.5.0.
- FreeRDP may reuse an accepted certificate inside the same session for a
  redirect when the exact PEM is identical. The persistent trust store remains
  endpoint scoped.
- Validity checks depend on the device clock.
- The trust store is protected by the Android app sandbox, not encrypted. It
  contains public fingerprints and endpoint names, not secrets.
- Native TLS behavior has not been exercised on a physical LG Wing in this
  work. The JVM tests cover the trust store and review policy; the FreeRDP
  callback path is compile-verified and requires device testing.

## Tests

`main-client/src/test/java/com/wingrdp/main/`:

- `CertificateTrustTest` covers host/port scoping, normalization, pin
  replacement, deletion, invalid input, write failure, malformed JSON, ignored
  malformed entries, conflicting duplicate pins and encode/decode round trips.
- `CertificateRejectionTest` covers which failures may be explicitly pinned
  (untrusted chain, hostname mismatch, or both) and which may not (expired, not
  yet valid, unknown validity, redirect/gateway/legacy, endpoint mismatch,
  unparsed), plus exact fingerprint confirmation, change detection and endpoint
  formatting.

Build verification:

```powershell
./gradlew.bat "-PFREERDP_INSTALL_ROOT=<freerdp-prefix>" `
  "-POPENSSL_INCLUDE_DIR=<openssl-headers>" :main-client:testDebugUnitTest
./gradlew.bat "-PFREERDP_INSTALL_ROOT=<freerdp-prefix>" `
  "-POPENSSL_INCLUDE_DIR=<openssl-headers>" :main-client:assembleDebug
```
