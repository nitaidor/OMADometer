package com.omadometer.app

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.os.LocaleList
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.ui.theme.OMADometerTheme
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.widget.OmadWidgetRefresher
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var configChangeTick by mutableIntStateOf(0)
    private var overrideResources: Resources? = null

    override fun getResources(): Resources {
        return overrideResources ?: super.getResources()
    }

    override fun getAssets(): AssetManager {
        return overrideResources?.assets ?: super.getAssets()
    }

    override fun attachBaseContext(newBase: Context) {
        val savedLanguage = AppLocaleHelper.readSavedLanguage(newBase)
        super.attachBaseContext(AppLocaleHelper.localizedContext(newBase, savedLanguage))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configChangeTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLocaleHelper.clearSystemPerAppLocaleIfSet(this)

        val app = application as OmadApplication
        val settingsRepo = app.container.settingsRepository
        val initialLang = AppLocaleHelper.readSavedLanguage(this)
        val initialRestoreSuccess = intent?.getBooleanExtra(EXTRA_RESTORE_SUCCESS, false) == true
        val initialRestoreFileName = intent?.getStringExtra(EXTRA_RESTORE_FILE_NAME)
        if (initialRestoreSuccess) {
            intent?.removeExtra(EXTRA_RESTORE_SUCCESS)
            intent?.removeExtra(EXTRA_RESTORE_FILE_NAME)
        }

        setContent {
            val settings by settingsRepo.settingsFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings(languagePreference = initialLang)
            )
            val systemLocale = remember(settings.languagePreference, configChangeTick) { AppLocaleHelper.systemLocale() }
            val effectiveLang = settings.languagePreference.resolveEffective(systemLocale)
            val targetLocale = settings.languagePreference.toJavaLocale(systemLocale)
            remember(targetLocale) {
                if (Locale.getDefault() != targetLocale) {
                    Locale.setDefault(targetLocale)
                }
                LocaleList.setDefault(LocaleList(targetLocale))
                targetLocale
            }
            val localizedContext = remember(effectiveLang, systemLocale, configChangeTick, this) {
                AppLocaleHelper.wrapActivityContext(
                    activity = this,
                    language = settings.languagePreference,
                    sysLocale = systemLocale,
                    baseConfig = super.getResources().configuration
                ).also { wrapped ->
                    overrideResources = wrapped.resources
                }
            }
            val layoutDirection = if (effectiveLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            val view = LocalView.current
            val androidLayoutDirection = if (effectiveLang.isRtl) {
                View.LAYOUT_DIRECTION_RTL
            } else {
                View.LAYOUT_DIRECTION_LTR
            }
            SideEffect {
                if (Locale.getDefault() != targetLocale) {
                    Locale.setDefault(targetLocale)
                }
                LocaleList.setDefault(LocaleList(targetLocale))
                if (window.decorView.layoutDirection != androidLayoutDirection) {
                    window.decorView.layoutDirection = androidLayoutDirection
                }
                if (view.layoutDirection != androidLayoutDirection) {
                    view.layoutDirection = androidLayoutDirection
                }
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalResources provides localizedContext.resources,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                OMADometerTheme(themePreference = settings.themePreference) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        var showRestoreSuccessDialog by rememberSaveable { mutableStateOf(initialRestoreSuccess) }
                        val restoredFileName by rememberSaveable { mutableStateOf(initialRestoreFileName) }

                        MainNavigation()

                        if (showRestoreSuccessDialog) {
                            AlertDialog(
                                onDismissRequest = { showRestoreSuccessDialog = false },
                                title = { Text(stringResource(R.string.backup_restore_success_title)) },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!restoredFileName.isNullOrBlank()) {
                                            Text(
                                                text = stringResource(
                                                    R.string.backup_restore_file_label,
                                                    restoredFileName.orEmpty()
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Text(stringResource(R.string.backup_restore_success_body))
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = { showRestoreSuccessDialog = false },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(stringResource(R.string.action_ok))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as OmadApplication
        app.container.updateManager.checkOnForegroundIfNeeded()
        lifecycleScope.launch(Dispatchers.IO) {
            val settings = app.container.settingsRepository.getCurrentSettings()
            app.container.mealRepository.ensureTodayInitialized(
                today = LocalDate.now(),
                schedule = settings.omadSchedule,
                targets = settings.targets
            )
            OmadWidgetRefresher.refreshAll(this@MainActivity)
        }
    }

    override fun onPause() {
        super.onPause()
        OmadWidgetRefresher.refreshAll(this)
    }

    companion object {
        const val EXTRA_RESTORE_SUCCESS = "com.omadometer.app.EXTRA_RESTORE_SUCCESS"
        const val EXTRA_RESTORE_FILE_NAME = "com.omadometer.app.EXTRA_RESTORE_FILE_NAME"
    }
}