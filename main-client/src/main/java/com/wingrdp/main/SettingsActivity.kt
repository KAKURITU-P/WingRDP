package com.wingrdp.main

import androidx.core.content.ContextCompat

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.format.DateFormat
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Filter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import java.util.Date

/** Display-side settings: UI language, keyboard layout and auto-launched input app. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var languageSpinner: Spinner
    private lateinit var layoutSpinner: Spinner
    private lateinit var themeSpinner: Spinner
    private lateinit var qualitySpinner: Spinner
    private lateinit var qualityCustomButton: Button
    private var pendingCustomQuality = 0
    private lateinit var audioSpinner: Spinner
    private lateinit var audioQualitySpinner: Spinner
    private lateinit var cursorSpeedSeekBar: SeekBar
    private lateinit var cursorSpeedLabel: TextView
    private lateinit var scrollSpeedSeekBar: SeekBar
    private lateinit var scrollSpeedLabel: TextView
    private lateinit var naturalScrollSwitch: SwitchCompat
    private lateinit var scrollInertiaSwitch: SwitchCompat
    private lateinit var keepScreenOnSwitch: SwitchCompat
    private lateinit var rdpUdpSwitch: SwitchCompat
    private lateinit var inputAppSpinner: Spinner
    private lateinit var apps: List<AppSettings.InputApp>
    private val addedApps = mutableListOf<AppSettings.InputApp>()
    private var pendingBackupJson: String? = null
    private lateinit var experimentalSwitch: SwitchCompat
    private lateinit var swivelModeSwitch: SwitchCompat
    private lateinit var trustContainer: LinearLayout
    private lateinit var trustStore: CertificateTrust.Store

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val json = pendingBackupJson ?: return@registerForActivityResult
            pendingBackupJson = null
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, R.string.backup_exported, Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.backup_error, e.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val text = contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: throw IllegalArgumentException("empty file")
                val result = BackupManager.importJson(this, text)
                syncSpinnersFromSettings()
                setResult(RESULT_OK)
                val message = getString(R.string.backup_imported, result.profileCount) +
                    if (result.hadPasswords) "" else "\n\n" + getString(R.string.backup_password_hint)
                AlertDialog.Builder(this)
                    .setTitle(R.string.backup_import_title)
                    .setMessage(message)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.backup_error, e.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.apply(this)
        super.onCreate(savedInstanceState)
        trustStore = CertificateTrustStore.from(this)

        val languageValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.LANGUAGE_JAPANESE,
            AppSettings.LANGUAGE_ENGLISH,
        )
        val layoutValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.LAYOUT_JIS,
            AppSettings.LAYOUT_US,
        )
        val themeValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.THEME_DARK,
            AppSettings.THEME_LIGHT,
        )
        apps = installedApps()
        addedApps.addAll(AppSettings.inputApps(this))
        // Old backups stored only the selected package. Keep that choice visible
        // as a registered app so it can still be selected or removed.
        val currentPackage = AppSettings.inputPackage(this)
        if (currentPackage.isNotEmpty() && addedApps.none { it.packageName == currentPackage }) {
            val found = apps.firstOrNull { it.packageName == currentPackage }
            addedApps.add(
                found?.let {
                    AppSettings.InputApp(it.label, it.packageName, it.activityName)
                } ?: AppSettings.InputApp(
                    currentPackage,
                    currentPackage,
                    AppSettings.inputActivity(this),
                ),
            )
            AppSettings.setInputApps(this, addedApps)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.app_bg))
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_title)
            textSize = 20f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
            setPadding(0, 0, 0, dp(12))
        })

        languageSpinner = spinner(
            listOf(
                getString(R.string.settings_follow_system),
                getString(R.string.settings_language_ja),
                getString(R.string.settings_language_en),
            ),
            languageValues.indexOf(AppSettings.uiLanguage(this)).coerceAtLeast(0),
        )
        root.addView(field(getString(R.string.settings_ui_language), languageSpinner))

        layoutSpinner = spinner(
            listOf(
                getString(R.string.settings_follow_system),
                getString(R.string.settings_layout_jis),
                getString(R.string.settings_layout_us),
            ),
            layoutValues.indexOf(AppSettings.keyboardLayout(this)).coerceAtLeast(0),
        )
        root.addView(field(getString(R.string.settings_keyboard_layout), layoutSpinner))

        themeSpinner = spinner(
            listOf(
                getString(R.string.settings_theme_follow),
                getString(R.string.settings_theme_dark),
                getString(R.string.settings_theme_light),
            ),
            themeValues.indexOf(AppSettings.theme(this)).coerceAtLeast(0),
        )
        root.addView(field(getString(R.string.settings_theme), themeSpinner))

        qualitySpinner = spinner(
            listOf(
                getString(R.string.settings_quality_auto),
                getString(R.string.settings_quality_balanced),
                getString(R.string.settings_quality_low),
                getString(R.string.settings_quality_custom),
            ),
            AppSettings.connectionQuality(this).coerceIn(0, 3),
        )
        root.addView(field(getString(R.string.settings_connection_quality), qualitySpinner))

        pendingCustomQuality = AppSettings.qualityCustom(this)
        qualityCustomButton = actionButton(getString(R.string.settings_quality_custom_button), {
            showCustomQualityDialog()
        })
        root.addView(qualityCustomButton)
        qualitySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                updateCustomQualityVisibility()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        updateCustomQualityVisibility()

        rdpUdpSwitch = SwitchCompat(this).apply {
            text = getString(R.string.settings_rdp_udp)
            isChecked = AppSettings.rdpUdpEnabled(this@SettingsActivity)
        }
        root.addView(rdpUdpSwitch)
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_rdp_udp_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setPadding(dp(4), dp(4), dp(4), dp(12))
        })

        audioSpinner = spinner(
            listOf(
                getString(R.string.settings_audio_on),
                getString(R.string.settings_audio_off),
            ),
            if (AppSettings.audioPlayback(this)) 0 else 1,
        )
        root.addView(field(getString(R.string.settings_audio_playback), audioSpinner))

        audioQualitySpinner = spinner(
            listOf(
                getString(R.string.settings_audio_quality_standard),
                getString(R.string.settings_audio_quality_low),
            ),
            AppSettings.audioQuality(this),
        )
        root.addView(field(getString(R.string.settings_audio_quality), audioQualitySpinner))
        audioQualitySpinner.isEnabled = audioSpinner.selectedItemPosition == 0
        audioSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                audioQualitySpinner.isEnabled = position == 0
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        cursorSpeedLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
        }
        cursorSpeedSeekBar = SeekBar(this).apply {
            max = 25
            progress = ((AppSettings.cursorSpeed(this@SettingsActivity) - 0.5f) * 10f).toInt()
                .coerceIn(0, 25)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val speed = 0.5f + progress * 0.1f
                    cursorSpeedLabel.text = String.format("%.1f", speed)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        cursorSpeedLabel.text = String.format("%.1f", AppSettings.cursorSpeed(this))
        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
            addView(cursorSpeedLabel, LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(cursorSpeedSeekBar, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(field(getString(R.string.settings_cursor_speed), speedRow))

        scrollSpeedLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
        }
        scrollSpeedSeekBar = SeekBar(this).apply {
            max = 25
            progress = ((AppSettings.scrollSpeed(this@SettingsActivity) - 0.5f) * 10f).toInt()
                .coerceIn(0, 25)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val speed = 0.5f + progress * 0.1f
                    scrollSpeedLabel.text = String.format("%.1f", speed)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        scrollSpeedLabel.text = String.format("%.1f", AppSettings.scrollSpeed(this))
        val scrollRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
            addView(scrollSpeedLabel, LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(scrollSpeedSeekBar, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(field(getString(R.string.settings_scroll_speed), scrollRow))

        naturalScrollSwitch = SwitchCompat(this).apply {
            text = getString(R.string.settings_natural_scroll)
            isChecked = AppSettings.naturalScroll(this@SettingsActivity)
        }
        root.addView(naturalScrollSwitch)

        scrollInertiaSwitch = SwitchCompat(this).apply {
            text = getString(R.string.settings_scroll_inertia)
            isChecked = AppSettings.scrollInertia(this@SettingsActivity)
        }
        root.addView(scrollInertiaSwitch)

        keepScreenOnSwitch = SwitchCompat(this).apply {
            text = getString(R.string.settings_keep_screen_on)
            isChecked = AppSettings.keepScreenOn(this@SettingsActivity)
        }
        root.addView(keepScreenOnSwitch)
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_keep_screen_on_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setPadding(dp(4), dp(4), dp(4), dp(12))
        })

        inputAppSpinner = spinner(inputAppLabels(), 0)
        refreshInputApps(AppSettings.inputPackage(this))
        root.addView(field(getString(R.string.settings_input_app), inputAppSpinner))

        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
            addView(actionButton(getString(R.string.settings_input_add), { showAddAppDialog() }),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(actionButton(
                getString(R.string.settings_input_remove), { showRemoveAppDialog() }, alt = true,
            ),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(8), 0, 0, 0)
                })
        })

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_input_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setPadding(dp(4), dp(12), dp(4), dp(24))
        })

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_backup)
            textSize = 16f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.label))
            setPadding(0, dp(16), 0, 0)
        })
        root.addView(actionButton(getString(R.string.backup_export), { confirmExportBackup() }))
        root.addView(actionButton(
            getString(R.string.backup_import), {
                importBackupLauncher.launch(arrayOf("application/json", "*/*"))
            }, alt = true,
        ))

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_certificates)
            textSize = 16f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.label))
            setPadding(0, dp(16), 0, 0)
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_certificates_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setPadding(dp(4), dp(4), dp(4), dp(8))
        })
        trustContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(trustContainer)
        renderCertificateTrust()

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_app_info)
            textSize = 16f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.label))
            setPadding(0, dp(16), 0, 0)
        })
        val updateButton = actionButton(getString(R.string.check_updates), {})
        updateButton.setOnClickListener {
            AppInfoDialogs.checkForUpdates(this@SettingsActivity, updateButton)
        }
        root.addView(updateButton)
        root.addView(actionButton(
            getString(R.string.third_party_licenses), {
                AppInfoDialogs.showThirdPartyLicenses(this@SettingsActivity)
            }, alt = true,
        ))

        experimentalSwitch = SwitchCompat(this).apply {
            text = getString(R.string.settings_experimental)
            isChecked = AppSettings.experimentalFeatures(this@SettingsActivity)
        }
        root.addView(experimentalSwitch)
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_experimental_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setPadding(dp(4), dp(4), dp(4), dp(16))
        })

        swivelModeSwitch = SwitchCompat(this).apply {
            text = getString(R.string.settings_swivel_mode_disable)
            isChecked = AppSettings.swivelModeForceDisabled(this@SettingsActivity)
        }
        root.addView(swivelModeSwitch)
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_swivel_mode_disable_hint)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setPadding(dp(4), dp(4), dp(4), dp(16))
        })

        root.addView(primaryButton(getString(R.string.settings_save)) {
            AppSettings.setUiLanguage(
                this@SettingsActivity,
                languageValues[languageSpinner.selectedItemPosition],
            )
            AppSettings.setKeyboardLayout(
                this@SettingsActivity,
                layoutValues[layoutSpinner.selectedItemPosition],
            )
            AppSettings.setTheme(
                this@SettingsActivity,
                themeValues[themeSpinner.selectedItemPosition],
            )
            AppSettings.setCursorSpeed(
                this@SettingsActivity,
                0.5f + cursorSpeedSeekBar.progress * 0.1f,
            )
            AppSettings.setScrollSpeed(
                this@SettingsActivity,
                0.5f + scrollSpeedSeekBar.progress * 0.1f,
            )
            AppSettings.setNaturalScroll(
                this@SettingsActivity,
                naturalScrollSwitch.isChecked,
            )
            AppSettings.setScrollInertia(
                this@SettingsActivity,
                scrollInertiaSwitch.isChecked,
            )
            AppSettings.setKeepScreenOn(
                this@SettingsActivity,
                keepScreenOnSwitch.isChecked,
            )
            AppSettings.setRdpUdpEnabled(this@SettingsActivity, rdpUdpSwitch.isChecked)
            AppSettings.setConnectionQuality(
                this@SettingsActivity,
                qualitySpinner.selectedItemPosition,
            )
            AppSettings.setQualityCustom(
                this@SettingsActivity,
                pendingCustomQuality,
            )
            AppSettings.setAudioPlayback(
                this@SettingsActivity,
                audioSpinner.selectedItemPosition == 0,
            )
            AppSettings.setAudioQuality(
                this@SettingsActivity,
                audioQualitySpinner.selectedItemPosition,
            )
            val pos = inputAppSpinner.selectedItemPosition
            if (pos == 0) {
                AppSettings.setInputPackage(this@SettingsActivity, "")
                AppSettings.setInputActivity(this@SettingsActivity, "")
            } else {
                val app = addedApps[pos - 1]
                AppSettings.setInputPackage(this@SettingsActivity, app.packageName)
                AppSettings.setInputActivity(this@SettingsActivity, app.activityName)
            }
            AppSettings.setInputApps(this@SettingsActivity, addedApps)
            AppSettings.setExperimentalFeatures(this@SettingsActivity, experimentalSwitch.isChecked)
            AppSettings.setSwivelModeForceDisabled(this@SettingsActivity, swivelModeSwitch.isChecked)
            Toast.makeText(applicationContext, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
        })
        root.addView(actionButton(getString(R.string.settings_discard), {
            setResult(RESULT_CANCELED)
            finish()
        }))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.app_bg))
            isFillViewport = true
            addView(root, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ))
        })
    }

    private fun confirmExportBackup() {
        AlertDialog.Builder(this)
            .setTitle(R.string.backup_export_title)
            .setMessage(R.string.backup_export_question)
            .setPositiveButton(R.string.backup_with_password) { _, _ -> startBackupExport(true) }
            .setNegativeButton(R.string.backup_without_password) { _, _ -> startBackupExport(false) }
            .setNeutralButton(R.string.cancel, null)
            .show()
    }

    private fun startBackupExport(includePasswords: Boolean) {
        pendingBackupJson = BackupManager.exportJson(this, includePasswords)
        val name = "wingrdp-backup-" +
            DateFormat.format("yyyyMMdd-HHmmss", Date()).toString() + ".json"
        exportBackupLauncher.launch(name)
    }

    /** Reflects an imported backup in the selectors without leaving the settings screen. */
    private fun syncSpinnersFromSettings() {
        val languageValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.LANGUAGE_JAPANESE,
            AppSettings.LANGUAGE_ENGLISH,
        )
        val layoutValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.LAYOUT_JIS,
            AppSettings.LAYOUT_US,
        )
        val themeValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.THEME_DARK,
            AppSettings.THEME_LIGHT,
        )
        languageSpinner.setSelection(
            languageValues.indexOf(AppSettings.uiLanguage(this)).coerceAtLeast(0)
        )
        layoutSpinner.setSelection(
            layoutValues.indexOf(AppSettings.keyboardLayout(this)).coerceAtLeast(0)
        )
        themeSpinner.setSelection(
            themeValues.indexOf(AppSettings.theme(this)).coerceAtLeast(0)
        )
        qualitySpinner.setSelection(AppSettings.connectionQuality(this).coerceIn(0, 3))
        pendingCustomQuality = AppSettings.qualityCustom(this)
        updateCustomQualityVisibility()
        audioSpinner.setSelection(if (AppSettings.audioPlayback(this)) 0 else 1)
        audioQualitySpinner.setSelection(AppSettings.audioQuality(this))
        audioQualitySpinner.isEnabled = audioSpinner.selectedItemPosition == 0
        cursorSpeedSeekBar.progress = ((AppSettings.cursorSpeed(this) - 0.5f) * 10f).toInt()
            .coerceIn(0, 25)
        cursorSpeedLabel.text = String.format("%.1f", AppSettings.cursorSpeed(this))
        scrollSpeedSeekBar.progress = ((AppSettings.scrollSpeed(this) - 0.5f) * 10f).toInt()
            .coerceIn(0, 25)
        scrollSpeedLabel.text = String.format("%.1f", AppSettings.scrollSpeed(this))
        naturalScrollSwitch.isChecked = AppSettings.naturalScroll(this)
        scrollInertiaSwitch.isChecked = AppSettings.scrollInertia(this)
        keepScreenOnSwitch.isChecked = AppSettings.keepScreenOn(this)
        rdpUdpSwitch.isChecked = AppSettings.rdpUdpEnabled(this)
        swivelModeSwitch.isChecked = AppSettings.swivelModeForceDisabled(this)
        addedApps.clear()
        addedApps.addAll(AppSettings.inputApps(this))
        refreshInputApps(AppSettings.inputPackage(this))
    }

    private fun actionButton(label: String, onClick: () -> Unit, alt: Boolean = false) =
        Button(this).apply {
            text = label
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
            setBackgroundColor(ContextCompat.getColor(
                this@SettingsActivity,
                if (alt) R.color.button_alt else R.color.button,
            ))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { onClick() }
        }

    private fun renderCertificateTrust() {
        if (!::trustContainer.isInitialized) return
        trustContainer.removeAllViews()
        val snapshot = CertificateTrust.snapshot(trustStore)
        if (snapshot.unreadable || snapshot.ignored > 0) {
            trustContainer.addView(TextView(this).apply {
                text = getString(R.string.settings_certificates_corrupt)
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.error))
                setPadding(dp(4), dp(4), dp(4), dp(8))
            })
        }
        if (snapshot.entries.isEmpty()) {
            trustContainer.addView(TextView(this).apply {
                text = getString(R.string.settings_certificates_empty)
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
                setPadding(dp(4), 0, dp(4), dp(8))
            })
            return
        }
        for (entry in snapshot.entries) {
            trustContainer.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(4), 0, dp(12))
                addView(TextView(this@SettingsActivity).apply {
                    text = CertificateRejection.formatEndpoint(entry.host, entry.port)
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
                })
                addView(TextView(this@SettingsActivity).apply {
                    text = entry.fingerprint
                    textSize = 12f
                    setTextIsSelectable(true)
                    setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_primary))
                })
                if (entry.subject.isNotEmpty() || entry.issuer.isNotEmpty()) {
                    addView(TextView(this@SettingsActivity).apply {
                        text = getString(
                            R.string.settings_certificate_subject_issuer,
                            entry.subject,
                            entry.issuer,
                        )
                        textSize = 12f
                        setTextColor(
                            ContextCompat.getColor(this@SettingsActivity, R.color.text_hint),
                        )
                    })
                }
                addView(actionButton(getString(R.string.settings_certificate_remove), {
                    confirmRemoveCertificate(entry)
                }, alt = true))
            })
        }
        trustContainer.addView(actionButton(
            getString(R.string.settings_certificate_remove_all),
            { confirmRemoveAllCertificates() },
            alt = true,
        ))
    }

    private fun confirmRemoveCertificate(entry: CertificateTrust.Entry) {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_certificate_remove_title)
            .setMessage(
                getString(
                    R.string.settings_certificate_remove_question,
                    CertificateRejection.formatEndpoint(entry.host, entry.port),
                ),
            )
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.settings_certificate_remove) { _, _ ->
                if (CertificateTrust.remove(trustStore, entry.host, entry.port)) {
                    renderCertificateTrust()
                    Toast.makeText(this, R.string.settings_certificate_removed, Toast.LENGTH_SHORT)
                        .show()
                } else {
                    Toast.makeText(this, R.string.settings_certificate_save_error, Toast.LENGTH_LONG)
                        .show()
                }
            }
            .show()
    }

    private fun confirmRemoveAllCertificates() {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_certificate_remove_all_title)
            .setMessage(R.string.settings_certificate_remove_all_question)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.settings_certificate_remove_all) { _, _ ->
                if (CertificateTrust.clear(trustStore)) {
                    renderCertificateTrust()
                    Toast.makeText(this, R.string.settings_certificate_removed, Toast.LENGTH_SHORT)
                        .show()
                } else {
                    Toast.makeText(this, R.string.settings_certificate_save_error, Toast.LENGTH_LONG)
                        .show()
                }
            }
            .show()
    }

    private fun updateCustomQualityVisibility() {
        if (!::qualityCustomButton.isInitialized) return
        val custom = qualitySpinner.selectedItemPosition == AppSettings.QUALITY_CUSTOM
        qualityCustomButton.visibility = if (custom) View.VISIBLE else View.GONE
    }

    private fun checkBox(label: String, checked: Boolean) = CheckBox(this).apply {
        text = label
        isChecked = checked
        textSize = 14f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
        setPadding(0, dp(4), 0, dp(4))
    }

    /**
     * Recommended toggles for each connection type. Selecting a type applies
     * these values, but every checkbox can still be changed afterwards.
     */
    private fun recommendedCustomQuality(connection: Int): Int {
        var flags = connection shl AppSettings.CUSTOM_CONNECTION_SHIFT
        flags = flags or AppSettings.CUSTOM_COMPRESSION or AppSettings.CUSTOM_DISABLE_EFFECTS
        return when (connection) {
            AppSettings.CONNECTION_LAN ->
                flags or AppSettings.CUSTOM_H264 or AppSettings.CUSTOM_REMOTEFX or
                    AppSettings.CUSTOM_FONT_SMOOTHING or AppSettings.CUSTOM_DESKTOP_COMPOSITION
            AppSettings.CONNECTION_BROADBAND_HIGH ->
                flags or AppSettings.CUSTOM_H264 or AppSettings.CUSTOM_REMOTEFX or
                    AppSettings.CUSTOM_FONT_SMOOTHING
            AppSettings.CONNECTION_BROADBAND_LOW,
            AppSettings.CONNECTION_WAN,
            AppSettings.CONNECTION_MODEM -> flags or AppSettings.CUSTOM_REMOTEFX
            else -> flags or AppSettings.CUSTOM_H264 or AppSettings.CUSTOM_REMOTEFX
        }
    }

    private fun showCustomQualityDialog() {
        val connectionLabels = listOf(
            getString(R.string.connection_auto),
            getString(R.string.connection_lan),
            getString(R.string.connection_broadband_high),
            getString(R.string.connection_broadband_low),
            getString(R.string.connection_wan),
            getString(R.string.connection_modem),
        )
        val connectionValues = listOf(
            AppSettings.CONNECTION_AUTODETECT,
            AppSettings.CONNECTION_LAN,
            AppSettings.CONNECTION_BROADBAND_HIGH,
            AppSettings.CONNECTION_BROADBAND_LOW,
            AppSettings.CONNECTION_WAN,
            AppSettings.CONNECTION_MODEM,
        )
        val current = pendingCustomQuality
        val currentType = (current and AppSettings.CUSTOM_CONNECTION_MASK) ushr
            AppSettings.CUSTOM_CONNECTION_SHIFT
        val connectionSpinner = spinner(
            connectionLabels,
            connectionValues.indexOf(currentType).coerceAtLeast(0),
        )
        val h264 = checkBox(getString(R.string.custom_h264), current and AppSettings.CUSTOM_H264 != 0)
        val remoteFx = checkBox(getString(R.string.custom_remotefx), current and AppSettings.CUSTOM_REMOTEFX != 0)
        val compression = checkBox(
            getString(R.string.custom_compression),
            current and AppSettings.CUSTOM_COMPRESSION != 0,
        )
        val effects = checkBox(
            getString(R.string.custom_disable_effects),
            current and AppSettings.CUSTOM_DISABLE_EFFECTS != 0,
        )
        val fontSmoothing = checkBox(
            getString(R.string.custom_font_smoothing),
            current and AppSettings.CUSTOM_FONT_SMOOTHING != 0,
        )
        val composition = checkBox(
            getString(R.string.custom_desktop_composition),
            current and AppSettings.CUSTOM_DESKTOP_COMPOSITION != 0,
        )

        fun applyRecommended(flags: Int) {
            h264.isChecked = flags and AppSettings.CUSTOM_H264 != 0
            remoteFx.isChecked = flags and AppSettings.CUSTOM_REMOTEFX != 0
            compression.isChecked = flags and AppSettings.CUSTOM_COMPRESSION != 0
            effects.isChecked = flags and AppSettings.CUSTOM_DISABLE_EFFECTS != 0
            fontSmoothing.isChecked = flags and AppSettings.CUSTOM_FONT_SMOOTHING != 0
            composition.isChecked = flags and AppSettings.CUSTOM_DESKTOP_COMPOSITION != 0
        }

        // Ignore the initial callback so the saved checkboxes are kept when the
        // dialog opens; only a user change of the connection type applies presets.
        var selectedConnection = connectionSpinner.selectedItemPosition
        connectionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                if (position == selectedConnection) return
                selectedConnection = position
                applyRecommended(recommendedCustomQuality(connectionValues[position]))
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(field(getString(R.string.custom_connection_type), connectionSpinner))
            addView(h264)
            addView(remoteFx)
            addView(compression)
            addView(effects)
            addView(fontSmoothing)
            addView(composition)
            addView(TextView(this@SettingsActivity).apply {
                text = getString(R.string.custom_quality_hint)
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
                setPadding(0, dp(12), 0, 0)
            })
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.custom_quality_title)
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                var flags = connectionValues[connectionSpinner.selectedItemPosition] shl
                    AppSettings.CUSTOM_CONNECTION_SHIFT
                if (h264.isChecked) flags = flags or AppSettings.CUSTOM_H264
                if (remoteFx.isChecked) flags = flags or AppSettings.CUSTOM_REMOTEFX
                if (compression.isChecked) flags = flags or AppSettings.CUSTOM_COMPRESSION
                if (effects.isChecked) flags = flags or AppSettings.CUSTOM_DISABLE_EFFECTS
                if (fontSmoothing.isChecked) flags = flags or AppSettings.CUSTOM_FONT_SMOOTHING
                if (composition.isChecked) flags = flags or AppSettings.CUSTOM_DESKTOP_COMPOSITION
                pendingCustomQuality = flags
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Primary actions use a light blue background so they stand out from secondary buttons. */
    private fun primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 15f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.button_text))
        setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.accent))
        setPadding(dp(16), dp(14), dp(16), dp(14))
        setOnClickListener { onClick() }
    }

    private fun installedApps(): List<AppSettings.InputApp> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val infos = pm.queryIntentActivities(intent, 0)
        return infos.asSequence()
            .filter { it.activityInfo.packageName != packageName }
            .map {
                AppSettings.InputApp(
                    it.loadLabel(pm).toString(),
                    it.activityInfo.packageName,
                    it.activityInfo.name,
                )
            }
            .sortedBy { it.label }
            .distinctBy { it.packageName }
            .toList()
    }

    private fun field(label: String, control: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(16), 0, 0)
        addView(TextView(this@SettingsActivity).apply {
            text = label
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.label))
        })
        addView(control, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { setMargins(0, dp(6), 0, 0) })
    }

    private fun spinner(entries: List<String>, selected: Int) = Spinner(this).apply {
        background = boxBackground()
        setPadding(dp(12), dp(10), dp(28), dp(10))
        minimumHeight = dp(48)
        adapter = stringAdapter(entries)
        setSelection(selected)
    }

    /** Shared square-cornered box style for form controls. */
    private fun boxBackground(
        fill: Int = R.color.surface,
        stroke: Int = R.color.border,
    ) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(ContextCompat.getColor(this@SettingsActivity, fill))
        setStroke(dp(1), ContextCompat.getColor(this@SettingsActivity, stroke))
        cornerRadius = 0f
    }

    private fun stringAdapter(entries: List<String>) = object : ArrayAdapter<String>(
        this@SettingsActivity,
        android.R.layout.simple_spinner_item,
        entries,
    ) {
        init {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        override fun getView(
            position: Int,
            convertView: View?,
            parent: ViewGroup,
        ): View = (super.getView(position, convertView, parent) as TextView).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
            setPadding(dp(4), dp(8), dp(28), dp(8))
        }

        override fun getDropDownView(
            position: Int,
            convertView: View?,
            parent: ViewGroup,
        ): View = (super.getDropDownView(position, convertView, parent) as TextView).apply {
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.surface))
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
    }

    private fun inputAppLabels(): List<String> =
        listOf(getString(R.string.settings_input_default)) + addedApps.map { it.label }

    /** Rebuild the short selector so it only contains the default + registered apps. */
    private fun refreshInputApps(selectedPackage: String) {
        inputAppSpinner.adapter = stringAdapter(inputAppLabels())
        val index = if (selectedPackage.isEmpty()) 0 else
            addedApps.indexOfFirst { it.packageName == selectedPackage } + 1
        inputAppSpinner.setSelection(index.coerceAtLeast(0))
    }

    private fun appListAdapter(items: List<AppSettings.InputApp>) =
        object : ArrayAdapter<AppSettings.InputApp>(
            this@SettingsActivity,
            android.R.layout.simple_list_item_1,
            items.toMutableList(),
        ) {
            override fun getView(
                position: Int,
                convertView: View?,
                parent: ViewGroup,
            ): View = (super.getView(position, convertView, parent) as TextView).apply {
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
                setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.surface))
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }

            override fun getFilter(): Filter = object : Filter() {
                override fun performFiltering(constraint: CharSequence?): FilterResults {
                    val query = constraint?.toString()?.trim().orEmpty()
                    val filtered = if (query.isEmpty()) items else items.filter {
                        it.label.contains(query, true) || it.packageName.contains(query, true)
                    }
                    return FilterResults().apply {
                        values = filtered
                        count = filtered.size
                    }
                }

                @Suppress("UNCHECKED_CAST")
                override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                    clear()
                    addAll((results?.values as? List<AppSettings.InputApp>) ?: emptyList())
                    notifyDataSetChanged()
                }
            }
        }

    private fun dialogListView(adapter: ArrayAdapter<*>) = ListView(this).apply {
        setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.surface))
        dividerHeight = 0
        this.adapter = adapter
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(320),
        )
    }

    private fun showAddAppDialog() {
        val adapter = appListAdapter(apps)
        val search = EditText(this).apply {
            hint = getString(R.string.settings_input_search)
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_strong))
            setHintTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_hint))
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.surface))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    adapter.filter.filter(s)
                }
            })
        }
        val list = dialogListView(adapter)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.surface))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(search, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            addView(list)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.settings_input_add)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .create()
        list.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            val app = adapter.getItem(position) ?: return@OnItemClickListener
            if (addedApps.none { it.packageName == app.packageName }) {
                addedApps.add(app)
                Toast.makeText(
                    this,
                    getString(R.string.settings_input_added, app.label),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            refreshInputApps(app.packageName)
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun showRemoveAppDialog() {
        if (addedApps.isEmpty()) {
            Toast.makeText(this, R.string.settings_input_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val adapter = appListAdapter(addedApps)
        val list = dialogListView(adapter)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.surface))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(list)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.settings_input_remove)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .create()
        list.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            val app = adapter.getItem(position) ?: return@OnItemClickListener
            val current = inputAppSpinner.selectedItemPosition
            val currentPackage = if (current <= 0) "" else
                addedApps.getOrNull(current - 1)?.packageName.orEmpty()
            addedApps.removeAll { it.packageName == app.packageName }
            refreshInputApps(if (currentPackage == app.packageName) "" else currentPackage)
            Toast.makeText(
                this,
                getString(R.string.settings_input_removed, app.label),
                Toast.LENGTH_SHORT,
            ).show()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
