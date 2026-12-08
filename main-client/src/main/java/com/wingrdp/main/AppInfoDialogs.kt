package com.wingrdp.main

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Update check and license dialogs shared by the Display screens. */
object AppInfoDialogs {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/KAKURITU-P/WingRDP/releases/latest"
    private const val UPDATE_TIMEOUT_MS = 7000
    private val VERSION_PATTERN = Regex("^\\d+(\\.\\d+)*$")

    fun checkForUpdates(activity: Activity, button: Button) {
        button.isEnabled = false
        button.text = activity.getString(R.string.checking_updates)
        Thread({
            val latest = runCatching { fetchLatestRelease() }
            activity.runOnUiThread {
                button.isEnabled = true
                button.text = activity.getString(R.string.check_updates)
                latest.onSuccess { release ->
                    val currentVersion = activity.packageManager
                        .getPackageInfo(activity.packageName, 0).versionName ?: "0.0.0"
                    if (isNewerVersion(release.first, currentVersion)) {
                        AlertDialog.Builder(activity)
                            .setTitle(activity.getString(R.string.update_available_title))
                            .setMessage(
                                activity.getString(R.string.update_available_message, release.first) +
                                    "\n\n" + activity.getString(R.string.update_reinstall_notice)
                            )
                            .setPositiveButton(R.string.open_release) { _, _ ->
                                activity.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(release.second))
                                )
                            }
                            .setNegativeButton(R.string.not_now, null)
                            .show()
                    } else {
                        AlertDialog.Builder(activity)
                            .setTitle(R.string.up_to_date_title)
                            .setMessage(activity.getString(R.string.up_to_date_message, currentVersion))
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    }
                }.onFailure { error ->
                    Log.w("WingRDP", "release check failed: ${error.javaClass.simpleName}")
                    AlertDialog.Builder(activity)
                        .setTitle(R.string.update_error_title)
                        .setMessage(R.string.update_error_message)
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }
            }
        }, "release-check").start()
    }

    fun showThirdPartyLicenses(activity: Activity) {
        val notices = listOf(
            "THIRD_PARTY_NOTICES.txt",
            "FreeRDP-LICENSE.txt",
            "OpenSSL-LICENSE.txt",
        ).joinToString("\n\n") { file ->
            activity.assets.open("third_party/$file").bufferedReader().use { it.readText() }
        }
        val content = TextView(activity).apply {
            text = notices
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12))
        }
        val scroll = ScrollView(activity).apply { addView(content) }
        AlertDialog.Builder(activity)
            .setTitle(R.string.third_party_licenses)
            .setView(scroll)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun fetchLatestRelease(): Pair<String, String> {
        val connection = URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = UPDATE_TIMEOUT_MS
            connection.readTimeout = UPDATE_TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "WingRDP-Android")
            if (connection.responseCode != HttpURLConnection.HTTP_OK)
                throw IOException("GitHub returned HTTP ${connection.responseCode}")

            val release = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val rawTag = release.getString("tag_name")
            val tag = rawTag.removePrefix("v")
            if (!VERSION_PATTERN.matches(tag)) throw IOException("Invalid release version")
            val url = release.getString("html_url")
            if (!isReleaseTagUrl(url, rawTag)) throw IOException("Invalid release URL")
            return tag to url
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Accepts the canonical release URL returned by the GitHub API.
     * Checking the tag suffix (instead of a fixed owner/repo prefix) keeps
     * the update check working if the repository is renamed or transferred.
     */
    private fun isReleaseTagUrl(url: String, rawTag: String): Boolean {
        if (!url.startsWith("https://github.com/")) return false
        return url.endsWith("/releases/tag/$rawTag")
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        fun parts(version: String) = version.split('.').map(String::toInt)
        val latestParts = parts(latest)
        val currentParts = parts(current.removePrefix("v"))
        for (index in 0 until maxOf(latestParts.size, currentParts.size)) {
            val latestPart = latestParts.getOrElse(index) { 0 }
            val currentPart = currentParts.getOrElse(index) { 0 }
            if (latestPart != currentPart) return latestPart > currentPart
        }
        return false
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
