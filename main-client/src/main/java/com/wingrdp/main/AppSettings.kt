package com.wingrdp.main

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Display-side settings. UI language and keyboard layout are pushed to the
 * connected input client as a `config` event. Display touch and haptics stay
 * on the input app so they can be toggled from its status row.
 */
object AppSettings {

    const val FOLLOW_SYSTEM = ""
    const val LANGUAGE_JAPANESE = "ja"
    const val LANGUAGE_ENGLISH = "en"
    const val LAYOUT_JIS = "jis"
    const val LAYOUT_US = "us"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"
    const val CURSOR_SPEED_DEFAULT = 1.0f
    const val SCROLL_SPEED_DEFAULT = 1.0f
    const val QUALITY_AUTO = 0
    const val QUALITY_BALANCED = 1
    const val QUALITY_LOW_BANDWIDTH = 2
    const val QUALITY_CUSTOM = 3
    const val AUDIO_QUALITY_STANDARD = 0
    const val AUDIO_QUALITY_LOW_BANDWIDTH = 1

    // Custom quality bit flags (stored as one Int).
    const val CUSTOM_COMPRESSION = 1
    const val CUSTOM_H264 = 1 shl 1
    const val CUSTOM_REMOTEFX = 1 shl 2
    const val CUSTOM_DISABLE_EFFECTS = 1 shl 3
    const val CUSTOM_FONT_SMOOTHING = 1 shl 4
    const val CUSTOM_DESKTOP_COMPOSITION = 1 shl 5
    const val CUSTOM_CONNECTION_SHIFT = 8
    const val CUSTOM_CONNECTION_MASK = 0xF shl CUSTOM_CONNECTION_SHIFT

    // FreeRDP CONNECTION_TYPE_* values (see freerdp/settings.h).
    const val CONNECTION_MODEM = 1
    const val CONNECTION_BROADBAND_LOW = 2
    const val CONNECTION_BROADBAND_HIGH = 4
    const val CONNECTION_WAN = 5
    const val CONNECTION_LAN = 6
    const val CONNECTION_AUTODETECT = 7

    /** Balanced-like default for the custom preset. */
    val DEFAULT_QUALITY_CUSTOM: Int =
        CUSTOM_COMPRESSION or CUSTOM_H264 or CUSTOM_REMOTEFX or CUSTOM_DISABLE_EFFECTS or
            (CONNECTION_BROADBAND_HIGH shl CUSTOM_CONNECTION_SHIFT)

    private const val PREFS = "wingrdp_settings"
    private const val KEY_UI_LANGUAGE = "ui_language"
    private const val KEY_KEYBOARD_LAYOUT = "keyboard_layout"
    private const val KEY_THEME = "theme"
    private const val KEY_CURSOR_SPEED = "cursor_speed"
    private const val KEY_SCROLL_SPEED = "scroll_speed"
    private const val KEY_NATURAL_SCROLL = "natural_scroll"
    private const val KEY_SCROLL_INERTIA = "scroll_inertia"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_CONNECTION_QUALITY = "connection_quality"
    private const val KEY_QUALITY_CUSTOM = "quality_custom"
    private const val KEY_AUDIO_PLAYBACK = "audio_playback"
    private const val KEY_AUDIO_QUALITY = "audio_quality"
    private const val KEY_RDP_UDP = "rdp_udp"
    private const val KEY_INPUT_PACKAGE = "input_package"
    private const val KEY_INPUT_ACTIVITY = "input_activity"
    private const val KEY_INPUT_APPS = "input_apps"
    private const val KEY_EXPERIMENTAL = "experimental_features"
    private const val KEY_SWIVEL_MODE_FORCE_DISABLED = "swivel_mode_force_disabled"

