package com.omadometer.app

import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Bundle
import android.os.LocaleList
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.omadometer.app.data.backup.RestoreResult
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.ui.components.AutoFitSingleLineText
import com.omadometer.app.ui.consent.LegalConsentScreen
import com.omadometer.app.ui.theme.OMADometerTheme
import com.omadometer.app.ui.theme.isDeviceSystemInDarkTheme
import com.omadometer.app.ui.theme.syncApplicationNightMode
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.widget.OmadWidgetRefresher
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var configChangeTick by mutableIntStateOf(0)
    private var latestBaseConfig by mutableStateOf<Configuration?>(null)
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
        latestBaseConfig = Configuration(newConfig)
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
            LaunchedEffect(settingsRepo) {
                settingsRepo.settingsFlow
                    .map { it.themePreference }
                    .distinctUntilChanged()
                    .collect { pref ->
                        syncApplicationNightMode(this@MainActivity, pref)
                    }
            }
            val loadedSettingsOrNull by settingsRepo.settingsFlow.collectAsStateWithLifecycle(
                initialValue = null
            )
            val settings = loadedSettingsOrNull ?: AppSettings(languagePreference = initialLang)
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
                    baseConfig = latestBaseConfig ?: super.getResources().configuration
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
                    val isDarkTheme = when (settings.themePreference) {
                        ThemePreference.DARK -> true
                        ThemePreference.LIGHT -> false
                        ThemePreference.MATCH_SYSTEM -> isDeviceSystemInDarkTheme()
                    }
                    LaunchedEffect(isDarkTheme) {
                        val barStyle = if (isDarkTheme) {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        }
                        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                    }
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        var pendingRestoreApply by remember { mutableStateOf<PendingRestoreApply?>(null) }
                        var restoreErrorMessage by remember { mutableStateOf<String?>(null) }
                        var showRestoreSuccessDialog by rememberSaveable { mutableStateOf(initialRestoreSuccess) }
                        val restoredFileName by rememberSaveable { mutableStateOf(initialRestoreFileName) }

                        val activeRestore = pendingRestoreApply
                        if (activeRestore != null) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                            LaunchedEffect(activeRestore) {
                                viewModelStore.clear()
                                val result = app.applyStagedRestoreAndReload(activeRestore.stagingDirPath)
                                when (result) {
                                    RestoreResult.Success -> {
                                        val restartIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                            putExtra(EXTRA_RESTORE_SUCCESS, true)
                                            if (!activeRestore.fileName.isNullOrBlank()) {
                                                putExtra(EXTRA_RESTORE_FILE_NAME, activeRestore.fileName)
                                            }
                                        }
                                        startActivity(restartIntent)
                                        finish()
                                    }
                                    is RestoreResult.Error -> {
                                        pendingRestoreApply = null
                                        restoreErrorMessage = result.message
                                    }
                                }
                            }
                        } else if (loadedSettingsOrNull == null) {
                            Box(modifier = Modifier.fillMaxSize())
                        } else if (!settings.hasAcceptedCurrentLegalConsent) {
                            LegalConsentScreen(
                                onAgree = {
                                    lifecycleScope.launch {
                                        settingsRepo.recordLegalConsentAccepted()
                                    }
                                }
                            )
                        } else {
                            MainNavigation(
                                onApplyStagedRestore = { dirPath, fileName ->
                                    app.isRestoring = true
                                    pendingRestoreApply = PendingRestoreApply(dirPath, fileName)
                                }
                            )

                            if (showRestoreSuccessDialog) {
                                AlertDialog(
                                    onDismissRequest = { showRestoreSuccessDialog = false },
                                    title = { Text(stringResource(R.string.backup_restore_success_title)) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (!restoredFileName.isNullOrBlank()) {
                                                AutoFitSingleLineText(
                                                    text = restoredFileName.orEmpty(),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.fillMaxWidth()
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

                            restoreErrorMessage?.let { errMsg ->
                                AlertDialog(
                                    onDismissRequest = { restoreErrorMessage = null },
                                    title = { Text(stringResource(R.string.backup_screen_title)) },
                                    text = { Text(errMsg) },
                                    confirmButton = {
                                        Button(
                                            onClick = { restoreErrorMessage = null },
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
    }

    override fun onResume() {
        super.onResume()
        val app = application as OmadApplication
        if (app.isRestoring) return
        app.container.updateManager.checkOnForegroundIfNeeded()
        app.container.subscriptionManager.refreshOnForeground()
        lifecycleScope.launch(Dispatchers.IO) {
            if (app.isRestoring) return@launch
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
        val app = application as OmadApplication
        if (!app.isRestoring) {
            OmadWidgetRefresher.refreshAll(this)
        }
    }

    private data class PendingRestoreApply(
        val stagingDirPath: String,
        val fileName: String?
    )

    companion object {
        const val EXTRA_RESTORE_SUCCESS = "com.omadometer.app.EXTRA_RESTORE_SUCCESS"
        const val EXTRA_RESTORE_FILE_NAME = "com.omadometer.app.EXTRA_RESTORE_FILE_NAME"
    }
}