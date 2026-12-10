package com.omadometer.app

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.ui.theme.OMADometerTheme
import com.omadometer.app.widget.OmadSummaryWidgetProvider
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val prefs = getSharedPreferences("omadometer_ui_prefs", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("reset_app_night_mode_v1", false)) {
                prefs.edit().putBoolean("reset_app_night_mode_v1", true).apply()
                getSystemService(UiModeManager::class.java)
                    ?.setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO)
            }
        }
        enableEdgeToEdge()

        val app = application as OmadApplication
        val settingsRepo = app.container.settingsRepository

        setContent {
            val settings by settingsRepo.settingsFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )

            OMADometerTheme(themePreference = settings.themePreference) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainNavigation()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as OmadApplication
        lifecycleScope.launch(Dispatchers.IO) {
            val settings = app.container.settingsRepository.getCurrentSettings()
            app.container.mealRepository.ensureTodayInitialized(
                today = LocalDate.now(),
                schedule = settings.omadSchedule,
                targets = settings.targets
            )
            OmadSummaryWidgetProvider.refreshAll(this@MainActivity)
        }
    }

    override fun onPause() {
        super.onPause()
        OmadSummaryWidgetProvider.refreshAll(this)
    }
}