    /** An input app the user explicitly registered in Display settings. */
    data class InputApp(
        val label: String,
        val packageName: String,
        val activityName: String,
    ) {
        override fun toString(): String = label
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun uiLanguage(context: Context): String =
        prefs(context).getString(KEY_UI_LANGUAGE, FOLLOW_SYSTEM) ?: FOLLOW_SYSTEM

    fun setUiLanguage(context: Context, value: String) =
        prefs(context).edit().putString(KEY_UI_LANGUAGE, value).commit()

    fun keyboardLayout(context: Context): String =
        prefs(context).getString(KEY_KEYBOARD_LAYOUT, FOLLOW_SYSTEM) ?: FOLLOW_SYSTEM

    fun setKeyboardLayout(context: Context, value: String) =
        prefs(context).edit().putString(KEY_KEYBOARD_LAYOUT, value).commit()

    /** Empty follows the system night mode; otherwise "dark" or "light". */
    fun theme(context: Context): String =
        prefs(context).getString(KEY_THEME, FOLLOW_SYSTEM) ?: FOLLOW_SYSTEM

    fun setTheme(context: Context, value: String) =
        prefs(context).edit().putString(KEY_THEME, value).commit()

    /** Cursor movement multiplier for the input trackpad (0.5 .. 3.0). */
    fun cursorSpeed(context: Context): Float =
        prefs(context).getFloat(KEY_CURSOR_SPEED, CURSOR_SPEED_DEFAULT)

    fun setCursorSpeed(context: Context, value: Float) =
        prefs(context).edit().putFloat(KEY_CURSOR_SPEED, value.coerceIn(0.5f, 3.0f)).commit()

    /** Two-finger / scroll-strip speed multiplier (0.5 .. 3.0). */
    fun scrollSpeed(context: Context): Float =
        prefs(context).getFloat(KEY_SCROLL_SPEED, SCROLL_SPEED_DEFAULT)

    fun setScrollSpeed(context: Context, value: Float) =
        prefs(context).edit().putFloat(KEY_SCROLL_SPEED, value.coerceIn(0.5f, 3.0f)).commit()

    /** Reverses the wheel direction for two-finger / scroll-strip scrolling. */
    fun naturalScroll(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NATURAL_SCROLL, false)

    fun setNaturalScroll(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_NATURAL_SCROLL, value).commit()

    /** Keeps scrolling with inertia after lifting fingers from two-finger / scroll-strip scrolling. */
    fun scrollInertia(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCROLL_INERTIA, false)

    fun setScrollInertia(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SCROLL_INERTIA, value).commit()

    /** Keeps the display awake while an RDP session is connected. */
    fun keepScreenOn(context: Context): Boolean =
        prefs(context).getBoolean(KEY_KEEP_SCREEN_ON, true)

    fun setKeepScreenOn(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_KEEP_SCREEN_ON, value).commit()

    /** Connection quality preset: 0=auto, 1=balanced, 2=low bandwidth, 3=custom. */
    fun connectionQuality(context: Context): Int =
        prefs(context).getInt(KEY_CONNECTION_QUALITY, QUALITY_AUTO)
            .coerceIn(QUALITY_AUTO, QUALITY_CUSTOM)

    fun setConnectionQuality(context: Context, value: Int) =
        prefs(context).edit()
            .putInt(KEY_CONNECTION_QUALITY, value.coerceIn(QUALITY_AUTO, QUALITY_CUSTOM))
            .commit()

    /** Allow FreeRDP reliable UDP multitransport when the server offers it. */
    fun rdpUdpEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_RDP_UDP, false)

    fun setRdpUdpEnabled(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_RDP_UDP, value).commit()

    /** Bit flags used when [connectionQuality] is [QUALITY_CUSTOM]. */
    fun qualityCustom(context: Context): Int =
        prefs(context).getInt(KEY_QUALITY_CUSTOM, DEFAULT_QUALITY_CUSTOM)

    fun setQualityCustom(context: Context, value: Int) =
        prefs(context).edit()
            .putInt(KEY_QUALITY_CUSTOM, value and (CUSTOM_CONNECTION_MASK or 0x3F))
            .commit()

    fun customConnectionType(context: Context): Int =
        (qualityCustom(context) and CUSTOM_CONNECTION_MASK) ushr CUSTOM_CONNECTION_SHIFT

