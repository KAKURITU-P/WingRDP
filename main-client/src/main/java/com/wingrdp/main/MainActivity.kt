package com.wingrdp.main
import androidx.core.content.ContextCompat

import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Build
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.util.Log
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.util.Date

class MainActivity : AppCompatActivity(), InputServer.Listener, FreerdpSession.Listener,
    DisplayManager.DisplayListener {

    private lateinit var titleView: TextView
    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var formScroll: ScrollView
    private lateinit var formPanel: LinearLayout
    private lateinit var hostInput: EditText
    private lateinit var portInput: EditText
    private lateinit var userInput: EditText
    private lateinit var passInput: EditText
    private lateinit var resolutionSpinner: android.widget.Spinner
    private lateinit var customResolutionPanel: LinearLayout
    private lateinit var customWidthInput: EditText
    private lateinit var customHeightInput: EditText
    private lateinit var profileSpinner: android.widget.Spinner
    private lateinit var profileNameInput: EditText
    private lateinit var surfaceView: SurfaceView
    private lateinit var cursorOverlay: CursorOverlayView
    private lateinit var rdpFrame: android.widget.FrameLayout
    private lateinit var swivelGuideOverlay: View
    private lateinit var androidInputButton: Button
    private val androidInjector by lazy { AndroidInputInjector(this) }
    private val androidCursorOverlay by lazy { AndroidCursorOverlay(this) }
    @Volatile
    /** Android 操作モードが ON か。タイマーでは自動 OFF にしない（明示 OFF・切断・終了時のみ） */
    private var androidInputArmed = false
    private var cursorOverlayRequested = false
    private val displayManager by lazy {
        getSystemService(DISPLAY_SERVICE) as DisplayManager
    }

    private var profiles: MutableList<ProfileStore.Profile> = mutableListOf()
    private lateinit var trustStore: CertificateTrust.Store
    private var sessionSpec: ConnectionSpec? = null
    /** A certificate the user reviewed but has not yet trusted. */
    private var certificateReview: CertificateRejection? = null
    private var certificateDialog: AlertDialog? = null
    /** Pin approved in the dialog; saved only after a connection succeeds with it. */
    private var pendingTrust: PendingTrust? = null

    private data class PendingTrust(
        val host: String,
        val port: Int,
        val fingerprint: String,
        val subject: String,
        val issuer: String,
    )

    private lateinit var server: InputServer
    private var session: FreerdpSession? = null

    private var remoteW = 1920
    private var remoteH = 1080
    private var remoteSizeConfigured = false

    private var cursorX = remoteW / 2
    private var cursorY = remoteH / 2


    private var activeMods: List<Int> = emptyList()

    private var pendingConnect: (() -> Unit)? = null
    private var pendingRdpConnection: ConnectionSpec? = null
    private var pendingLandscapeSpec: ConnectionSpec? = null
    @Volatile private var displayTouchEnabled = true
    private var immersiveRdp = false
    private var padLaunchedForSession = false
    // Input channels are tracked separately so the log can tell the official
    // Binder pad from a custom TCP pad, and either one disconnecting does not
    // hide the other. padClientConnected remains the combined view used by
    // the pad auto-launch check.
    private var binderPadConnected = false
    private var tcpPadConnected = false
    private val padClientConnected: Boolean
        get() = binderPadConnected || tcpPadConnected

    // ---- Auto reconnect ----
    private var lastConnectionSpec: ConnectionSpec? = null
    private var reconnectAttempt = 0
    private var reconnectRunnable: Runnable? = null
    private var sessionWasConnected = false
    private val mainHandler = Handler(Looper.getMainLooper())
    /** Set when the user (or Android-input switch) intentionally ends the session. */
    private var intentionalDisconnect = false

    // ---- Clipboard sync ----
    private val clipboardManager by lazy {
        getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
    }
    private var clipboardSyncSuppressed = false
    private val clipboardListener =
        ClipboardManager.OnPrimaryClipChangedListener { pushLocalClipboard() }

    private val resolutionValues = listOf("auto", "1920x1080", "1600x900", "1280x720", "custom")
    private val resolutionLabels: List<String> by lazy {
        listOf(
            getString(R.string.resolution_auto),
            "1920 ・・・1080",
            "1600 ・・・900",
            "1280 ・・・720",
            getString(R.string.resolution_custom),
        )
    }

    private data class ConnectionSpec(
        val host: String,
        val port: Int,
        val domain: String,
        val user: String,
        val pass: String,
        val resolution: String,
    )

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.apply(this)
        super.onCreate(savedInstanceState)

        trustStore = CertificateTrustStore.from(this)
        buildUi()

        server = InputServer(
            listener = this,
            configProvider = { AppSettings.configJson(this) },
        )
        server.start()
        PadInputBridge.sink = object : PadInputBridge.Sink {
            override fun onPadConnected() {
                runOnUiThread {
                    binderPadConnected = true
                    appendLog(getString(R.string.log_pad_binder_connected))
                    appendLog(getString(R.string.log_android_input_trusted))
                }
            }

            override fun onPadDisconnected() {
                runOnUiThread {
                    binderPadConnected = false
                    appendLog(getString(R.string.log_pad_binder_disconnected))
                    disarmAndroidInput("pad binder disconnected")
                }
            }

            override fun onPadEvent(json: String) = onEvent(json, true)
        }
        androidInjector.onStateChanged = { runOnUiThread { refreshAndroidInputButton() } }
        androidInjector.onCursorMoved = { x, y ->
            runOnUiThread { androidCursorOverlay.move(x, y) }
        }
        loadProfiles()

        tryLoadConnectionConfig()
    }

    private fun tryLoadConnectionConfig() {
        try {
            val f = java.io.File(filesDir, "conn.json")
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            val host = o.optString("host")
            val user = o.optString("user")
            val pass = o.optString("password")
            val port = ProfileStore.normalizePort(
                o.optInt("port", ProfileStore.DEFAULT_PORT)
            )
            val domain = o.optString("domain", "")
            val resolution = ProfileStore.normalizeResolution(
                o.optString("resolution", ProfileStore.DEFAULT_RESOLUTION)
            )
            if (host.isEmpty() || user.isEmpty()) return
            appendLog(getString(R.string.log_conn_loaded))
            hostInput.setText(host)
            portInput.setText(port.toString())
            userInput.setText(if (domain.isEmpty()) user else "$domain\\$user")
            passInput.setText(pass)
            setResolution(resolution)
        } catch (e: Exception) {
            Log.e("WingRDP", "conn.json: ${e.message}")
        }
    }

    override fun onDestroy() {
        intentionalDisconnect = true
        cancelReconnect()
        certificateReview = null
        certificateDialog?.dismiss()
        certificateDialog = null
        pendingTrust = null
        stopClipboardSync()
        setKeepScreenOn(false)
        androidCursorOverlay.hide()
        PadInputBridge.sink = null
        androidInjector.destroy()
        session?.disconnect()
        if (::server.isInitialized)
            server.stop()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SETTINGS && resultCode == RESULT_OK) {
            recreate()
        }
    }

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        handleDisplayTopologyChanged()
    }

    override fun onStop() {
        displayManager.unregisterDisplayListener(this)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && immersiveRdp) setRdpImmersive(true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            pendingLandscapeSpec?.let {
                pendingLandscapeSpec = null
                startRdpConnection(it)
            }
        }
        if (remoteSizeConfigured && session?.isConnected == true) updateRemoteContentBounds()
        handleDisplayTopologyChanged()
    }

    override fun onDisplayAdded(displayId: Int) = handleDisplayTopologyChanged()

    override fun onDisplayChanged(displayId: Int) = handleDisplayTopologyChanged()

    override fun onDisplayRemoved(displayId: Int) = handleDisplayTopologyChanged()

    private fun setRdpImmersive(enabled: Boolean) {
        immersiveRdp = enabled
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(!enabled)
                window.insetsController?.let { controller ->
                    if (enabled) {
                        controller.hide(WindowInsets.Type.systemBars())
                        controller.systemBarsBehavior =
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else {
                        controller.show(WindowInsets.Type.systemBars())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if (enabled) {
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                } else {
                    View.SYSTEM_UI_FLAG_VISIBLE
                }
            }
        } catch (e: Exception) {
            Log.w("WingRDP", "immersive mode unavailable: ${e.message}")
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.app_bg))
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 20f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_strong))
            setPadding(48, 40, 48, 16)
            setOnClickListener {
                val showLog = logScroll.visibility != View.VISIBLE
                logScroll.visibility = if (showLog) View.VISIBLE else View.GONE
                if (showLog) scrollLogToBottom()
            }
        }
        titleView = title

        statusView = TextView(this).apply {
            text = getString(R.string.status_starting)
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.success))
            setPadding(48, 0, 48, 16)
        }

        fun editText(hintRes: Int, isPassword: Boolean = false) = EditText(this).apply {
            setHint(hintRes)
            textSize = 14f
            setSingleLine(true)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_hint))
            background = boxBackground()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            minimumHeight = dp(48)
            if (isPassword) {
                transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            }
        }

        hostInput = editText(R.string.hint_host)
        portInput = editText(R.string.hint_port).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        userInput = editText(R.string.hint_username)
        passInput = editText(R.string.hint_password, isPassword = true)

        customWidthInput = editText(R.string.hint_custom_width).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        customHeightInput = editText(R.string.hint_custom_height).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        customResolutionPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            addView(customWidthInput, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            ))
            addView(customHeightInput, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            ).apply { setMargins(dp(8), 0, 0, 0) })
        }
        resolutionSpinner = android.widget.Spinner(this).apply {
            background = boxBackground()
            setPadding(dp(12), dp(10), dp(28), dp(10))
            minimumHeight = dp(48)
            adapter = createProfileAdapter(resolutionLabels)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    if (::customResolutionPanel.isInitialized) {
                        customResolutionPanel.visibility = if (
                            resolutionValues.getOrNull(position) == "custom"
                        ) View.VISIBLE else View.GONE
                    }
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }

        profileNameInput = editText(R.string.hint_profile_name)

        profileSpinner = android.widget.Spinner(this).apply {
            background = boxBackground()
            setPadding(dp(12), dp(10), dp(28), dp(10))
            minimumHeight = dp(48)
            adapter = createProfileAdapter(listOf(getString(R.string.profile_empty)))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    val profileIndex = position - 1
                    if (profileIndex in profiles.indices)
                        applyProfile(profiles[profileIndex])
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }

        fun actionButton(label: String, onClick: () -> Unit, alt: Boolean = false) =
            Button(this).apply {
                text = label
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.button_text))
                setBackgroundColor(ContextCompat.getColor(
                    this@MainActivity,
                    if (alt) R.color.button_alt else R.color.button,
                ))
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setOnClickListener { onClick() }
            }

        fun primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.accent))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { onClick() }
        }

        val saveProfileButton = actionButton(getString(R.string.profile_save), { saveProfile() })
        val deleteProfileButton = actionButton(
            getString(R.string.profile_delete), { deleteProfile() }, alt = true,
        )
        val connectButton = primaryButton(getString(R.string.connect)) {
            collectForm()?.let { spec -> beginConnect(spec) }
        }
        val padButton = actionButton(getString(R.string.launch_pad), { launchPadOnSecondary() })
        val settingsButton = actionButton(getString(R.string.settings_title), {
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(this@MainActivity, SettingsActivity::class.java),
                REQ_SETTINGS,
            )
        }, alt = true)
        androidInputButton = actionButton(
            getString(R.string.android_input_off),
            { onAndroidInputButtonClicked() },
            alt = true,
        )

        val profileSelector = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = boxBackground(R.color.surface_alt, R.color.border_alt)
            setPadding(dp(16), dp(12), dp(16), dp(14))

            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.profile_heading)
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.label))
            })
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.profile_subtitle)
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                setPadding(0, dp(2), 0, dp(6))
            })
            addView(profileSpinner, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }

        formPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 8, 32, 8)
            addView(profileSelector)
            addView(profileNameInput)
            addView(hostInput)
            addView(portInput)
            addView(userInput)
            addView(passInput)
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.hint_resolution)
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.label))
                setPadding(0, dp(12), 0, 0)
            })
            addView(resolutionSpinner)
            addView(customResolutionPanel)
            addView(connectButton)
            addView(saveProfileButton)
            addView(deleteProfileButton)
            addView(padButton)
            addView(settingsButton)
            // Android 操作は実験的機能なので、詳細設定で出したときだけボタンを置く
            if (AppSettings.experimentalFeatures(this@MainActivity)) {
                addView(TextView(this@MainActivity).apply {
                    text = getString(R.string.android_input_heading)
                    textSize = 14f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.label))
                    setPadding(0, dp(12), 0, 0)
                })
                addView(androidInputButton)
                addView(TextView(this@MainActivity).apply {
                    text = getString(R.string.android_input_hint)
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                    setPadding(0, dp(4), 0, dp(8))
                })
            }
        }

        formScroll = ScrollView(this).apply { addView(formPanel) }

        surfaceView = SurfaceView(this).apply {
            visibility = View.GONE
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    pendingConnect?.invoke()
                    pendingConnect = null
                }
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                override fun surfaceDestroyed(holder: SurfaceHolder) {}
            })
            setOnTouchListener { v, e ->
                handleSurfaceTouch(v, e)
            }
        }

        logView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setPadding(48, 16, 48, 48)
            movementMethod = android.text.method.ScrollingMovementMethod()
        }

        val logScroll = ScrollView(this).apply { addView(logView) }
        this.logScroll = logScroll

        val guideImage = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.swivel_guide)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.app_bg))
        }
        val guideMessage = TextView(this).apply {
            text = getString(R.string.swivel_connected_hint)
            textSize = 18f
            gravity = android.view.Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_strong))
            setPadding(dp(20), dp(12), dp(20), dp(20))
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.app_bg))
        }
        swivelGuideOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.app_bg))
            isClickable = true
            setOnTouchListener { _, _ -> true }
            addView(guideImage, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            addView(guideMessage, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        cursorOverlay = CursorOverlayView(this)
        val frame = android.widget.FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
            addView(surfaceView, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(cursorOverlay, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(swivelGuideOverlay, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addOnLayoutChangeListener { _, left, top, right, bottom,
                                        oldLeft, oldTop, oldRight, oldBottom ->
                if (remoteSizeConfigured &&
                    (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
                ) {
                    updateRemoteContentBounds()
                }
            }
        }
        rdpFrame = frame

        root.addView(title)
        root.addView(statusView)
        root.addView(formScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(frame, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        logScroll.visibility = View.GONE
        root.addView(logScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }


    private fun loadProfiles() {
        profiles = ProfileStore.load(this)
        refreshSpinner()
    }

    private fun refreshSpinner() {
        val entries = if (profiles.isEmpty()) {
            listOf(getString(R.string.profile_empty))
        } else {
            listOf(getString(R.string.profile_choose)) + profiles.map { it.name }
        }
        profileSpinner.adapter = createProfileAdapter(entries)
    }

    private fun createProfileAdapter(entries: List<String>) =
        object : android.widget.ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            entries,
        ) {
            init {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }

            override fun getView(
                position: Int,
                convertView: View?,
                parent: android.view.ViewGroup,
            ): View {
                return (super.getView(position, convertView, parent) as TextView).apply {
                    textSize = 14f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_strong))
                    setPadding(dp(4), dp(8), dp(28), dp(8))
                }
            }

            override fun getDropDownView(
                position: Int,
                convertView: View?,
                parent: android.view.ViewGroup,
            ): View {
                return (super.getDropDownView(position, convertView, parent) as TextView).apply {
                    setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface))
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_strong))
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                }
            }
        }

    /** Shared boxed style for connection form controls. */
    private fun boxBackground(
        fill: Int = R.color.surface,
        stroke: Int = R.color.border,
    ) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(ContextCompat.getColor(this@MainActivity, fill))
        setStroke(dp(1), ContextCompat.getColor(this@MainActivity, stroke))
        cornerRadius = 0f
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    /** Collects and validates the connection form, including host:port and DOMAIN\user. */
    private fun collectForm(): ConnectionSpec? {
        val rawHost = hostInput.text.toString().trim()
        var host = rawHost
        var port = ProfileStore.normalizePort(
            portInput.text.toString().trim().toIntOrNull() ?: ProfileStore.DEFAULT_PORT
        )
        if (rawHost.startsWith("[")) {
            val close = rawHost.indexOf(']')
            if (close > 0 && close + 1 < rawHost.length && rawHost[close + 1] == ':') {
                host = rawHost.substring(0, close + 1)
                rawHost.substring(close + 2).toIntOrNull()?.let {
                    port = ProfileStore.normalizePort(it)
                }
            }
        } else {
            val colon = rawHost.indexOf(':')
            if (colon > 0 && colon == rawHost.lastIndexOf(':')) {
                rawHost.substring(colon + 1).toIntOrNull()?.let {
                    port = ProfileStore.normalizePort(it)
                    host = rawHost.substring(0, colon)
                }
            }
        }

        val rawUser = userInput.text.toString().trim()
        val slash = rawUser.indexOf('\\')
        val domain = if (slash >= 0) rawUser.substring(0, slash) else ""
        val user = if (slash >= 0) rawUser.substring(slash + 1) else rawUser
        val pass = passInput.text.toString()
        if (host.isEmpty() || user.isEmpty()) {
            appendLog(getString(R.string.error_host_user_required))
            return null
        }

        val selected = resolutionValues.getOrNull(resolutionSpinner.selectedItemPosition) ?: "auto"
        val resolution = if (selected == "custom") {
            val w = customWidthInput.text.toString().trim().toIntOrNull()
            val h = customHeightInput.text.toString().trim().toIntOrNull()
            if (w == null || h == null || w !in 320..4096 || h !in 240..4096) {
                appendLog(getString(R.string.error_invalid_resolution))
                return null
            }
            "${w}x${h}"
        } else {
            ProfileStore.normalizeResolution(selected)
        }
        return ConnectionSpec(host, port, domain, user, pass, resolution)
    }

    private fun setResolution(value: String) {
        val normalized = ProfileStore.normalizeResolution(value)
        val presetIndex = resolutionValues.indexOf(normalized)
        if (presetIndex >= 0) {
            resolutionSpinner.setSelection(presetIndex)
            return
        }
        val parts = normalized.split('x')
        if (parts.size == 2) {
            customWidthInput.setText(parts[0])
            customHeightInput.setText(parts[1])
            resolutionSpinner.setSelection(resolutionValues.indexOf("custom"))
        } else {
            resolutionSpinner.setSelection(0)
        }
    }

    private fun applyProfile(p: ProfileStore.Profile) {
        hostInput.setText(p.host)
        portInput.setText(p.port.toString())
        userInput.setText(if (p.domain.isEmpty()) p.user else "${p.domain}\\${p.user}")
        passInput.setText(p.password)
        profileNameInput.setText(p.name)
        setResolution(p.resolution)
    }

    private fun saveProfile() {
        val spec = collectForm() ?: return
        val name = profileNameInput.text.toString().trim().ifEmpty { spec.host }
        val p = ProfileStore.Profile(
            name = name,
            host = spec.host,
            port = spec.port,
            domain = spec.domain,
            user = spec.user,
            password = spec.pass,
            resolution = spec.resolution,
        )
        val idx = profiles.indexOfFirst { it.name == name }
        if (idx >= 0)
            profiles[idx] = p
        else
            profiles.add(p)
        ProfileStore.save(this, profiles)
        refreshSpinner()
        val pos = profiles.indexOfFirst { it.name == name }
        if (pos >= 0)
            profileSpinner.setSelection(pos + 1)
        appendLog(getString(R.string.log_profile_saved, name))
    }

    private fun deleteProfile() {
        val pos = profileSpinner.selectedItemPosition - 1
        if (pos !in profiles.indices)
            return
        val name = profiles[pos].name
        profiles.removeAt(pos)
        ProfileStore.save(this, profiles)
        refreshSpinner()
        appendLog(getString(R.string.log_profile_deleted, name))
    }

    private fun beginConnect(spec: ConnectionSpec, isReconnect: Boolean = false) {
        cancelReconnect()
        intentionalDisconnect = false
        if (!isReconnect) {
            sessionWasConnected = false
            pendingTrust = null
            certificateReview = null
            certificateDialog?.dismiss()
            certificateDialog = null
        }
        if (secondaryDisplay() == null && !AppSettings.swivelModeForceDisabled(this)) {
            pendingRdpConnection = spec
            statusView.text = getString(R.string.status_waiting_for_swivel)
            return
        }
        pendingRdpConnection = null
        startRdpConnection(spec)
    }

    private fun startRdpConnection(spec: ConnectionSpec) {
        // The remote desktop is always shown in landscape: rotate first, then
        // measure the frame and connect from onConfigurationChanged.
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        if (resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            pendingLandscapeSpec = spec
            return
        }
        pendingLandscapeSpec = null
        padLaunchedForSession = false
        setRdpImmersive(true)
        titleView.visibility = View.GONE
        statusView.visibility = View.GONE
        formScroll.visibility = View.GONE
        logScroll.visibility = View.GONE
        rdpFrame.visibility = View.VISIBLE
        surfaceView.visibility = View.VISIBLE

        surfaceView.post {
            if (spec.resolution == ProfileStore.DEFAULT_RESOLUTION) {
                val w = rdpFrame.width
                val h = rdpFrame.height
                if (w > 0 && h > 0) {
                    // The RDP desktop is always landscape, even if the view is
                    // measured before the orientation change settles.
                    remoteW = maxOf(w, h)
                    remoteH = minOf(w, h)
                }
            } else {
                val parts = spec.resolution.split('x')
                if (parts.size == 2) {
                    parts[0].toIntOrNull()?.let { remoteW = it }
                    parts[1].toIntOrNull()?.let { remoteH = it }
                }
            }
            remoteSizeConfigured = true
            cursorX = remoteW / 2
            cursorY = remoteH / 2
            updateRemoteContentBounds()
            appendLog(getString(R.string.log_connect_start, spec.host, spec.port, remoteW, remoteH))
            surfaceView.holder.setFixedSize(remoteW, remoteH)
            pendingConnect = { startSession(spec) }
            if (surfaceView.holder.surface?.isValid == true) {
                pendingConnect?.invoke()
                pendingConnect = null
            }
        }
    }

    /** Fits the remote surface into the available frame without changing its aspect ratio. */
    private fun updateRemoteContentBounds() {
        val frameWidth = rdpFrame.width
        val frameHeight = rdpFrame.height
        if (frameWidth <= 0 || frameHeight <= 0 || remoteW <= 0 || remoteH <= 0) return

        val scale = minOf(frameWidth.toFloat() / remoteW, frameHeight.toFloat() / remoteH)
        val contentWidth = (remoteW * scale).toInt().coerceAtLeast(1)
        val contentHeight = (remoteH * scale).toInt().coerceAtLeast(1)
        val params = android.widget.FrameLayout.LayoutParams(
            contentWidth,
            contentHeight,
            android.view.Gravity.CENTER,
        )
        surfaceView.layoutParams = params
        cursorOverlay.layoutParams = android.widget.FrameLayout.LayoutParams(
            contentWidth,
            contentHeight,
            android.view.Gravity.CENTER,
        )
        cursorOverlay.setRemoteSize(remoteW, remoteH)
    }

    private fun startSession(spec: ConnectionSpec) {
        val approved = pendingTrust?.takeIf {
            it.host == CertificateTrust.normalizeHost(spec.host) && it.port == spec.port
        }?.fingerprint
        val pin = approved ?: CertificateTrust.fingerprintFor(trustStore, spec.host, spec.port)
        val s = FreerdpSession(
            spec.host, spec.port, spec.user, spec.pass, spec.domain,
            remoteW, remoteH, surfaceView.holder.surface, filesDir.absolutePath,
            AppSettings.connectionQuality(this),
            AppSettings.qualityCustom(this),
            AppSettings.audioPlayback(this),
            AppSettings.audioQuality(this),
            AppSettings.rdpUdpEnabled(this),
            trustedFingerprint = pin,
        )
        s.listener = this
        s.cursorListener = cursorOverlay
        cursorOverlay.hide()
        lastConnectionSpec = spec
        sessionSpec = spec
        session = s
        Thread { s.connect() }.start()
    }


    private fun handleSurfaceTouch(v: View, e: MotionEvent): Boolean {
        if (!displayTouchEnabled) return true
        val s = session ?: return false
        if (!s.isConnected) return false
        if (v.width == 0 || v.height == 0) return false
        val x = (e.x / v.width * remoteW).toInt().coerceIn(0, remoteW - 1)
        val y = (e.y / v.height * remoteH).toInt().coerceIn(0, remoteH - 1)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                s.sendMouseMove(x, y)
                s.sendButton(1, true)
            }
            MotionEvent.ACTION_MOVE -> s.sendMouseMove(x, y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                s.sendMouseMove(x, y)
                s.sendButton(1, false)
            }
        }
        return true
    }


    private fun handleInputEvent(s: FreerdpSession, o: JSONObject) {
        when (o.optString("t")) {
            "unicode" -> s.sendUnicode(o.optInt("cp"))
            "key" -> applyKey(
                s,
                sc = o.optInt("sc"),
                down = o.optBoolean("down"),
                ext = o.optInt("e") == 1,
                ctrl = o.optInt("c") == 1,
                shift = o.optInt("s") == 1,
                alt = o.optInt("a") == 1,
                win = o.optInt("w") == 1,
            )
            "mouse" -> {
                cursorX = (cursorX + o.optInt("dx") * SENSITIVITY).coerceIn(0, remoteW - 1)
                cursorY = (cursorY + o.optInt("dy") * SENSITIVITY).coerceIn(0, remoteH - 1)
                s.sendMouseMove(cursorX, cursorY)
                cursorOverlay.setPos(cursorX.toFloat(), cursorY.toFloat())
            }
            "tap" -> {
                val btn = if (o.optString("btn") == "right") 2 else 1
                s.sendButton(btn, true)
                s.sendButton(btn, false)
            }
            "btn" -> {
                val btn = if (o.optString("btn") == "right") 2 else 1
                s.sendButton(btn, o.optBoolean("down"))
            }
            "tapmod" -> {
                val sc = o.optInt("sc")
                val ext = o.optInt("e") == 1
                s.sendKey(sc, true, ext)
                s.sendKey(sc, false, ext)
            }
            "disconnect" -> {
                appendLog(getString(R.string.log_disconnect_request))
                intentionalDisconnect = true
                cancelReconnect()
                runOnUiThread { session?.disconnect() }
            }
            "scroll" -> s.sendWheel(o.optInt("dx"), o.optInt("dy"))
        }
    }


    private fun applyKey(
        s: FreerdpSession, sc: Int, down: Boolean, ext: Boolean,
        ctrl: Boolean, shift: Boolean, alt: Boolean, win: Boolean,
    ) {
        val mods = buildList {
            if (ctrl) add(0x1D)
            if (shift) add(0x2A)
            if (alt) add(0x38)
            if (win) add(0x5B)
        }
        if (down) {
            mods.filterNot { it in activeMods }.forEach { s.sendKey(it, true, it == 0x5B) }
            activeMods = mods
            s.sendKey(sc, true, ext)
        } else {
            s.sendKey(sc, false, ext)
            if (activeMods.isNotEmpty()) {
                activeMods.forEach { s.sendKey(it, false, it == 0x5B) }
                activeMods = emptyList()
            }
        }
    }


    // ---- Experimental Android input (Shizuku) ----

    private fun isAndroidInputEvent(type: String): Boolean = when (type) {
        "key", "unicode", "mouse", "tap", "btn", "tapmod", "scroll" -> true
        else -> false
    }

    private fun onAndroidInputButtonClicked() {
        when (androidInjector.state()) {
            AndroidInputInjector.State.READY -> {
                if (androidInputArmed) {
                    disarmAndroidInput("button")
                } else if (session?.isConnected == true) {
                    // RDP と Android 操作は排他。パッドはどちらかにしかつながらないため、
                    // 接続中には切断してから有効にする（onDisconnected で有効化）
                    armAfterRdpDisconnect = true
                    intentionalDisconnect = true
                    cancelReconnect()
                    session?.disconnect()
                } else {
                    armAndroidInput()
                }
            }
            AndroidInputInjector.State.PERMISSION_NEEDED -> androidInjector.requestPermission()
            AndroidInputInjector.State.NOT_INSTALLED -> AlertDialog.Builder(this)
                .setMessage(R.string.android_input_shizuku_missing)
                .setPositiveButton(R.string.ok, null)
                .show()
            AndroidInputInjector.State.ERROR -> AlertDialog.Builder(this)
                .setMessage(getString(R.string.android_input_error, androidInjector.lastError ?: ""))
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }

    /** RDP 切断後に Android 操作を有効にするためのフラグ（onDisconnected で消費） */
    private var armAfterRdpDisconnect = false

    private fun armAndroidInput() {
        androidInjector.resetCursor()
        AppSettings.forceUsKeyboard = true
        PadInputService.pushConfig()
        androidInputArmed = true
        cursorOverlay.setSuppressed(true)
        appendLog(getString(R.string.log_android_input_armed))
        refreshAndroidInputButton()
        ensureAndroidCursorOverlay()
    }

    private fun refreshAndroidInputButton() {
        if (!::androidInputButton.isInitialized) return
        val armed = androidInputArmed
        androidInputButton.text = getString(
            if (armed) R.string.android_input_on else R.string.android_input_off
        )
        if (armed && androidInjector.usesOverlayCursor()) {
            androidCursorOverlay.show(
                androidInjector.cursorPositionX(),
                androidInjector.cursorPositionY(),
            )
        } else {
            androidCursorOverlay.hide()
        }
    }

    private fun ensureAndroidCursorOverlay() {
        if (androidCursorOverlay.canDraw()) {
            androidCursorOverlay.show(
                androidInjector.cursorPositionX(),
                androidInjector.cursorPositionY(),
            )
            return
        }
        if (cursorOverlayRequested) return
        cursorOverlayRequested = true
        androidCursorOverlay.requestPermissionAsync { granted ->
            cursorOverlayRequested = false
            if (granted) {
                if (androidInputArmed && androidInjector.usesOverlayCursor()) {
                    androidCursorOverlay.show(
                        androidInjector.cursorPositionX(),
                        androidInjector.cursorPositionY(),
                    )
                }
            } else {
                appendLog(getString(R.string.cursor_overlay_permission_needed))
                Toast.makeText(
                    this,
                    R.string.cursor_overlay_permission_needed,
                    Toast.LENGTH_LONG,
                ).show()
                androidCursorOverlay.openPermissionSettings()
            }
        }
    }

    private fun disarmAndroidInput(reason: String) {
        if (!androidInputArmed) return
        androidInputArmed = false
        androidInjector.releaseAll()
        AppSettings.forceUsKeyboard = false
        PadInputService.pushConfig()
        cursorOverlay.setSuppressed(false)
        refreshAndroidInputButton()
        // 期待せず OFF になったときに原因を追えるよう、理由を残す
        appendLog("${getString(R.string.log_android_input_disarmed)} ($reason)")
    }

    private fun handleAndroidInputEvent(o: JSONObject) {
        try {
            when (o.optString("t")) {
                "key" -> if (o.has("cp")) {
                    val typed = androidInjector.onPrintedKey(
                        o.optInt("cp"), o.optBoolean("down"),
                        o.optInt("c") == 1, o.optInt("a") == 1, o.optInt("w") == 1,
                    )
                    // 仮想キーボードに無い文字は、押すときに 1 回だけ直接入力する
                    if (!typed && o.optBoolean("down")) androidInjector.onUnicode(o.optInt("cp"))
                } else {
                    androidInjector.onKey(
                        o.optInt("sc"), o.optBoolean("down"), o.optInt("e") == 1,
                        o.optInt("c") == 1, o.optInt("s") == 1,
                        o.optInt("a") == 1, o.optInt("w") == 1,
                    )
                }
                "unicode" -> androidInjector.onUnicode(o.optInt("cp"))
                "mouse" -> androidInjector.onMouse(o.optInt("dx"), o.optInt("dy"))
                "tap" -> androidInjector.onTap(o.optString("btn"))
                "btn" -> androidInjector.onButton(o.optString("btn"), o.optBoolean("down"))
                "tapmod" -> androidInjector.onTapMod(o.optInt("sc"), o.optInt("e") == 1)
                "scroll" -> androidInjector.onScroll(o.optInt("dx"), o.optInt("dy"))
            }
        } catch (e: Exception) {
            val message = e.message ?: "injection failed"
            runOnUiThread { appendLog(getString(R.string.android_input_error, message)) }
        }
    }

    private fun launchPadOnSecondary() {
        val secondary = secondaryDisplay()
            ?: run {
                if (AppSettings.swivelModeForceDisabled(this)) return
                appendLog(getString(R.string.error_no_secondary))
                return
            }
        val pkg = AppSettings.inputPackage(this).ifEmpty { DEFAULT_INPUT_PACKAGE }
        val cls = AppSettings.inputActivity(this).ifEmpty { DEFAULT_INPUT_ACTIVITY }
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setClassName(pkg, cls)
        }
        val opts = android.app.ActivityOptions.makeBasic()
            .setLaunchDisplayId(secondary.displayId)
        startActivity(intent, opts.toBundle())
        padLaunchedForSession = true
        appendLog(getString(R.string.log_pad_launch, secondary.displayId))
    }

    private fun secondaryDisplay(): Display? = displayManager.displays.firstOrNull {
        it.displayId != Display.DEFAULT_DISPLAY && it.state == Display.STATE_ON
    }

    private fun handleDisplayTopologyChanged() {
        if (!::swivelGuideOverlay.isInitialized) return
        val secondary = secondaryDisplay()
        val pending = pendingRdpConnection
        if ((secondary != null || AppSettings.swivelModeForceDisabled(this)) &&
            pending != null && session == null
        ) {
            pendingRdpConnection = null
            startRdpConnection(pending)
            return
        }
        if (secondary != null && session?.isConnected == true &&
            !padLaunchedForSession && !padClientConnected)
            launchPadOnSecondary()

        val showGuide = secondary == null && session?.isConnected == true &&
            !AppSettings.swivelModeForceDisabled(this)
        swivelGuideOverlay.visibility = if (showGuide) View.VISIBLE else View.GONE
    }

    private fun appendLog(line: String) {
        // Follow the tail: keep the newest line visible unless the user has
        // scrolled up to read older lines (or the log is currently hidden).
        val followLog = !::logScroll.isInitialized ||
            logScroll.visibility != View.VISIBLE || isLogNearBottom()
        val time = DateFormat.getTimeFormat(this).format(Date())
        logView.append("[$time] $line\n")
        Log.d("WingRDP", line)
        if (followLog) scrollLogToBottom()
    }

    private fun isLogNearBottom(): Boolean {
        val content = logScroll.getChildAt(0) ?: return true
        val distanceToBottom = content.height - (logScroll.scrollY + logScroll.height)
        return distanceToBottom <= dp(48)
    }

    private fun scrollLogToBottom() {
        if (!::logScroll.isInitialized) return
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ---- Session extras: keep screen on / clipboard / auto reconnect ----

    private fun setKeepScreenOn(enabled: Boolean) {
        if (enabled && AppSettings.keepScreenOn(this)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun startClipboardSync() {
        clipboardSyncSuppressed = false
        clipboardManager.removePrimaryClipChangedListener(clipboardListener)
        clipboardManager.addPrimaryClipChangedListener(clipboardListener)
        pushLocalClipboard()
    }

    private fun stopClipboardSync() {
        clipboardManager.removePrimaryClipChangedListener(clipboardListener)
    }

    private fun pushLocalClipboard() {
        if (clipboardSyncSuppressed) return
        val s = session ?: return
        if (!s.isConnected) return
        val clip = clipboardManager.primaryClip ?: return
        if (clip.itemCount == 0) return
        if (!clip.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)) return
        val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
        if (text.isEmpty()) return
        s.setLocalClipboard(text)
    }

    private fun cancelReconnect() {
        reconnectRunnable?.let { mainHandler.removeCallbacks(it) }
        reconnectRunnable = null
    }

    private fun scheduleReconnect() {
        val spec = lastConnectionSpec ?: return
        if (!sessionWasConnected) return
        if (reconnectAttempt >= MAX_RECONNECT_ATTEMPTS) {
            appendLog(getString(R.string.log_reconnect_given_up, reconnectAttempt))
            reconnectAttempt = 0
            return
        }
        reconnectAttempt++
        val delayMs = reconnectDelayMs(reconnectAttempt)
        statusView.text = getString(R.string.status_reconnecting, reconnectAttempt)
        appendLog(getString(R.string.log_reconnect_wait, delayMs / 1000, reconnectAttempt))
        val runnable = Runnable {
            reconnectRunnable = null
            if (!intentionalDisconnect) beginConnect(spec, isReconnect = true)
        }
        reconnectRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun reconnectDelayMs(attempt: Int): Long {
        val seconds = 2L shl (attempt - 1).coerceIn(0, 4)
        return minOf(seconds, 30L) * 1000L
    }

    // ---- FreerdpSession.Listener ----

    override fun onConnected(certificateExceptionUsed: Boolean) = runOnUiThread {
        sessionWasConnected = true
        reconnectAttempt = 0
        setKeepScreenOn(true)
        startClipboardSync()
        disarmAndroidInput("rdp connected")
        appendLog(getString(R.string.log_connected))
        val approved = pendingTrust
        val spec = sessionSpec
        if (certificateExceptionUsed && approved != null && spec != null &&
            CertificateTrust.normalizeHost(spec.host) == approved.host &&
            spec.port == approved.port
        ) {
            if (CertificateTrust.record(
                    trustStore, approved.host, approved.port, approved.fingerprint,
                    approved.subject, approved.issuer,
                )
            ) {
                appendLog(
                    getString(
                        R.string.log_certificate_trusted,
                        CertificateRejection.formatEndpoint(approved.host, approved.port),
                    ),
                )
            } else {
                appendLog(getString(R.string.log_certificate_save_failed))
                Toast.makeText(this, R.string.certificate_save_failed, Toast.LENGTH_LONG).show()
            }
        }
        pendingTrust = null
        handleDisplayTopologyChanged()
    }

    override fun onDisconnected(reason: String) = runOnUiThread {
        val rejected = reason.startsWith("certificate rejected:")
        disarmAndroidInput("rdp disconnected: $reason")
        if (armAfterRdpDisconnect) {
            armAfterRdpDisconnect = false
            armAndroidInput()
        }
        stopClipboardSync()
        setKeepScreenOn(false)
        appendLog(getString(R.string.log_disconnected, reason))
        pendingRdpConnection = null
        pendingLandscapeSpec = null
        padLaunchedForSession = false
        // As before, clear the connected flags at session end so the next
        // session can auto-launch the pad on the secondary display again.
        binderPadConnected = false
        tcpPadConnected = false
        remoteSizeConfigured = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        setRdpImmersive(false)
        surfaceView.visibility = View.GONE
        rdpFrame.visibility = View.GONE
        titleView.visibility = View.VISIBLE
        statusView.visibility = View.VISIBLE
        formScroll.visibility = View.VISIBLE
        logScroll.visibility = View.GONE
        session = null
        sessionSpec = null
        pendingTrust = null
        statusView.text = if (rejected) {
            getString(R.string.status_certificate_rejected)
        } else {
            getString(R.string.status_server_waiting, InputServer.PORT)
        }
        handleDisplayTopologyChanged()
        if (rejected) sessionWasConnected = false
        if (!intentionalDisconnect && !rejected) {
            scheduleReconnect()
        } else if (intentionalDisconnect) {
            sessionWasConnected = false
        }
        if (rejected && !intentionalDisconnect) {
            showCertificateReviewIfReady()
        } else if (rejected) {
            certificateReview = null
        }
    }

    override fun onCertificateRejected(rejection: CertificateRejection) = runOnUiThread {
        certificateReview = rejection
    }

    /** Shows the review only after the rejected session has been torn down. */
    private fun showCertificateReviewIfReady() {
        val review = certificateReview ?: return
        if (session != null || isFinishing || isDestroyed) return
        certificateDialog?.dismiss()
        certificateDialog = null
        val previous = CertificateTrust.snapshot(trustStore).entryFor(review.host, review.port)
        val changed = review.changedFrom(previous?.fingerprint)
        val reasons = certificateReasonLabels(review)
        val offered = review.normalizedFingerprint.ifEmpty {
            getString(R.string.certificate_unknown)
        }
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val unknown = getString(R.string.certificate_unknown)
        val input = if (review.canTrust) EditText(this).apply {
            hint = getString(R.string.certificate_confirm_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setSingleLine(false)
            // Intentionally empty: the displayed fingerprint is never filled in.
        } else {
            null
        }
        val matchStatus = if (review.canTrust) TextView(this).apply {
            textSize = 12f
            setPadding(0, dp(2), 0, 0)
        } else {
            null
        }
        // Manual trust is never conflated with independent verification. The
        // state is local to this dialog instance, so it resets on every open.
        val manualTrust = CertificateManualTrust(review)
        var positiveButton: Button? = null
        val vpnAck = if (review.canTrust) CheckBox(this).apply {
            text = getString(R.string.certificate_vpn_ack)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setPadding(0, dp(10), 0, 0)
            isChecked = false
        } else {
            null
        }
        fun renderMatch() {
            val value = input?.text?.toString().orEmpty()
            val match = manualTrust.matchFor(value)
            positiveButton?.isEnabled = match != CertificateManualTrust.Match.NONE
            matchStatus?.text = when {
                value.isBlank() -> ""
                match == CertificateManualTrust.Match.MANUAL ->
                    getString(R.string.certificate_confirm_matches_manual)
                match == CertificateManualTrust.Match.INDEPENDENT ->
                    getString(R.string.certificate_confirm_matches)
                else -> getString(R.string.certificate_confirm_mismatch)
            }
            matchStatus?.setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (match == CertificateManualTrust.Match.NONE) R.color.error
                    else R.color.success,
                ),
            )
        }
        val copyAction = if (review.canTrust) Button(this).apply {
            text = getString(R.string.certificate_copy_fingerprint)
            textSize = 13f
            isEnabled = false
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener {
                val fingerprint = manualTrust.copyFingerprint() ?: return@setOnClickListener
                clipboardManager.setPrimaryClip(ClipData.newPlainText("SHA-256", fingerprint))
                positiveButton?.text = getString(
                    if (manualTrust.copiedFromDialog) R.string.certificate_accept_manual
                    else R.string.certificate_accept,
                )
                Toast.makeText(this@MainActivity, R.string.certificate_copied, Toast.LENGTH_SHORT)
                    .show()
                renderMatch()
            }
        } else {
            null
        }
        vpnAck?.setOnCheckedChangeListener { _, checked ->
            manualTrust.setAcknowledged(checked)
            copyAction?.isEnabled = checked
        }

        val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun detailColumn(label: String, value: String): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(certificateText(label, sizeSp = 12f, colorRes = R.color.text_hint))
                addView(certificateText(value, sizeSp = 13f))
            }
        fun detailPair(
            leftLabel: String,
            leftValue: String,
            rightLabel: String,
            rightValue: String,
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, 0)
            }
            row.addView(
                detailColumn(leftLabel, leftValue),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            row.addView(
                detailColumn(rightLabel, rightValue),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                },
            )
            details.addView(row)
        }
        val subject = review.subject.ifEmpty { unknown }
        val issuer = review.issuer.ifEmpty { unknown }
        val notBefore = review.notBefore.ifEmpty { unknown }
        val notAfter = review.notAfter.ifEmpty { unknown }
        if (landscape) {
            detailPair(
                getString(R.string.certificate_subject_label), subject,
                getString(R.string.certificate_issuer_label), issuer,
            )
            detailPair(
                getString(R.string.certificate_valid_from_label), notBefore,
                getString(R.string.certificate_valid_until_label), notAfter,
            )
        } else {
            details.addView(detailColumn(getString(R.string.certificate_subject_label), subject))
            details.addView(detailColumn(getString(R.string.certificate_issuer_label), issuer))
            details.addView(detailColumn(getString(R.string.certificate_valid_from_label), notBefore))
            details.addView(detailColumn(getString(R.string.certificate_valid_until_label), notAfter))
        }
        if (reasons.isNotEmpty()) {
            details.addView(
                certificateText(
                    getString(R.string.certificate_reasons_label),
                    top = 8, sizeSp = 12f, colorRes = R.color.text_hint,
                ),
            )
            reasons.forEach {
                details.addView(certificateText("• $it", sizeSp = 13f))
            }
        }
        if (changed) {
            details.addView(
                certificateText(
                    getString(R.string.certificate_previous_label),
                    top = 8, sizeSp = 12f, colorRes = R.color.text_hint,
                ),
            )
            details.addView(
                certificateText(
                    previous?.fingerprint ?: unknown,
                    selectable = true, monospace = true, sizeSp = 13f,
                ),
            )
        } else if (previous != null) {
            details.addView(certificateText(getString(R.string.certificate_matches_saved), top = 8, sizeSp = 13f))
        }

        var detailsExpanded = CertificateDialogBounds.detailsExpandedByDefault(
            review.canTrust, landscape, changed,
        )
        val detailsToggle = TextView(this).apply {
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.accent))
            setPadding(0, dp(12), 0, 0)
            isClickable = true
            text = getString(
                if (detailsExpanded) R.string.certificate_details_hide
                else R.string.certificate_details_show,
            )
            setOnClickListener {
                detailsExpanded = !detailsExpanded
                details.visibility = if (detailsExpanded) View.VISIBLE else View.GONE
                text = getString(
                    if (detailsExpanded) R.string.certificate_details_hide
                    else R.string.certificate_details_show,
                )
            }
        }
        details.visibility = if (detailsExpanded) View.VISIBLE else View.GONE

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
            addView(
                certificateText(
                    getString(R.string.certificate_endpoint, review.endpoint()),
                    sizeSp = 15f, colorRes = R.color.text_strong,
                ),
            )
            addView(certificateText(getString(R.string.certificate_fingerprint_label), top = 8, sizeSp = 12f, colorRes = R.color.text_hint))
            addView(certificateText(offered, selectable = true, monospace = true, sizeSp = 13f))
            if (review.hostnameMismatch) {
                addView(
                    certificateText(
                        getString(R.string.certificate_name_mismatch_hint),
                        top = 8, sizeSp = 13f, colorRes = R.color.error,
                    ),
                )
            }
            if (vpnAck != null && copyAction != null) {
                addView(vpnAck)
                addView(
                    certificateText(
                        getString(R.string.certificate_vpn_warning),
                        top = 4, sizeSp = 12f, colorRes = R.color.text_muted,
                    ),
                )
                addView(copyAction)
            }
            if (input != null && matchStatus != null) {
                addView(certificateText(getString(R.string.certificate_confirm_label), top = 12, sizeSp = 13f))
                addView(input)
                addView(matchStatus)
            }
            addView(detailsToggle)
            addView(details)
            addView(
                certificateText(
                    if (review.canTrust) getString(R.string.certificate_verify_hint)
                    else getString(R.string.certificate_cannot_trust),
                    top = 10, sizeSp = 12f, colorRes = R.color.text_muted,
                ),
            )
        }
        val scroll = BoundedScrollView(this).apply {
            addView(content)
            clipToPadding = false
            setPadding(0, dp(2), 0, dp(2))
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(
                if (changed) R.string.certificate_change_title
                else R.string.certificate_review_title,
            )
            .setView(scroll)
            .setNegativeButton(if (review.canTrust) R.string.cancel else R.string.close) { _, _ ->
                clearCertificateReview(review)
            }
            .setOnCancelListener { clearCertificateReview(review) }
        if (input != null && matchStatus != null) {
            builder.setPositiveButton(R.string.certificate_accept) { _, _ ->
                approveCertificate(review, input.text.toString())
            }
        }
        val dialog = builder.create()
        certificateDialog = dialog
        dialog.setOnDismissListener {
            if (certificateDialog === dialog) certificateDialog = null
        }
        dialog.show()
        fitCertificateDialog(dialog, scroll, input)
        if (input != null && matchStatus != null) {
            positiveButton = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            positiveButton?.isEnabled = false
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(
                    text: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) = Unit

                override fun onTextChanged(
                    text: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) = Unit

                override fun afterTextChanged(text: Editable?) {
                    renderMatch()
                }
            })
        }
    }

    private fun certificateReasonLabels(review: CertificateRejection): List<String> {
        val labels = mutableListOf<String>()
        if (review.unverifiedChain) labels += getString(R.string.certificate_reason_unverified)
        // A hostname mismatch is explained once, above the fingerprint field.
        if (review.expired) labels += getString(R.string.certificate_reason_expired)
        if (review.notYetValid) labels += getString(R.string.certificate_reason_not_yet_valid)
        if (review.timeInvalid) labels += getString(R.string.certificate_reason_time_unknown)
        if (review.unparsed) labels += getString(R.string.certificate_reason_unparsed)
        if (review.pinMismatch) labels += getString(R.string.certificate_reason_pin)
        if (review.endpointMismatch) labels += getString(R.string.certificate_reason_endpoint)
        if (review.redirected) labels += getString(R.string.certificate_reason_redirect)
        if (review.gateway) labels += getString(R.string.certificate_reason_gateway)
        if (review.legacy) labels += getString(R.string.certificate_reason_legacy)
        if (labels.isEmpty() && !review.hostnameMismatch)
            labels += getString(R.string.certificate_reason_unverified)
        return labels
    }

    private fun approveCertificate(review: CertificateRejection, enteredFingerprint: String) {
        // The button is disabled until these match; check again before acting.
        if (!review.canTrust || !review.confirmsFingerprint(enteredFingerprint)) return
        val spec = lastConnectionSpec
        if (spec == null ||
            CertificateTrust.normalizeHost(spec.host) != CertificateTrust.normalizeHost(review.host) ||
            spec.port != review.port
        ) {
            clearCertificateReview(review)
            appendLog(getString(R.string.log_certificate_endpoint_changed))
            return
        }
        pendingTrust = PendingTrust(
            CertificateTrust.normalizeHost(review.host),
            review.port,
            review.normalizedFingerprint,
            review.subject,
            review.issuer,
        )
        clearCertificateReview(review)
        beginConnect(spec, isReconnect = true)
    }

    private fun clearCertificateReview(review: CertificateRejection) {
        if (certificateReview === review) certificateReview = null
        certificateDialog?.dismiss()
        certificateDialog = null
    }

    private fun certificateText(
        value: String,
        selectable: Boolean = false,
        top: Int = 0,
        colorRes: Int = R.color.text_primary,
        sizeSp: Float = 14f,
        monospace: Boolean = false,
    ): TextView = TextView(this).apply {
        text = value
        textSize = sizeSp
        setTextColor(ContextCompat.getColor(this@MainActivity, colorRes))
        setPadding(0, dp(top), 0, 0)
        if (monospace) typeface = Typeface.MONOSPACE
        if (selectable) setTextIsSelectable(true)
    }

    /**
     * Keeps the dialog and its scrolling content inside the currently visible
     * window. The frame shrinks when the IME opens, so the button panel stays
     * reachable while the certificate details and fingerprint field scroll.
     */
    private fun fitCertificateDialog(
        dialog: AlertDialog,
        scroll: BoundedScrollView,
        input: EditText?,
    ) {
        val window = dialog.window ?: return
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED,
        )
        val decor = window.decorView
        fun updateBounds() {
            if (!dialog.isShowing) return
            val frame = Rect()
            decor.getWindowVisibleDisplayFrame(frame)
            if (frame.width() <= 0 || frame.height() <= 0) return
            val density = resources.displayMetrics.density
            val size = CertificateDialogBounds.dialog(frame.width(), frame.height(), density)
            val attributes = window.attributes
            if (attributes.width != size.width || attributes.height != size.height)
                window.setLayout(size.width, size.height)
            val maxScroll = CertificateDialogBounds.scroll(frame.height(), density)
            if (scroll.maxHeight != maxScroll) {
                scroll.maxHeight = maxScroll
                scroll.requestLayout()
                val focused = input?.takeIf { it.hasFocus() }
                if (focused != null) focused.post {
                    scroll.requestChildRectangleOnScreen(
                        focused,
                        Rect(0, 0, focused.width, focused.height),
                        false,
                    )
                }
            }
        }
        decor.viewTreeObserver.addOnGlobalLayoutListener { updateBounds() }
        decor.post { updateBounds() }
    }

    /** ScrollView whose measured height can be capped while the window resizes. */
    private class BoundedScrollView(context: Context) : ScrollView(context) {
        var maxHeight: Int = Int.MAX_VALUE

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val bounded = if (maxHeight == Int.MAX_VALUE) {
                heightMeasureSpec
            } else {
                android.view.View.MeasureSpec.makeMeasureSpec(
                    maxHeight,
                    android.view.View.MeasureSpec.AT_MOST,
                )
            }
            super.onMeasure(widthMeasureSpec, bounded)
        }
    }

    override fun onRemoteClipboard(text: String) = runOnUiThread {
        if (text.isEmpty()) return@runOnUiThread
        clipboardSyncSuppressed = true
        clipboardManager.setPrimaryClip(ClipData.newPlainText("WingRDP", text))
        mainHandler.postDelayed({ clipboardSyncSuppressed = false }, 300)
        appendLog(getString(R.string.log_clipboard_received))
    }

    // ---- InputServer.Listener ----

    override fun onListening() = runOnUiThread {
        statusView.text = getString(R.string.status_server_waiting, InputServer.PORT)
    }

    override fun onClientConnected(trusted: Boolean) = runOnUiThread {
        tcpPadConnected = true
        appendLog(getString(R.string.log_pad_tcp_connected))
        if (trusted) appendLog(getString(R.string.log_android_input_trusted))
    }

    override fun onClientDisconnected(trusted: Boolean) = runOnUiThread {
        tcpPadConnected = false
        appendLog(getString(R.string.log_pad_tcp_disconnected))
        if (trusted) disarmAndroidInput("pad tcp disconnected")
    }

    override fun onEvent(json: String, trusted: Boolean) {
        try {
            val event = JSONObject(json)
            val type = event.optString("t")
            when (type) {
                "hello" -> displayTouchEnabled = event.optBoolean("displayTouch", true)
                "display_touch" -> {
                    displayTouchEnabled = event.optBoolean("enabled", true)
                    runOnUiThread {
                        val state = getString(
                            if (displayTouchEnabled) R.string.touch_on else R.string.touch_off
                        )
                        appendLog(getString(R.string.log_display_touch, state))
                    }
                }
                else -> {
                    if (trusted && androidInputArmed &&
                        isAndroidInputEvent(type)
                    ) {
                        handleAndroidInputEvent(event)
                        return
                    }
                    val s = session
                    if (s != null && s.isConnected) {
                        handleInputEvent(s, event)
                    } else {
                        runOnUiThread { appendLog(formatEvent(json)) }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("WingRDP", "event parse: ${e.message}")
        }
    }

    override fun onError(message: String) = runOnUiThread {
        statusView.text = getString(R.string.status_server_error, message)
        statusView.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.error))
    }

    /** Inscribed character carried in an event's `cp`, or null if absent/blank. */
    private fun printedChar(cp: Int): String? {
        if (cp < 32) return null
        return runCatching { String(Character.toChars(cp)) }
            .getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun formatEvent(json: String): String {
        return try {
            val o = JSONObject(json)
            when (o.optString("t")) {
                "hello" -> "hello (app=${o.optString("app")} v=${o.optInt("v")})"
                "key" -> {
                    val mods = buildString {
                        if (o.optInt("c") == 1) append("Ctrl+")
                        if (o.optInt("s") == 1) append("Shift+")
                        if (o.optInt("a") == 1) append("Alt+")
                        if (o.optInt("w") == 1) append("Win+")
                    }
                    val sc = o.optInt("sc")
                    // Prefer the inscribed character carried in `cp` (it knows
                    // the JIS/US layout and shift state); fall back to the
                    // scancode name table for named keys without `cp`.
                    val label = printedChar(o.optInt("cp"))
                        ?: ScancodeNames.name(sc, o.optInt("e") == 1)
                    "KEY $mods${label?.let { "$it " } ?: ""}sc=${"0x%02X".format(sc)} " +
                        if (o.optBoolean("down")) "DOWN" else "UP"
                }
                "tapmod" -> {
                    val sc = o.optInt("sc")
                    val label = ScancodeNames.name(sc, o.optInt("e") == 1)
                    "TAPMOD ${label?.let { "$it " } ?: ""}sc=${"0x%02X".format(sc)}"
                }
                "unicode" -> {
                    val cp = o.optInt("cp")
                    val ch = printedChar(cp)
                    if (ch != null) "UNICODE '$ch' (U+${"%04X".format(cp)})" else "UNICODE cp=$cp"
                }
                "mouse" -> "MOUSE dx=${o.optInt("dx")} dy=${o.optInt("dy")}"
                "tap" -> "TAP ${o.optString("btn")}"
                "btn" -> "BTN ${o.optString("btn")} ${if (o.optBoolean("down")) "DOWN" else "UP"}"
                "scroll" -> "SCROLL dx=${o.optInt("dx")} dy=${o.optInt("dy")}"
                else -> json
            }
        } catch (_: Exception) {
            json
        }
    }

    companion object {

        private const val SENSITIVITY = 2
        private const val MAX_RECONNECT_ATTEMPTS = 10
        private const val TAG = "WingRDP"
        private const val REQ_SETTINGS = 1001
        private const val DEFAULT_INPUT_PACKAGE = "com.wingrdp.pad"
        private const val DEFAULT_INPUT_ACTIVITY = "com.wingrdp.pad.MainActivity"
    }
}
