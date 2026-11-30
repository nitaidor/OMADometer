package com.omadometer.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.ui.components.DailyNutritionSummaryCard
import com.omadometer.app.ui.theme.OMADometerTheme
import org.junit.Rule
import org.junit.Test

class TodayTargetsAndVisibilityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun unsetTargets_renderGrayedOutUnsetState_andHiddenMetricsAreRemoved() {
        composeRule.setContent {
            OMADometerTheme {
                DailyNutritionSummaryCard(
                    consumed = NutritionTotals(calories = 850.0, proteinGrams = 60.0, carbsGrams = 40.0, fatGrams = 30.0),
                    targets = NutritionTargets(calories = null, proteinGrams = 150, carbsGrams = null, fatGrams = 70),
                    visibility = DashboardVisibilityConfig(
                        showCalories = true,
                        showProtein = true,
                        showCarbs = false,
                        showFat = true
                    )
                )
            }
        }

        composeRule.onNodeWithTag("calories_target_unset").assertIsDisplayed()
        composeRule.onNodeWithTag("macro_card_protein").assertIsDisplayed()
        composeRule.onNodeWithTag("macro_card_fat").assertIsDisplayed()
        composeRule.onNodeWithTag("macro_card_carbs").assertDoesNotExist()
    }
}