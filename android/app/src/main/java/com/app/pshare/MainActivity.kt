package com.app.pshare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.app.pshare.data.AppSettings
import com.app.pshare.data.LocalDownloadStore
import com.app.pshare.data.ShareApiClient
import com.app.pshare.ui.MainScreen
import com.app.pshare.ui.theme.ShareAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsStore = AppSettings(this)
        val downloadStore = LocalDownloadStore(this).apply { purgeExpired() }
        val apiClient = ShareApiClient()
        val openSettings = intent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true

        setContent {
            var settings by remember { mutableStateOf(settingsStore.load()) }
            ShareAppTheme(themeMode = settings.themeMode) {
                MainScreen(
                    settingsStore = settingsStore,
                    downloadStore = downloadStore,
                    apiClient = apiClient,
                    settings = settings,
                    onSettingsChanged = { settings = it },
                    openSettingsInitially = openSettings
                )
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "open_settings"
    }
}
