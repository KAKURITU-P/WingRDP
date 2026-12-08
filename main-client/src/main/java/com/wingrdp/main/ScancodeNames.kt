package com.wingrdp.main

/**
 * Human-readable names for the Set-1 scancodes used by the input protocol,
 * for the log view (e.g. "KEY A sc=0x1E DOWN" instead of the bare number).
 *
 * Printable keys normally carry the inscribed character in the event's `cp`
 * field, so this table mainly covers named keys (Esc, arrows, F-keys,
 * modifiers...) and acts as a fallback for events without `cp`. Names are
 * physical key positions: punctuation entries use neutral US-style names
 * (Minus, Equals, ...) because the inscribed character depends on the
 * JIS/US layout, for which `cp` is the accurate source.
 *
 * Extended keys arrive as the base scancode with ext=true (e.g. Up is
 * sc=0x48, e=1; plain 0x48 is the numpad). [EXT] overrides [BASE] for those.
 */
object ScancodeNames {

    fun name(sc: Int, ext: Boolean): String? {
        if (ext) EXT[sc]?.let { return it }
        return BASE[sc]
    }

    private val BASE = mapOf(
        0x01 to "Esc",
        0x02 to "1", 0x03 to "2", 0x04 to "3", 0x05 to "4", 0x06 to "5",
        0x07 to "6", 0x08 to "7", 0x09 to "8", 0x0A to "9", 0x0B to "0",
        0x0C to "Minus",
        0x0D to "Equals",
        0x0E to "Backspace",
        0x0F to "Tab",
        0x10 to "Q", 0x11 to "W", 0x12 to "E", 0x13 to "R", 0x14 to "T",
        0x15 to "Y", 0x16 to "U", 0x17 to "I", 0x18 to "O", 0x19 to "P",
        0x1A to "LeftBracket",
        0x1B to "RightBracket",
        0x1C to "Enter",
        0x1D to "Ctrl(Left)",
        0x1E to "A", 0x1F to "S", 0x20 to "D", 0x21 to "F", 0x22 to "G",
        0x23 to "H", 0x24 to "J", 0x25 to "K", 0x26 to "L",
        0x27 to "Semicolon",
        0x28 to "Apostrophe",
        0x29 to "Grave",
        0x2A to "Shift(Left)",
        0x2B to "Backslash",
        0x2C to "Z", 0x2D to "X", 0x2E to "C", 0x2F to "V", 0x30 to "B",
        0x31 to "N", 0x32 to "M",
        0x33 to "Comma",
        0x34 to "Period",
        0x35 to "Slash",
        0x36 to "Shift(Right)",
        0x38 to "Alt(Left)",
        0x39 to "Space",
        0x3A to "CapsLock",
        0x3B to "F1", 0x3C to "F2", 0x3D to "F3", 0x3E to "F4", 0x3F to "F5",
        0x40 to "F6", 0x41 to "F7", 0x42 to "F8", 0x43 to "F9", 0x44 to "F10",
        0x47 to "Numpad7",
        0x48 to "Numpad8",
        0x49 to "Numpad9",
        0x4A to "NumpadMinus",
        0x4B to "Numpad4",
        0x4C to "Numpad5",
        0x4D to "Numpad6",
        0x4E to "NumpadPlus",
        0x4F to "Numpad1",
        0x50 to "Numpad2",
        0x51 to "Numpad3",
        0x52 to "Numpad0",
        0x53 to "NumpadDot",
        0x57 to "F11",
        0x58 to "F12",
        0x5B to "Win(Left)",
        0x5C to "Win(Right)",
        0x5D to "Menu",
        // JIS-only positions used by this keyboard (see input-pad KeyLayout).
        0x73 to "RO(JIS)",
        0x7D to "Yen(JIS)",
    )

    private val EXT = mapOf(
        0x1C to "Enter(numpad)",
        0x1D to "Ctrl(Right)",
        0x35 to "Slash(numpad)",
        0x38 to "Alt(Right)",
        0x47 to "Home",
        0x48 to "Up",
        0x49 to "PgUp",
        0x4B to "Left",
        0x4D to "Right",
        0x4F to "End",
        0x50 to "Down",
        0x51 to "PgDn",
        0x52 to "Ins",
        0x53 to "Del",
        0x5B to "Win(Right)",
    )
}
