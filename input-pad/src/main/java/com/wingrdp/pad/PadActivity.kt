package com.wingrdp.pad
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject


class PadActivity : AppCompatActivity(), KeyboardView.Listener, TouchPadView.Listener {

    private lateinit var statusView: TextView
    private lateinit var hapticsButton: TextView
    private lateinit var displayTouchButton: TextView
    private lateinit var keyboard: KeyboardView
    private lateinit var touchpad: TouchPadView
    private lateinit var client: PadClient
    private var hapticsEnabled = true
    private var displayTouchEnabled = true

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.apply(this)
        super.onCreate(savedInstanceState)
        android.util.Log.d("WingPad", "PadActivity onCreate displayId=${DisplayCompat.displayId(this)}")
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enterImmersive()
        hapticsEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getBoolean(KEY_HAPTICS, true)
        displayTouchEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getBoolean(KEY_DISPLAY_TOUCH, true)
        buildUi()

        client = PadClient(
            context = this,
            initialDisplayTouchEnabled = displayTouchEnabled,
            onState = { state ->
                runOnUiThread {
                    val stateText = getString(
                        when (state) {
                            PadClient.ConnectionState.CONNECTING -> R.string.status_connecting
                            PadClient.ConnectionState.CONNECTED -> R.string.status_connected
                            PadClient.ConnectionState.RETRYING -> R.string.status_retrying
                        }
                    )
                    statusView.text = getString(R.string.status_display_state, displayIdLabel, stateText)
                    android.util.Log.d("WingPad", "state=$state")
                }
            },
            onConfig = { json -> applyConfig(json) },
        )
        client.start()
    }

    private val displayIdLabel: String
        get() = "Disp ${DisplayCompat.displayId(this)}"

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersive()
    }

    /**
     * ナビバー・ステータスバーを隠す。フォーカス可能なウィンドウでないと効かない。
     * onCreate の時点ではまだビューがウィンドウに付いておらず失敗するので、
     * 付いた後に実行する。
     */
    private fun enterImmersive() {
        val decor = window.decorView
        if (!decor.isAttachedToWindow) {
            decor.post { enterImmersive() }
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                ViewCompat.getWindowInsetsController(decor)?.let { c ->
                    c.hide(WindowInsetsCompat.Type.systemBars())
                    c.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                decor.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            }
        } catch (e: Exception) {
            android.util.Log.w("WingPad", "immersive unavailable: ${e.message}")
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@PadActivity, R.color.input_bg))
        }

        statusView = TextView(this).apply {
            text = getString(R.string.status_starting, displayIdLabel)
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@PadActivity, R.color.success))
            setPadding(16, 8, 16, 8)
        }

        val disconnectButton = android.widget.TextView(this).apply {
            text = getString(R.string.disconnect)
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@PadActivity, R.color.key_text))
            gravity = android.view.Gravity.CENTER
            setPadding(28, 14, 28, 14)
            setBackgroundColor(ContextCompat.getColor(this@PadActivity, R.color.key))
            setOnClickListener {
                client.send(EventJson.disconnect())
                statusView.text = getString(R.string.disconnect_sent, displayIdLabel)
            }
        }

        displayTouchButton = TextView(this).apply {
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@PadActivity, R.color.key_text))
            gravity = android.view.Gravity.CENTER
            setPadding(12, 14, 12, 14)
            setOnClickListener { setDisplayTouchEnabled(!displayTouchEnabled) }
        }
        updateDisplayTouchButton()

        keyboard = KeyboardView(this).apply {
            listener = this@PadActivity
            isHapticFeedbackEnabled = hapticsEnabled
            keyboardLayout = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_KEYBOARD_LAYOUT, "") ?: ""
        }
        touchpad = TouchPadView(this).apply {
            listener = this@PadActivity
            isHapticFeedbackEnabled = hapticsEnabled
            sensitivity = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getFloat(KEY_CURSOR_SPEED, 1.0f).coerceIn(0.5f, 3.0f)
            scrollFactor = 1.5f * getSharedPreferences(PREFS, MODE_PRIVATE)
                .getFloat(KEY_SCROLL_SPEED, 1.0f).coerceIn(0.5f, 3.0f)
            naturalScroll = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_NATURAL_SCROLL, false)
            scrollInertia = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_SCROLL_INERTIA, false)
        }
        keyboard.touchDelegate = { ev -> touchpad.dispatchTouchEvent(ev) }

        hapticsButton = TextView(this).apply {
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@PadActivity, R.color.key_text))
            gravity = android.view.Gravity.CENTER
            setPadding(16, 14, 16, 14)
            setOnClickListener { setHapticsEnabled(!hapticsEnabled) }
        }
        updateHapticsButton(hapticsButton)

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(statusView, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ))
            addView(hapticsButton, LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(4, 4, 4, 4) })
            addView(displayTouchButton, LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(4, 4, 4, 4) })
            addView(disconnectButton, LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(8, 4, 12, 4) })
        }

        root.addView(statusRow)
        root.addView(keyboard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.5f
        ))
        root.addView(touchpad, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f
        ).apply { topMargin = (8 * resources.displayMetrics.density).toInt() })
        setContentView(root)
    }

    private fun setHapticsEnabled(enabled: Boolean) {
        hapticsEnabled = enabled
        keyboard.isHapticFeedbackEnabled = enabled
        touchpad.isHapticFeedbackEnabled = enabled
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_HAPTICS, enabled)
            .apply()
        updateHapticsButton(hapticsButton)
    }

    private fun updateHapticsButton(button: TextView) {
        button.text = getString(
            if (hapticsEnabled) R.string.haptics_on else R.string.haptics_off
        )
        button.setTextColor(ContextCompat.getColor(this@PadActivity, R.color.key_text))
        button.setBackgroundColor(
            if (hapticsEnabled) ContextCompat.getColor(this@PadActivity, R.color.key_modifier_on) else ContextCompat.getColor(this@PadActivity, R.color.key)
        )
    }

    private fun setDisplayTouchEnabled(enabled: Boolean) {
        displayTouchEnabled = enabled
        client.setDisplayTouchEnabled(enabled)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_DISPLAY_TOUCH, enabled)
            .apply()
        updateDisplayTouchButton()
    }

    private fun updateDisplayTouchButton() {
        displayTouchButton.text = getString(
            if (displayTouchEnabled) R.string.display_touch_on else R.string.display_touch_off
        )
        displayTouchButton.setTextColor(ContextCompat.getColor(this@PadActivity, R.color.key_text))
        displayTouchButton.setBackgroundColor(
            if (displayTouchEnabled) ContextCompat.getColor(this@PadActivity, R.color.key_modifier_on) else ContextCompat.getColor(this@PadActivity, R.color.key)
        )
    }

    override fun onDestroy() {
        client.stop()
        super.onDestroy()
    }

    /** Applies language and layout from Display. Haptics/display touch stay local. */
    private fun applyConfig(json: String) {
        try {
            val event = JSONObject(json)
            if (event.optString("t") != "config") return
            val language = event.optString("uiLanguage", LocaleHelper.FOLLOW_SYSTEM)
            val layout = event.optString("keyboardLayout", "")
            val theme = event.optString("theme", "")
            val cursorSpeed = event.optDouble("cursorSpeed", 1.0).toFloat()
            val scrollSpeed = event.optDouble("scrollSpeed", 1.0).toFloat()
            val naturalScroll = event.optBoolean("naturalScroll", false)
            val scrollInertia = event.optBoolean("scrollInertia", false)
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val languageChanged = language != LocaleHelper.uiLanguage(this)
            val themeChanged = theme != prefs.getString(ThemeHelper.KEY_THEME, "")
            prefs.edit()
                .putString(LocaleHelper.KEY_UI_LANGUAGE, language)
                .putString(KEY_KEYBOARD_LAYOUT, layout)
                .putString(ThemeHelper.KEY_THEME, theme)
                .putFloat(KEY_CURSOR_SPEED, cursorSpeed)
                .putFloat(KEY_SCROLL_SPEED, scrollSpeed)
                .putBoolean(KEY_NATURAL_SCROLL, naturalScroll)
                .putBoolean(KEY_SCROLL_INERTIA, scrollInertia)
                .apply()
            runOnUiThread {
                keyboard.keyboardLayout = layout
                touchpad.sensitivity = cursorSpeed.coerceIn(0.5f, 3.0f)
                touchpad.scrollFactor = 1.5f * scrollSpeed.coerceIn(0.5f, 3.0f)
                touchpad.naturalScroll = naturalScroll
                touchpad.scrollInertia = scrollInertia
                if (!scrollInertia) touchpad.stopScrollFling()
                if (themeChanged) ThemeHelper.apply(this)
                else if (languageChanged) recreate()
            }
        } catch (e: Exception) {
            android.util.Log.e("WingPad", "config parse: ${e.message}")
        }
    }

    // ---- KeyboardView.Listener ----

    override fun onKey(scancode: Int, mods: Mods, ext: Boolean, printed: Char?) {
        client.send(EventJson.key(scancode, true, mods, ext, printed))
        client.send(EventJson.key(scancode, false, Mods(), ext, printed))
    }

    override fun onModTap(scancode: Int, ext: Boolean) {
        client.send(EventJson.tapMod(scancode, ext))
    }

    override fun onUnicode(codePoint: Int) {
        client.send(EventJson.unicode(codePoint))
    }

    // ---- TouchPadView.Listener ----

    override fun onMove(dx: Int, dy: Int) {
        client.send(EventJson.mouse(dx, dy))
    }

    override fun onTap(btn: String) {
        client.send(EventJson.tap(btn))
    }

    override fun onButton(btn: String, down: Boolean) {
        client.send(EventJson.button(btn, down))
    }

    override fun onScroll(dx: Int, dy: Int) {
        client.send(EventJson.scroll(dx, dy))
    }

    companion object {
        private const val PREFS = "wingrdp_pad_settings"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_DISPLAY_TOUCH = "display_touch_enabled"
        private const val KEY_KEYBOARD_LAYOUT = "keyboard_layout"
        private const val KEY_CURSOR_SPEED = "cursor_speed"
        private const val KEY_SCROLL_SPEED = "scroll_speed"
        private const val KEY_NATURAL_SCROLL = "natural_scroll"
        private const val KEY_SCROLL_INERTIA = "scroll_inertia"
    }
}
