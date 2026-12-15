package com.omadometer.app.util

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import com.omadometer.app.R
import com.omadometer.app.domain.model.AppLanguage
import java.util.Locale

object AppLocaleHelper {
    private const val PREFS_NAME = "omadometer_locale_prefs"
    private const val KEY_LANGUAGE_CODE = "app_language_code"

    fun systemLocale(): Locale {
        return runCatching {
            val sysLocales = Resources.getSystem().configuration.locales
            if (!sysLocales.isEmpty) sysLocales[0] else Locale.getDefault()
        }.getOrElse { Locale.getDefault() }
    }

    fun readSavedLanguage(context: Context): AppLanguage {
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LANGUAGE_CODE, null)
        return AppLanguage.fromCode(raw)
    }

    fun saveLanguage(context: Context, language: AppLanguage) {
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LANGUAGE_CODE, language.code).apply()
    }

    fun resolveEffectiveLanguage(
        context: Context,
        savedLanguage: AppLanguage = readSavedLanguage(context)
    ): AppLanguage = savedLanguage.resolveEffective(systemLocale())

    fun localizedContext(
        base: Context,
        language: AppLanguage = readSavedLanguage(base),
        sysLocale: Locale = systemLocale(),
        baseConfig: Configuration = base.resources.configuration
    ): Context {
        val locale = language.toJavaLocale(sysLocale)
        val config = Configuration(baseConfig)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    private class LocalizedActivityContextWrapper(
        base: Context,
        private val localizedResources: Resources
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedResources
        override fun getAssets(): AssetManager = localizedResources.assets
    }

    fun wrapActivityContext(
        activity: Context,
        language: AppLanguage = readSavedLanguage(activity),
        sysLocale: Locale = systemLocale(),
        baseConfig: Configuration = activity.resources.configuration
    ): Context {
        val localized = localizedContext(activity, language, sysLocale, baseConfig)
        return LocalizedActivityContextWrapper(activity, localized.resources)
    }

    fun syncSystemPerAppLocale(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
            localeManager.applicationLocales = if (language == AppLanguage.SYSTEM) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.code)
            }
        }
    }

    fun clearSystemPerAppLocaleIfSet(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
            if (!localeManager.applicationLocales.isEmpty) {
                localeManager.applicationLocales = LocaleList.getEmptyLocaleList()
            }
        }
    }

    fun localeOf(context: Context): Locale {
        val locales = context.resources.configuration.locales
        return if (!locales.isEmpty) locales[0] else systemLocale()
    }

    fun languageDisplayName(context: Context, language: AppLanguage): String {
        return if (language == AppLanguage.SYSTEM) {
            context.getString(R.string.lang_system_default)
        } else {
            language.nativeName
        }
    }

    fun localizeDetailedUnit(context: Context, rawUnit: String): String {
        return when (rawUnit.trim().lowercase(Locale.US)) {
            "g" -> context.getString(R.string.unit_g)
            "mg" -> context.getString(R.string.unit_mg)
            "ml" -> context.getString(R.string.unit_ml)
            "oz" -> context.getString(R.string.unit_oz)
            "fl oz" -> context.getString(R.string.unit_fl_oz)
            "kg" -> context.getString(R.string.unit_kg)
            "lbs", "lb" -> context.getString(R.string.unit_lbs)
            "cm" -> context.getString(R.string.unit_cm)
            else -> rawUnit
        }
    }
}
