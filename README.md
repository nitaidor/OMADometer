<h1><img src="assets/icon.svg" alt="OMADometer" width="32" height="32" align="absmiddle"> OMADometer</h1>

A native Android diet tracker, fasting timer, and OMAD companion.

## About The Project

Tracking meals and sticking to an intermittent fasting or One Meal A Day (OMAD) protocol requires consistency, portion awareness, and schedule discipline. However, most diet tracking apps are burdened by intrusive paywalls, cluttered food databases, and tedious manual entry.

**OMADometer** is a nutrition tracker built specifically for fasting and OMAD protocols. It pairs multimodal AI meal scanning with a local portion-ratio engine and a persistent Saved Foods list:

- **Effortless Logging:** Snap a photo or type what you ate in plain text to detect foods, portions, calories, and macronutrients in seconds.
- **Zero-Lag Portion Scaling:** Toggle between household friendly units (spoons, slices, cups) and exact weights (grams, ml) with instant local recalculation, with no extra API requests required.
- **Privacy & Ownership:** Your meal logs, photos, weights, and encrypted credentials stay on your device with no remote nutrition history database.

## Key Features

* **Multimodal AI Meal Scanning & Context Notes:** Snap a photo of your plate or import an image from your gallery, review it with optional context notes for the AI (e.g., `"Didn't eat the chicken skin"`, `"Cooked in 1 tbsp olive oil"`), and automatically detect distinct foods, portions, calories, and macronutrients ($P / C / F$). You can also **Retry Analysis with Additional Context** before saving while keeping manually added or Saved Foods items intact.
* **Natural Language Batch Logging:** Enter meals in plain text (e.g., `"four boiled eggs, 150g steak, cooked rice"`). The parser recognizes spelled-out numbers, fractions, and metric weights in a single batch lookup. The multi-line **Add food** box inside the Meal Editor works the same way (adding multiple foods at once with AI), alongside a multi-select **Browse Saved** picker for instant zero-AI additions.
* **Saved Foods (Per-100g/ml Ratio Library, Photo & Text AI Scan):** Automatically saves each food's baseline ratio as you log, sorted alphabetically in your active language. View and edit Saved Foods per `100 g / 100 ml / 100 mg` in Metric mode (or per `1 oz / 1 fl oz / 100 mg` in Imperial mode) alongside the exact weight of 1 friendly unit, with an optional **Link calories & macros** toggle (checked by default) that keeps calories and P/C/F synchronized. Tap `+` to add foods manually, **Add by Text (AI)** (enter food lists, pasted nutrition facts, or homemade recipes), or **Scan Food Photo (AI)** (take a photo or pick from gallery for plates or nutrition labels) in either **Separate items** or **Single combined food** mode with duplicate protection. Existing items are protected from AI overwrites, non-English manual additions/renames translate to English on the spot, and you can multi-select entries for batch deletion.
* **Fast-Path Offline Logging:** Browse and stage items directly from your Saved Foods. Logging familiar meals bypasses AI requests entirely for instant, zero-token entry.
* **Local Portion Ratio Engine:** Seamlessly flip between **Friendly Units** and **Detailed Units**. Adjusting quantities recalculates calories and macros locally with zero floating-point drift.
* **Dynamic Energy Balance, Dynamic Macros & Activities:** Track a live color-coded energy balance bar (`Baseline Burn + Logged Activities - Daily Deficit Target = Calorie Budget`) alongside three compact cards (**Baseline**, **Activity**, and **Deficit** showing `Lost X kcal`, `Maintained`, or `Gained X kcal`). Logged workouts automatically increase your calorie budget and dynamically scale your Protein, Carbs, and Fat targets (keeping Protein fixed by default and scaling Carbs & Fat, or following your AI diet notes / custom **Advanced: Activity Macro Split**).
* **Weight Loss Tracker, BMI & Automatic AI Targets:** Log weigh-ins with automatic BMI calculation and an interactive **BMI Overview** page (showing all 6 BMI categories as nested outlines with your current range highlighted), switch between **Week** (default), **Month**, and **Year** weight charts (with separate saved `1x` to `4x` horizontal zoom per view and clean 5 kg / 10 lbs steps), track average daily loss, period loss, and total loss since your first weigh-in, select your 4-level **Daily Lifestyle Activity** in Body Profile, and let your active AI estimate your Baseline Burn, Daily Deficit Target (automatically switching to **weight maintenance** at or below your desired weight), macro percentages, and activity macro split with optional **Additional context for AI** notes (e.g., keto, low-carb, vegetarian, strength training).
* **Daily Summary:** Generate and save on-device AI Daily Summaries for today or any past day (accessible from Home and Calendar day views, including today in Calendar), analyzing your profile (computed age only, never date of birth, plus optional AI diet notes), individual meals, fasting schedule & activity-adjusted targets, recent activities (without notes), your last 30 dated weigh-ins strictly up to that date, and compact prior Daily Summaries and follow-up Q&As from the previous 6 days for coaching continuity. Ask follow-up questions directly beneath any saved summary, with each Q&A saved locally as its own card. Optionally enable a scheduled **Daily Summary Reminder** notification under **Settings → Schedules & Reminders** (automatically skipped for the day if you already generated that day's summary before the reminder time).
* **Fasting & OMAD Window Timer:** Configure single daily OMAD meal times or up to 5 non-overlapping daily eating windows with independent per-window advance notifications ($5$ to $60$ minutes prior) and a daily weigh-in reminder (automatically skipped for the day if you already weighed in before the reminder time) under **Settings → Schedules & Reminders**.
* **24-Hour Timeline & Calendar:** Use the dedicated full-screen **Today** 24-hour timeline, or browse **Calendar** in **Week**, **Month**, or **Year** view with period averages (`Avg Eaten`, `Avg Activity`, `Avg Deficit`, `Avg Protein`, `Avg Carbs`, `Avg Fat`). Tap any date for a full day view combining daily nutrition totals, weight, schedule, Daily Summary, and photo thumbnails on the timeline. Past days preserve immutable snapshots of their active schedules and daily targets.
* **Home Screen Widgets:** Five device-theme-aware home screen widgets (**Nutrition Summary** (3×2–4×2), **Calories & Deficit** (2×1–4×1), **Fasting Timer** (2×1), **Calories & Fasting** (4×1), and **Weight & Goal** (2×1–4×1)) featuring the multi-zone energy balance bar and live deficit status with synchronized updates.
* **Flexible AI Access (OMADometer AI & BYOK):** Switch between OMADometer AI (powered by Google Gemini, with a daily fair-use allowance) and Bring Your Own Key (BYOK) to store multiple Gemini, Claude, and ChatGPT API keys encrypted on-device with live connection testing (`Valid`, `Invalid`, `Rate Limited`).
* **In-App Bug Reports & Feature Requests:** Submit bug reports or feature ideas directly from Settings, with up to 3 optional screenshots, optional contact info, and opt-in device diagnostics.
* **Multi-Language & RTL Support:** Full UI localization in **12 languages** (**English**, **עברית**, **العربية**, **Español**, **Português (Brasil)**, **Deutsch**, **Français**, **Русский**, **Italiano**, **日本語**, **한국어**, **简体中文**) plus **System Default**, including full Right-to-Left (RTL) layout for Hebrew and Arabic, localized home screen widgets and notifications, and cached `English -> target` translation of your Saved Foods.
* **Personalized Dashboard & Display:** Set custom Baseline Burn, Daily Deficit Target (`0` = weight maintenance), and macro goals in either **Grams (g)** or **Percent (%)** (with live budget matching and an expandable **Advanced: Activity Macro Split**), toggle which cards appear on Home and Calendar day views (including Baseline, Activity, Daily Deficit, Fasting Schedule, and Daily Summary), hide the **Today** and/or **Weight** tabs in the Navigation Bar, choose $12$h/$24$h clock, date format, and first day of the week (`System`, `Sunday`, `Monday`, `Saturday`), choose your app language, and switch between System, Light, and Dark themes.
* **Backup & Restore:** Configure automatic **Daily** or **Weekly** `.omadometer` backups (ZIP archives under the hood) inside an `OMADometer Backup` folder at your chosen destination (surviving uninstalls), with `auto-YYYY-MM-DD_HH-mm-ss.omadometer` naming, 7-file automatic rotation, and automatic catch-up on power-on if the phone was off. Create separate manual backups (`manual-YYYY-MM-DD_HH-mm-ss.omadometer`) anywhere via Android's file picker (starting in your `OMADometer Backup` folder when configured, or save to Google Drive / another location). Restoring validates the `.omadometer` archive first, displays the selected filename for verification, reschedules all reminders and backup schedules, cleanly reloads the app, and shows a confirmation popup once complete. Encrypted API keys, OMADometer AI credentials, and local folder paths are excluded for security and cross-device portability.

## Installation

### Option 1: Install from Google Play
Install OMADometer from the [Google Play Store](https://play.google.com/store/apps/details?id=com.omadometer.app).

### Option 2: Download Pre-Built APK
Download the latest installable APK directly from the [Releases page](https://github.com/nitaidor/OMADometer/releases/latest).

### Option 3: Build from Source
Ensure you have **JDK 17+** and the **Android SDK** (API 37) installed on your system.

1. Clone the repository:
   ```bash
   git clone git@github.com:nitaidor/OMADometer.git      # SSH
   git clone https://github.com/nitaidor/OMADometer.git  # HTTPS
   ```
2. Navigate to the project directory:
   ```bash
   cd OMADometer
   ```
3. Build the debug APK:
   ```bash
   .\gradlew.bat assembleGithubDebug  # Windows
   ./gradlew assembleGithubDebug      # Linux / macOS
   ```
The compiled APK will be generated at `app/build/outputs/apk/github/debug/app-github-debug.apk`.

## Usage (Development & Testing)

* **Install and run on a connected device/emulator:**
  ```bash
  ./gradlew installGithubDebug
  adb shell am start -n com.omadometer.app/.MainActivity
  ```
* **Run local unit tests:**
  ```bash
  ./gradlew testGithubDebugUnitTest
  ```
* **Run instrumented UI & database tests:**
  ```bash
  ./gradlew connectedGithubDebugAndroidTest
  ```
* **Notes for Building from Source:**

  * **Debug Builds Only:** Building a release-signed APK requires the private `omadometer-release.jks` keystore file, which is excluded from Git for security. If you cloned this repository, use debug builds (`installGithubDebug` or `./gradlew assembleGithubDebug` above); running release tasks without the release keystore falls back to debug signing.
  * **Offline & BYOK Ready:** Fresh open-source clones build and run cleanly with all offline tracking and Bring Your Own Key (BYOK) AI features working normally. The OMADometer AI service (powered by Google Gemini) and in-app Bug Reports / Feature Requests are only available in official pre-built releases.

## Privacy & Legal

* **18+ Only & Health Disclaimer:** OMADometer is intended for adults aged **18 and over** only. It is for general informational and personal tracking purposes and is not medical advice. Consult a qualified healthcare professional before making dietary or fasting changes.
* [Privacy Policy](https://nitaidor.github.io/OMADometer/privacy.html)
* [Terms of Use & Disclaimers](https://nitaidor.github.io/OMADometer/terms.html)
* Support: omadometer@gmail.com

## License
Distributed under the MIT License. See `LICENSE` for more information.

## Acknowledgments

* UI toolkit by [Jetpack Compose](https://developer.android.com/compose) (Apache-2.0 License).
* Design system by [Material 3](https://m3.material.io) (Apache-2.0 License).
* Programming language by [Kotlin](https://kotlinlang.org) (Apache-2.0 License).
* Concurrency library by [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) (Apache-2.0 License).
* Local database by [Room](https://developer.android.com/training/data-storage/room) (Apache-2.0 License).
* Build tool by [Gradle](https://gradle.org) (Apache-2.0 License).
* Camera framework by [CameraX](https://developer.android.com/training/camerax) (Apache-2.0 License).
* Image loader by [Coil 3](https://coil-kt.github.io/coil/) (Apache-2.0 License).
* HTTP client by [OkHttp](https://square.github.io/okhttp/) (Apache-2.0 License).
* Serialization engine by [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) (Apache-2.0 License).
* Settings storage by [Jetpack DataStore](https://developer.android.com/topic/libraries/architecture/datastore) (Apache-2.0 License).
* Multimodal AI providers by [Google Gemini](https://ai.google.dev) (Google APIs Terms), [Anthropic Claude](https://www.anthropic.com) (Anthropic Terms of Service), and [OpenAI ChatGPT](https://openai.com) (OpenAI Terms of Use).