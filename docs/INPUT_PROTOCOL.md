# WingRDP Input Protocol

This document describes the local input protocol accepted by WingRDP Display. It lets an independently launched Android app provide its own keyboard, touchpad, game controller, or other input UI.

Japanese version: [INPUT_PROTOCOL.ja.md](INPUT_PROTOCOL.ja.md)

## How to use it

1. Install and launch WingRDP Display.
2. Connect to a remote PC and keep the RDP session active.
3. Launch your custom input app separately. It does not need to use WingRDP Input's package name or be launched by Display.
4. Connect to `127.0.0.1:3390` from the same Android device and send newline-delimited JSON events.

The server listens only on the IPv4 loopback interface. Custom clients can connect even while the official WingRDP Input is running, because the official app uses a separate signature-protected Binder channel. The protocol has no authentication or event acknowledgements; keep the connection local to the device. Events from TCP clients can control the RDP session only; they cannot inject into Android through Shizuku.

## Framing and startup

- Transport: TCP over Android loopback, `127.0.0.1:3390` (RDP control only).
- Encoding: UTF-8 JSON, one complete object per line (`\n`).
- Send a `hello` event first. The current server recognizes `displayTouch`; other hello fields are informational.
- The server sends one `config` event right after connect. There are no other protocol responses. A successful TCP connection means only that the socket connected, not that an RDP session is ready.
- Events sent before a client connects are not queued by WingRDP Display. Reconnect after a disconnect and send `hello` again.

Example stream:

```text
{"t":"hello","app":"my-input","v":1,"displayTouch":true}
{"t":"key","sc":30,"down":true,"c":0,"s":0,"a":0,"w":0,"e":0}
{"t":"key","sc":30,"down":false,"c":0,"s":0,"a":0,"w":0,"e":0}
```

## Events

Fields not listed for an event are ignored. Unknown event types are ignored.

| `t` | Fields | Behavior |
| --- | --- | --- |
| `hello` | `app` string, `v` integer, `displayTouch` boolean | Announces the client. Sets whether tapping the main display sends clicks; defaults to `true` if omitted. |
| `key` | `sc` integer, `down` boolean, `e` 0/1, `c`/`s`/`a`/`w` 0/1 | Sends a keyboard scan code down/up. `e:1` marks an extended (E0) scan code. Modifier flags mean Ctrl, Shift, Alt, and Windows respectively. |
| `tapmod` | `sc` integer, `e` 0/1 | Sends the specified scan code down and immediately up. Useful for a one-shot modifier key. |
| `unicode` | `cp` BMP Unicode code point integer | Sends a Unicode character, for text that has no suitable physical key event. Values above `U+FFFF` are ignored by the current Display implementation. |
| `mouse` | `dx`, `dy` integers | Moves the remote pointer by relative deltas. Current Display multiplies each delta by 2 before moving the pointer. |
| `tap` | `btn`: `left` or `right` | Sends a complete mouse click. Any value other than `right` is treated as `left`. |
| `btn` | `btn`: `left` or `right`, `down` boolean | Sends mouse button down/up. Any value other than `right` is treated as `left`. Always send the matching release. |
| `scroll` | `dx`, `dy` integers | Sends horizontal/vertical wheel input. Zero means no movement on that axis; sign controls direction. Magnitude controls the requested wheel amount. |
| `display_touch` | `enabled` boolean | Enables or disables click-by-touch on the main display. |
| `disconnect` | — | Requests that WingRDP Display end the current RDP session. |

## Display → Input events

Clients receive the following event once, immediately after connecting. Custom clients may safely ignore it.

| `t` | Fields | Behavior |
| --- | --- | --- |
| `config` | `uiLanguage` (`""` / `ja` / `en`), `keyboardLayout` (`""` / `jis` / `us`), `theme` (`""` / `dark` / `light`), `cursorSpeed` (0.5–3.0), `scrollSpeed` (0.5–3.0), `naturalScroll` (boolean), `scrollInertia` (boolean) | Reports Display settings. `""` means "follow device setting". WingRDP Input saves the values and applies them to its UI and touchpad. |

### Keyboard scan codes

`sc` uses Windows Set 1 keyboard scan-code values, not Android key-code values or USB HID usages. For example, `A` is `30` (`0x1E`) and `Enter` is `28` (`0x1C`). Use `e:1` for extended E0 keys such as the right-side modifier/navigation keys. Send a down event followed by an up event for ordinary keys.

When sending a `key` down event with modifier flags, Display presses those modifiers before the key. On key up it releases the key and then the active modifiers. For held modifiers across multiple keys, send explicit modifier down/up key events and use zero modifier flags on ordinary keys.

## Minimal Android Kotlin example

Add the `INTERNET` permission to the custom app manifest. Perform socket operations on a worker thread, never on the UI thread:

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

This opens a connection, sends `A`, and closes the socket. A real input app should keep the socket open while in use, reconnect after failures, and release any held keys or mouse buttons when focus is lost or the app disconnects.

## Runnable sample app

The repository includes [`input-sample/`](../input-sample/), a tiny standalone Android app with a different package ID (`com.wingrdp.sampleinput`). It has buttons for `A`, Enter, left click, and scrolling. It connects and retries automatically, so you can install it next to WingRDP Input and launch it manually. Only one input client can be connected at a time; close WingRDP Input first.

Build and install the sample from the repository root:

```powershell
./gradlew.bat :input-sample:assembleDebug
adb install -r input-sample/build/outputs/apk/debug/input-sample-debug.apk
```

Launch **WingRDP Input Sample** while WingRDP Display has an active RDP session.

## Versioning and compatibility

The initial protocol version is `1`. Include `v: 1` in `hello`. The current receiver routes event objects by their `t` field and ignores unknown event types, allowing clients to add optional fields. Check this document against the target WingRDP Display release when relying on newer event types.

## Implementation references

- Receiver: [`InputServer.kt`](../main-client/src/main/java/com/wingrdp/main/InputServer.kt)
- Settings and `config` payload: [`AppSettings.kt`](../main-client/src/main/java/com/wingrdp/main/AppSettings.kt)
- Event handling: [`MainActivity.kt`](../main-client/src/main/java/com/wingrdp/main/MainActivity.kt)
- Built-in client and serializers: [`PadClient.kt`](../input-pad/src/main/java/com/wingrdp/pad/PadClient.kt), [`EventJson.kt`](../input-pad/src/main/java/com/wingrdp/pad/EventJson.kt)

The repository is licensed under Apache License 2.0. See [`LICENSE`](../LICENSE) and [third-party notices](../THIRD_PARTY_NOTICES.md) for redistribution terms and bundled dependencies.