    fun audioPlayback(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUDIO_PLAYBACK, true)

    fun setAudioPlayback(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUDIO_PLAYBACK, value).commit()

    /**
     * Remote audio format profile, only used when audio playback is on:
     * 0=standard (server default format, high quality mode),
     * 1=low bandwidth (medium quality mode requested from the rdpsnd channel).
     */
    fun audioQuality(context: Context): Int =
        prefs(context).getInt(KEY_AUDIO_QUALITY, AUDIO_QUALITY_STANDARD)
            .coerceIn(AUDIO_QUALITY_STANDARD, AUDIO_QUALITY_LOW_BANDWIDTH)

    fun setAudioQuality(context: Context, value: Int) =
        prefs(context).edit()
            .putInt(
                KEY_AUDIO_QUALITY,
                value.coerceIn(AUDIO_QUALITY_STANDARD, AUDIO_QUALITY_LOW_BANDWIDTH),
            )
            .commit()

    /** Empty means fall back to the bundled WingRDP Input app. */
    fun inputPackage(context: Context): String =
        prefs(context).getString(KEY_INPUT_PACKAGE, "") ?: ""

    fun setInputPackage(context: Context, value: String) =
        prefs(context).edit().putString(KEY_INPUT_PACKAGE, value).commit()

    /** Empty means fall back to the bundled WingRDP Input launcher. */
    fun inputActivity(context: Context): String =
        prefs(context).getString(KEY_INPUT_ACTIVITY, "") ?: ""

    fun setInputActivity(context: Context, value: String) =
        prefs(context).edit().putString(KEY_INPUT_ACTIVITY, value).commit()

    /** Apps shown in the auto-launch selector (the default entry is implicit). */
    fun inputApps(context: Context): List<InputApp> {
        val raw = prefs(context).getString(KEY_INPUT_APPS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val packageName = item.optString("packageName")
                if (packageName.isEmpty()) null else InputApp(
                    label = item.optString("label", packageName).ifEmpty { packageName },
                    packageName = packageName,
                    activityName = item.optString("activityName"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun setInputApps(context: Context, apps: List<InputApp>) =
        prefs(context).edit().putString(
            KEY_INPUT_APPS,
            JSONArray().apply {
                apps.forEach { app ->
                    put(
                        JSONObject().apply {
                            put("label", app.label)
                            put("packageName", app.packageName)
                            put("activityName", app.activityName)
                        },
                    )
                }
            }.toString(),
        ).commit()

    /** 実験的機能（Android 操作など）を本体画面に出すか。既定では出さない。 */
    fun experimentalFeatures(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXPERIMENTAL, false)

    fun setExperimentalFeatures(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_EXPERIMENTAL, value).commit()

    /** Do not require swivel mode or a secondary display for RDP. */
    fun swivelModeForceDisabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SWIVEL_MODE_FORCE_DISABLED, false)

    fun setSwivelModeForceDisabled(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SWIVEL_MODE_FORCE_DISABLED, value).commit()

    /** Sent to the input client immediately after it connects. */
    /**
     * Android 操作モード中は true にし、パッドを US 配列に切り替える。
     * Wing は物理キーボード用の JIS 配列を持たず、仮想キーボードは常に US として解釈されるため。
     * RDP のときはユーザーの設定（JIS / US）のまま。プロセス内の一時状態で、保存はしない。
     */
    @Volatile
    var forceUsKeyboard: Boolean = false

    fun configJson(context: Context): String = JSONObject().apply {
        put("t", "config")
        put("v", 1)
        put("uiLanguage", uiLanguage(context))
        put("keyboardLayout", if (forceUsKeyboard) LAYOUT_US else keyboardLayout(context))
        put("theme", theme(context))
        put("cursorSpeed", cursorSpeed(context).toDouble())
        put("scrollSpeed", scrollSpeed(context).toDouble())
        put("naturalScroll", naturalScroll(context))
        put("scrollInertia", scrollInertia(context))
    }.toString()
}
