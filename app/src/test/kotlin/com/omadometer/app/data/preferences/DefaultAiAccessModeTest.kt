package com.omadometer.app.data.preferences

import com.omadometer.app.BuildConfig
import com.omadometer.app.domain.model.AiAccessMode
import org.junit.Assert.assertEquals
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
}
