package com.omadometer.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class HelpTopic(
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val body: String
)

private val HELP_TOPICS = listOf(
    HelpTopic(
        title = "1. Getting Started & AI Access",
        summary = "Use Built-in AI with an OMADometer account, or add your own Gemini, Claude, or ChatGPT key.",
        icon = Icons.Default.Key,
        body = """
            OMADometer supports both Built-in AI (via an OMADometer account) and Bring Your Own Key (BYOK) in Settings → AI Source & Keys.

            • Built-in AI: Choose Built-in AI and sign in with your OMADometer account to analyze meals, text entries, and activities using your daily fair-use allowance without setting up an API key.
            • Bring Your Own Key (BYOK): Choose BYOK to use your own Google Gemini, Anthropic Claude, or OpenAI (ChatGPT) API key. Pick your provider first, optionally add a nickname (e.g., "Free Tier"), and paste your key. Tap any saved key to make it active; the app automatically verifies whether it is valid, rate-limited, or invalid.
            • On-Device Security: Both your saved API keys and your OMADometer account password are encrypted locally on your phone.
        """.trimIndent()
    ),
    HelpTopic(
        title = "2. Logging Meals (Photo, Gallery & Text)",
        summary = "Scan your plate, pick a photo, or batch-enter foods with zero-AI saved items.",
        icon = Icons.Default.Restaurant,
        body = """
            You can log meals from the Home tab, the Today 24h view, or any date in the Calendar:

            • Take Photo / Choose from Gallery: Review your photo and optionally add context notes for the AI (such as removed skin, cooking oils, or partial portions) before analyzing. AI detects each visible food, estimates portions, and records calories and macros (Protein, Carbs, Fat). Your photo is saved as a compact thumbnail on your timeline.
            • Log Without Photo:
              - Tap Browse Saved to pick foods you already have in your Saved Food Conversion Chart. If you only pick saved foods and leave the new-foods box empty, the app skips AI completely (0 tokens, instant entry).
              - Enter any new foods separated by commas or new lines. You can include amounts as digits or English words (e.g., "four boiled eggs, 150g steak, half an avocado") to pre-fill quantities automatically, or leave amounts out to fill them in afterward.
        """.trimIndent()
    ),
    HelpTopic(
        title = "3. Editing Portions & Friendly vs. Detailed Units",
        summary = "Scale calories and macros instantly with zero extra AI calls.",
        icon = Icons.Default.Tune,
        body = """
            Once a meal opens in the editor, every item keeps its own conversion ratio:

            • Friendly Units vs. Detailed Units: Flip the toggle at the top of a meal to switch between everyday household units (eggs, slices, spoons, cups) and exact weight/volume (g, mg, ml, or oz, fl oz in Imperial mode).
            • Instant Math: Changing any number recalculates that item's equivalent unit, calories, and macros locally with zero network delay or API usage.
            • Adding Missing Foods (+ Add): Type a food in the bottom bar (e.g., "3 boiled eggs" or "6 oz steak"). If the food already matches your Saved Conversion Chart, it loads instantly without AI; otherwise one quick lookup fetches its baseline ratio.
            • Retry Analysis with Additional Context: Before saving a newly analyzed photo, gallery, or text-batch meal, tap Retry Analysis with Additional Context to add corrections or extra details for the AI. Any foods you added manually or from Browse Saved stay intact.
            • Viewing vs. Editing: Tapping any saved meal opens a read-only viewer first; tap Edit Meal when you want to adjust portions, date, or time. Editing an older meal preserves its original food ratios while adding new items uses your latest chart.
        """.trimIndent()
    ),
    HelpTopic(
        title = "4. Saved Food Conversion Chart",
        summary = "1-unit food baselines protected from AI overwrites.",
        icon = Icons.Default.TableChart,
        body = """
            Whenever AI analyzes a new food, its baseline ratio is saved to your personal conversion chart standardized to 1 friendly unit (for example, 1 slice = 10 g = 70 kcal).

            • Protected Against Overwrites: Initial photo scans, batch text lookups, and + Add requests will never overwrite foods already in your chart. Whenever AI detects a food you already customized, your saved numbers stay intact.
            • Searching, Customizing & Deleting: Open Settings → Saved Food Conversion Chart to search your foods, adjust any ratio or decimal calorie/macro value manually, or delete items (with confirmation). Tap Select or long-press any entry to multi-select and batch-delete items.
        """.trimIndent()
    ),
    HelpTopic(
        title = "5. Activities, Calories Burned & Net Calories",
        summary = "Log workouts manually and track Eaten, Burned, and Net calories.",
        icon = Icons.Default.LocalFireDepartment,
        body = """
            Alongside meals, you can log calories burned from exercise or daily activity on Home, Today, or any Calendar day:

            • Manual Entry: Tap Log Activity (Calories Burned), enter an activity name, calories burned, date, time, and optional notes.
            • Eaten vs. Burned vs. Net: Your daily progress bar compares against Food Eaten so your daily intake budget stays consistent. Right below your macros, the dashboard shows total Calories Burned against your optional Burn Target and your Net Calories (Eaten minus Burned, e.g. +200 kcal or -200 kcal).
        """.trimIndent()
    ),
    HelpTopic(
        title = "6. Weigh-Ins, Profile & Weight Loss Tracker",
        summary = "Track your weight graph, monthly averages, and remaining weight to goal.",
        icon = Icons.Default.MonitorWeight,
        body = """
            Track body weight and progress over time from the Home dashboard or the Weight tab:

            • Logging a Weigh-In: Tap Weigh In on Home (or on any day in the timeline/Weight tab). The first time, you can also enter your Height, Date of Birth, and Biological Sex (Male / Female), and update them anytime later.
            • Daily & Monthly Views: Each day's 24h view shows the most recent weigh-in logged on that date. When your height is set, your BMI is automatically calculated and shown alongside your weight on the Home, Today, and Weight tabs. The Weight tab displays a monthly line chart of your weight, your remaining kilos/grams (or lbs/oz) to reach your Desired Weight, and monthly averages for calories eaten, burned, and net.
            • Units: In Settings → Appearance & Display, choose System (follows your device's region format), Metric (kg, cm, g, ml), or Imperial (lbs, ft/in, oz, fl oz). All saved meals, weights, and charts convert automatically when you switch.
        """.trimIndent()
    ),
    HelpTopic(
        title = "7. Daily Targets & Automatic AI Targets",
        summary = "Set manual goals or let AI recalculate targets from your body stats.",
        icon = Icons.Default.AutoAwesome,
        body = """
            In Settings → Daily Nutrition Targets, you can set goals for Calories Eaten, Protein, Carbs, Fat, and Calories Burned. Leave any field empty if you prefer not to track a target for that metric.

            • Automatic Targets (AI): Check Automatic Targets to let your active AI provider calculate recommended daily intake and active exercise burn targets from your Weight, Height, Age (Date of Birth), Sex, and Desired Weight.
            • Automatic Updates: Whenever you log a new weigh-in or edit your height, birth date, sex, or desired weight while Automatic Targets is enabled, targets update automatically in the background.
            • Historical Snapshots: Updating targets today never changes past days: every past date keeps the targets and fasting schedule that were active on that day.
        """.trimIndent()
    ),
    HelpTopic(
        title = "8. OMAD Timer, Fasting Windows & Reminders",
        summary = "Configure OMAD meal time, eating windows, and weigh-in alerts.",
        icon = Icons.Default.Schedule,
        body = """
            Under Settings → OMAD & Fasting Schedule, choose how you fast:

            • OMAD Meal: Set one daily meal time with a live countdown on Home and an optional reminder (5 to 60 minutes before).
            • Eating Window: Set a start and close time (including overnight windows across midnight) with independent reminders before opening and closing.
            • Daily Weigh-In Alert: Enable a daily reminder at your preferred time under Body Profile & Weigh-In Reminder.
            • Exact Alarm Permission: On newer Android / Samsung devices, if you see a notice asking to allow Alarms & reminders, tap Allow so notifications fire on time even when the phone is locked.
        """.trimIndent()
    ),
    HelpTopic(
        title = "9. Calendar & 24-Hour Timeline",
        summary = "Browse past and future days hour by hour.",
        icon = Icons.Default.CalendarMonth,
        body = """
            • Calendar Tab: View an entire month at a glance. Days show Food Eaten (colored relative to your target for that day) with Calories Burned underneath when activities were logged.
            • 24-Hour Timeline (Today Tab & Calendar Day View): Displays your meals, activities, weight, and that day's eating window or OMAD marker on a chronological 24-hour grid. You can log or backdate meals, activities, and weigh-ins for the current time or any past date/time (logging in the future is blocked).
            • Future Dates: Any date from today forward inherits your current live targets and fasting schedule.
        """.trimIndent()
    ),
    HelpTopic(
        title = "10. Display, Privacy, Feedback & App Updates",
        summary = "Customize themes, formats, dashboard cards, feedback, and updates.",
        icon = Icons.Default.Settings,
        body = """
            • Personalize Display: Under Settings → Appearance & Display, choose System / Light / Dark theme, Metric / Imperial / System units, 12-hour or 24-hour clocks, date format (DD/MM/YYYY or MM/DD/YYYY), and toggle which metric cards appear on Home and Day View.
            • Home Screen Widgets: Add any of the 5 OMADometer widgets to your phone's home screen: Nutrition Summary (3×2–4×2), Calories & Net (2×1–4×1), Fasting Timer (2×1), Calories & Fasting (4×1), or Weight & Goal (2×1–4×1). All widgets automatically follow your device's Light/Dark theme.
            • Local Privacy: All meal logs, photos, weights, saved food conversion ratios, and encrypted credentials stay locally on your device. No cloud nutrition or weight database is used.
            • Bug Reports & Feature Requests: Open Settings → Report a Bug / Suggest a Feature (below Help) to send feedback directly from the app, with up to 3 optional screenshots, optional contact info, and opt-in device diagnostics.
            • Updates: Use Check for Updates in Settings (or the automatic startup check when opening the app) to view in-app release notes, browse View Past Releases when up to date, and download/install new releases directly from GitHub.
        """.trimIndent()
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val expandedStates = remember {
        mutableStateMapOf<Int, Boolean>().apply {
            put(0, true)
        }
    }
    val allExpanded = HELP_TOPICS.indices.all { expandedStates[it] == true }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Help & User Guide") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val target = !allExpanded
                            HELP_TOPICS.indices.forEach { idx ->
                                expandedStates[idx] = target
                            }
                        }
                    ) {
                        Text(if (allExpanded) "Collapse All" else "Expand All")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Tap any section below to learn how every part of OMADometer works.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            itemsIndexed(HELP_TOPICS) { index, topic ->
                val isExpanded = expandedStates[index] == true
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedStates[index] = !isExpanded }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = topic.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = topic.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (!isExpanded) {
                                        Text(
                                            text = topic.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalDivider()
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = topic.body,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}