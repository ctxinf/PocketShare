package com.app.pshare.data

import android.content.Context

data class SettingsState(
    val serverUrl: String = "",
    val apiKey: String = "",
    val defaultTtlSecs: Long = 3600L,
    val autoUploadOnShare: Boolean = false,
    val autoCopyShareKey: Boolean = true,
    val themeMode: String = "system" // "system", "dark", "light"
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && apiKey.isNotBlank()

    val normalizedServerUrl: String
        get() = serverUrl.trim().trimEnd('/')
}

class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): SettingsState = SettingsState(
        serverUrl = prefs.getString(KEY_SERVER_URL, "") ?: "",
        apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
        defaultTtlSecs = prefs.getLong(KEY_DEFAULT_TTL, 3600L),
        autoUploadOnShare = prefs.getBoolean(KEY_AUTO_UPLOAD, false),
        autoCopyShareKey = prefs.getBoolean(KEY_AUTO_COPY, true),
        themeMode = prefs.getString(KEY_THEME, "system") ?: "system"
    )

    fun save(state: SettingsState) {
        prefs.edit()
            .putString(KEY_SERVER_URL, state.serverUrl.trim().trimEnd('/'))
            .putString(KEY_API_KEY, state.apiKey.trim())
            .putLong(KEY_DEFAULT_TTL, state.defaultTtlSecs.coerceAtLeast(1L))
            .putBoolean(KEY_AUTO_UPLOAD, state.autoUploadOnShare)
            .putBoolean(KEY_AUTO_COPY, state.autoCopyShareKey)
            .putString(KEY_THEME, state.themeMode)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "app_share_prefs"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_DEFAULT_TTL = "default_ttl_secs"
        private const val KEY_AUTO_UPLOAD = "auto_upload_on_share"
        private const val KEY_AUTO_COPY = "auto_copy_share_key"
        private const val KEY_THEME = "theme_mode"
    }
}
