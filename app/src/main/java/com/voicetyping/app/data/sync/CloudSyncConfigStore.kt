package com.voicetyping.app.data.sync

import android.content.Context

/** 云同步配置与上次同步时间的持久化。 */
class CloudSyncConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var config: CloudSyncConfig
        get() = CloudSyncConfig(
            serverUrl = prefs.getString(KEY_SERVER, null) ?: CloudSyncConfig.DEFAULT_SERVER,
            username = prefs.getString(KEY_USER, "").orEmpty(),
            password = prefs.getString(KEY_PASS, "").orEmpty(),
            remoteRoot = prefs.getString(KEY_ROOT, null) ?: CloudSyncConfig.DEFAULT_ROOT,
        )
        set(value) {
            prefs.edit()
                .putString(KEY_SERVER, value.serverUrl.trim())
                .putString(KEY_USER, value.username.trim())
                .putString(KEY_PASS, value.password)
                .putString(KEY_ROOT, normalizeRoot(value.remoteRoot))
                .apply()
        }

    var lastSyncAt: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_SYNC, value).apply()
        }

    var lastSummary: String
        get() = prefs.getString(KEY_LAST_SUMMARY, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_LAST_SUMMARY, value).apply()
        }

    var wifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()
        }

    private fun normalizeRoot(raw: String): String {
        val segments = raw.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        return if (segments.isEmpty()) "" else "/" + segments.joinToString("/")
    }

    companion object {
        private const val PREF_NAME = "cloud_sync"
        private const val KEY_SERVER = "server_url"
        private const val KEY_USER = "username"
        private const val KEY_PASS = "password"
        private const val KEY_ROOT = "remote_root"
        private const val KEY_LAST_SYNC = "last_sync_at"
        private const val KEY_LAST_SUMMARY = "last_summary"
        private const val KEY_WIFI_ONLY = "wifi_only"
    }
}