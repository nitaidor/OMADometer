package com.omadometer.app.data.preferences

import com.omadometer.app.BuildConfig
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.BuiltInAiConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAiAccessModeTest {

    @Test
    fun freshInstallUsesFlavorSpecificDefault() {
        val expected = if (BuildConfig.IS_PLAY_DISTRIBUTION) {
            AiAccessMode.BUILT_IN
        } else {
            AiAccessMode.BYOK
        }
        assertEquals(expected, defaultAiAccessMode(hasSavedByokKeys = false))
    }

    @Test
    fun existingSavedByokKeysAlwaysDefaultToByok() {
        assertEquals(AiAccessMode.BYOK, defaultAiAccessMode(hasSavedByokKeys = true))
    }

    @Test
    fun shouldPersistAiModeSelection_preventsUnconfiguredTabFromBreakingActiveMode() {
        assertFalse(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BYOK,
                hasBuiltInConfigured = true,
                hasByokKeys = false
            )
        )
        assertFalse(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BUILT_IN,
                hasBuiltInConfigured = false,
                hasByokKeys = true
            )
        )
    }

    @Test
    fun shouldPersistAiModeSelection_allowsSwitchingWhenBothNeitherOrTargetConfigured() {
        assertTrue(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BYOK,
                hasBuiltInConfigured = true,
                hasByokKeys = true
            )
        )
        assertTrue(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BUILT_IN,
                hasBuiltInConfigured = true,
                hasByokKeys = true
            )
        )
        assertTrue(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BYOK,
                hasBuiltInConfigured = false,
                hasByokKeys = false
            )
        )
        assertTrue(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BUILT_IN,
                hasBuiltInConfigured = false,
                hasByokKeys = false
            )
        )
        assertTrue(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BUILT_IN,
                hasBuiltInConfigured = true,
                hasByokKeys = false
            )
        )
        assertTrue(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BYOK,
                hasBuiltInConfigured = false,
                hasByokKeys = true
            )
        )
    }

    @Test
    fun hasAcceptedCurrentLegalConsent_checksAgainstCurrentVersion() {
        assertFalse(AppSettings(legalConsentVersion = 0).hasAcceptedCurrentLegalConsent)
        assertTrue(
            AppSettings(
                legalConsentVersion = SettingsRepository.CURRENT_LEGAL_CONSENT_VERSION
            ).hasAcceptedCurrentLegalConsent
        )
        assertTrue(
            AppSettings(
                legalConsentVersion = SettingsRepository.CURRENT_LEGAL_CONSENT_VERSION + 1
            ).hasAcceptedCurrentLegalConsent
        )
    }

    @Test
    fun builtInAiConfig_isUsableExcludesInvalidAndPreventsModeSwitch() {
        val baseConfigured = if (BuildConfig.IS_PLAY_DISTRIBUTION) {
            BuiltInAiConfig(hasPlaySubscription = true)
        } else {
            BuiltInAiConfig(username = "u", hasPassword = true)
        }
        assertTrue(baseConfigured.copy(validationStatus = ApiKeyValidationStatus.UNCHECKED).isUsable)
        assertTrue(baseConfigured.copy(validationStatus = ApiKeyValidationStatus.VALID).isUsable)
        assertTrue(baseConfigured.copy(validationStatus = ApiKeyValidationStatus.RATE_LIMITED).isUsable)
        val invalidBuiltIn = baseConfigured.copy(validationStatus = ApiKeyValidationStatus.INVALID)
        assertFalse(invalidBuiltIn.isUsable)
        assertFalse(
            shouldPersistAiModeSelection(
                targetMode = AiAccessMode.BUILT_IN,
                hasBuiltInConfigured = invalidBuiltIn.isUsable,
                hasByokKeys = true
            )
        )
    }
}
