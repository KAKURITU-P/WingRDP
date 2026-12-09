package com.wingrdp.main

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports connection presets and Display settings to a portable JSON backup.
 *
 * Passwords are optional: a backup without them is safe to store in a normal
 * file, while a backup with them contains credentials in plain text.
 */
object BackupManager {

    private const val BACKUP_TYPE = "wingrdp-backup"
    private const val VERSION = 1

    data class Imported(val profileCount: Int, val hadPasswords: Boolean)

    fun exportJson(context: Context, includePasswords: Boolean): String {
        val profiles = JSONArray()
        ProfileStore.load(context).forEach { profile ->
            profiles.put(
                JSONObject().apply {
                    put("name", profile.name)
                    put("host", profile.host)
                    put("port", profile.port)
                    put("domain", profile.domain)
                    put("user", profile.user)
                    if (includePasswords) put("password", profile.password)
                    put("resolution", profile.resolution)
                }
            )
        }

        val settings = JSONObject().apply {
            put("uiLanguage", AppSettings.uiLanguage(context))
            put("keyboardLayout", AppSettings.keyboardLayout(context))
            put("theme", AppSettings.theme(context))
            put("cursorSpeed", AppSettings.cursorSpeed(context))
            put("scrollSpeed", AppSettings.scrollSpeed(context))
            put("naturalScroll", AppSettings.naturalScroll(context))
            put("scrollInertia", AppSettings.scrollInertia(context))
            put("keepScreenOn", AppSettings.keepScreenOn(context))
            put("connectionQuality", AppSettings.connectionQuality(context))
            put("qualityCustom", AppSettings.qualityCustom(context))
            put("audioPlayback", AppSettings.audioPlayback(context))
            put("audioQuality", AppSettings.audioQuality(context))
            put("rdpUdpEnabled", AppSettings.rdpUdpEnabled(context))
            put("swivelModeForceDisabled", AppSettings.swivelModeForceDisabled(context))
            put("inputPackage", AppSettings.inputPackage(context))
            put("inputActivity", AppSettings.inputActivity(context))
            put(
                "inputApps",
                JSONArray().apply {
                    AppSettings.inputApps(context).forEach { app ->
                        put(
                            JSONObject().apply {
                                put("label", app.label)
                                put("packageName", app.packageName)
                                put("activityName", app.activityName)
                            },
                        )
                    }
                },
            )
        }

        return JSONObject().apply {
            put("t", BACKUP_TYPE)
            put("v", VERSION)
            put("includePasswords", includePasswords)
            put("settings", settings)
            put("profiles", profiles)
        }.toString(2)
    }

    fun importJson(context: Context, json: String): Imported {
        val root = JSONObject(json)
        require(root.optString("t") == BACKUP_TYPE) { "Not a WingRDP backup" }
        require(root.optInt("v") == VERSION) { "Unsupported backup version" }

        val imported = mutableListOf<ProfileStore.Profile>()
        val array = root.optJSONArray("profiles") ?: JSONArray()
        var hadPasswords = false
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val name = item.optString("name").trim()
            val host = item.optString("host").trim()
            if (name.isEmpty() || host.isEmpty()) continue
            val password = item.optString("password")
            if (password.isNotEmpty()) hadPasswords = true
            imported.add(
                ProfileStore.Profile(
                    name = name,
                    host = host,
                    port = ProfileStore.normalizePort(
                        item.optInt("port", ProfileStore.DEFAULT_PORT)
                    ),
                    domain = item.optString("domain", ""),
                    user = item.optString("user"),
                    password = password,
                    resolution = ProfileStore.normalizeResolution(
                        item.optString("resolution", ProfileStore.DEFAULT_RESOLUTION)
                    ),
                )
            )
        }
        ProfileStore.save(context, imported)

        root.optJSONObject("settings")?.let { settings ->
            AppSettings.setUiLanguage(
                context,
                settings.optString("uiLanguage", AppSettings.FOLLOW_SYSTEM),
            )
            AppSettings.setKeyboardLayout(
                context,
                settings.optString("keyboardLayout", AppSettings.FOLLOW_SYSTEM),
            )
            AppSettings.setTheme(
                context,
                settings.optString("theme", AppSettings.FOLLOW_SYSTEM),
            )
            AppSettings.setCursorSpeed(
                context,
                settings.optDouble("cursorSpeed", AppSettings.CURSOR_SPEED_DEFAULT.toDouble()).toFloat(),
            )
            AppSettings.setScrollSpeed(
                context,
                settings.optDouble("scrollSpeed", AppSettings.SCROLL_SPEED_DEFAULT.toDouble()).toFloat(),
            )
            AppSettings.setNaturalScroll(context, settings.optBoolean("naturalScroll", false))
            AppSettings.setScrollInertia(context, settings.optBoolean("scrollInertia", false))
            AppSettings.setKeepScreenOn(context, settings.optBoolean("keepScreenOn", true))
            AppSettings.setConnectionQuality(
                context,
                settings.optInt("connectionQuality", AppSettings.QUALITY_AUTO),
            )
            AppSettings.setQualityCustom(
                context,
                settings.optInt("qualityCustom", AppSettings.DEFAULT_QUALITY_CUSTOM),
            )
            AppSettings.setAudioPlayback(
                context,
                settings.optBoolean("audioPlayback", true),
            )
            AppSettings.setAudioQuality(
                context,
                settings.optInt("audioQuality", AppSettings.AUDIO_QUALITY_STANDARD),
            )
            AppSettings.setRdpUdpEnabled(
                context,
                settings.optBoolean("rdpUdpEnabled", false),
            )
            AppSettings.setSwivelModeForceDisabled(
                context,
                settings.optBoolean("swivelModeForceDisabled", false),
            )
            AppSettings.setInputPackage(context, settings.optString("inputPackage", ""))
            AppSettings.setInputActivity(context, settings.optString("inputActivity", ""))
            val apps = JSONArray()
            settings.optJSONArray("inputApps")?.let { saved ->
                for (i in 0 until saved.length()) {
                    val item = saved.optJSONObject(i) ?: continue
                    val packageName = item.optString("packageName")
                    if (packageName.isEmpty()) continue
                    apps.put(
                        JSONObject().apply {
                            put("label", item.optString("label", packageName))
                            put("packageName", packageName)
                            put("activityName", item.optString("activityName"))
                        },
                    )
                }
            }
            AppSettings.setInputApps(
                context,
                (0 until apps.length()).map { i ->
                    val item = apps.getJSONObject(i)
                    AppSettings.InputApp(
                        label = item.getString("label"),
                        packageName = item.getString("packageName"),
                        activityName = item.getString("activityName"),
                    )
                },
            )
        }

        return Imported(imported.size, hadPasswords)
    }
}
