package com.omadometer.app.domain.model

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageTest {

    @Test
    fun fromCode_resolvesAllSupportedCodesLegacyHebrewAndDefaults() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode("xx-YY"))

        assertEquals(AppLanguage.EN, AppLanguage.fromCode("en"))
        assertEquals(AppLanguage.HE, AppLanguage.fromCode("he"))
        assertEquals(AppLanguage.HE, AppLanguage.fromCode("iw"))
        assertEquals(AppLanguage.AR, AppLanguage.fromCode("ar"))
        assertEquals(AppLanguage.ES, AppLanguage.fromCode("es"))
        assertEquals(AppLanguage.PT_BR, AppLanguage.fromCode("pt-BR"))
        assertEquals(AppLanguage.PT_BR, AppLanguage.fromCode("pt_br"))
        assertEquals(AppLanguage.DE, AppLanguage.fromCode("de"))
        assertEquals(AppLanguage.FR, AppLanguage.fromCode("fr"))
        assertEquals(AppLanguage.RU, AppLanguage.fromCode("ru"))
        assertEquals(AppLanguage.IT, AppLanguage.fromCode("it"))
        assertEquals(AppLanguage.JA, AppLanguage.fromCode("ja"))
        assertEquals(AppLanguage.KO, AppLanguage.fromCode("ko"))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromCode("zh-CN"))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromCode("zh_CN"))
    }

    @Test
    fun resolveEffective_mapsSystemLocaleAndFallsBackUnsupportedToEnglish() {
        assertEquals(AppLanguage.EN, AppLanguage.SYSTEM.resolveEffective(Locale.ENGLISH))
        assertEquals(AppLanguage.HE, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("iw")))
        assertEquals(AppLanguage.HE, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("he")))
        assertEquals(AppLanguage.AR, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("ar-SA")))
        assertEquals(AppLanguage.ES, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("es-MX")))
        assertEquals(AppLanguage.PT_BR, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("pt-PT")))
        assertEquals(AppLanguage.DE, AppLanguage.SYSTEM.resolveEffective(Locale.GERMAN))
        assertEquals(AppLanguage.FR, AppLanguage.SYSTEM.resolveEffective(Locale.FRENCH))
        assertEquals(AppLanguage.RU, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("ru-RU")))
        assertEquals(AppLanguage.IT, AppLanguage.SYSTEM.resolveEffective(Locale.ITALIAN))
        assertEquals(AppLanguage.JA, AppLanguage.SYSTEM.resolveEffective(Locale.JAPANESE))
        assertEquals(AppLanguage.KO, AppLanguage.SYSTEM.resolveEffective(Locale.KOREAN))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.SYSTEM.resolveEffective(Locale.SIMPLIFIED_CHINESE))

        // Unsupported locale falls back to English
        assertEquals(AppLanguage.EN, AppLanguage.SYSTEM.resolveEffective(Locale.forLanguageTag("pl-PL")))

        // Explicit choice ignores system locale
        assertEquals(AppLanguage.FR, AppLanguage.FR.resolveEffective(Locale.JAPANESE))
    }

    @Test
    fun rtlFlagsAndJavaLocales_areCorrect() {
        val rtlLangs = AppLanguage.entries.filter { it.isRtl }
        assertEquals(setOf(AppLanguage.HE, AppLanguage.AR), rtlLangs.toSet())
        assertFalse(AppLanguage.EN.isRtl)
        assertFalse(AppLanguage.SYSTEM.isRtl)

        assertTrue(AppLanguage.HE.toJavaLocale().language in setOf("iw", "he"))
        assertEquals("he", AppLanguage.HE.toJavaLocale().toLanguageTag())
        assertEquals("pt", AppLanguage.PT_BR.toJavaLocale().language)
        assertEquals("BR", AppLanguage.PT_BR.toJavaLocale().country)
        assertEquals("zh", AppLanguage.ZH_CN.toJavaLocale().language)
        assertEquals("CN", AppLanguage.ZH_CN.toJavaLocale().country)
        assertTrue(AppLanguage.selectableLanguages.size == 13)
    }

    @Test
    fun firstDayOfWeek_honorsUnicodeFwExtensionIsraelLocalesAndCountrylessHebrew() {
        assertEquals(
            java.time.DayOfWeek.SUNDAY,
            FirstDayOfWeekPreference.MATCH_SYSTEM.resolve(Locale.forLanguageTag("en-IL"))
        )
        assertEquals(
            java.time.DayOfWeek.SUNDAY,
            FirstDayOfWeekPreference.MATCH_SYSTEM.resolve(Locale.forLanguageTag("he-IL"))
        )
        assertEquals(
            java.time.DayOfWeek.SUNDAY,
            FirstDayOfWeekPreference.MATCH_SYSTEM.resolve(Locale.forLanguageTag("iw"))
        )
        assertEquals(
            java.time.DayOfWeek.SUNDAY,
            FirstDayOfWeekPreference.MATCH_SYSTEM.resolve(Locale.forLanguageTag("en-GB-u-fw-sun"))
        )
        assertEquals(
            java.time.DayOfWeek.MONDAY,
            FirstDayOfWeekPreference.MATCH_SYSTEM.resolve(Locale.forLanguageTag("en-GB"))
        )
        assertEquals(
            java.time.DayOfWeek.SATURDAY,
            FirstDayOfWeekPreference.MATCH_SYSTEM.resolve(Locale.forLanguageTag("en-US-u-fw-sat"))
        )
        val applied = FirstDayOfWeekPreference.applyResolvedFirstDay(Locale.forLanguageTag("he"), java.time.DayOfWeek.SUNDAY)
        assertEquals("sun", applied.getUnicodeLocaleType("fw"))
    }
}
