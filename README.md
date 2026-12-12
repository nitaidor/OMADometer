<h1><img src="assets/icon.svg" alt="OMADometer" width="32" height="32" align="absmiddle"> OMADometer</h1>

A native Android diet tracker, fasting timer, and OMAD companion powered by AI (Gemini, Claude, ChatGPT), Jetpack Compose, and an offline ratio engine.

## About The Project

Tracking meals and sticking to an intermittent fasting or One Meal A Day (OMAD) protocol requires consistency, portion awareness, and schedule discipline. However, most diet tracking apps are burdened by intrusive paywalls, cluttered food databases, and tedious manual entry.

**OMADometer** is a nutrition tracker built specifically for fasting and OMAD protocols. It pairs multimodal AI meal scanning with a local portion-ratio engine and a persistent personal food chart:

- **Effortless Logging:** Snap a photo or type what you ate in plain text to detect foods, portions, calories, and macronutrients in seconds.
- **Zero-Lag Portion Scaling:** Toggle between household friendly units (spoons, slices, cups) and exact weights (grams, ml) with instant local recalculation, with no extra API requests required.
- **Privacy & Ownership:** Your logs, photos, and encrypted API keys stay on your device with no remote database tracking.

## Key Features

* **Multimodal AI Meal Scanning & Context Notes:** Snap a photo of your plate or import an image from your gallery, review it with optional context notes for the AI (e.g., `"Didn't eat the chicken skin"`, `"Cooked in 1 tbsp olive oil"`), and automatically detect distinct foods, portions, calories, and macronutrients ($P / C / F$). You can also **Retry Analysis with Additional Context** before saving while keeping manually added or saved-chart items intact.
* **Natural Language Batch Logging:** Enter meals in plain text (e.g., `"four boiled eggs, 150g steak, cooked rice"`). The parser recognizes spelled-out numbers, fractions, and metric weights in a single batch lookup.
* **Persistent Food Conversion Chart:** Automatically builds a standardized conversion chart as you log. Existing items are protected from AI overwrites, and saved ratios can be searched, customized, and deleted individually or via multi-select batch deletion.
* **Fast-Path Offline Logging:** Browse and stage items directly from your saved conversion chart. Logging familiar meals bypasses AI requests entirely for instant, zero-token entry.
* **Local Portion Ratio Engine:** Seamlessly flip between **Friendly Units** and **Detailed Units**. Adjusting quantities recalculates calories and macros locally with zero floating-point drift.
* **Activity, Burned & Net Calories:** Manually log workouts or active calories burned and track Food Eaten, Calories Burned, and Net Calories side by side.
* **Weight Loss Tracker, BMI & Automatic AI Targets:** Log weigh-ins with automatic BMI calculation, view a monthly weight chart and averages, and optionally let your active AI calculate daily intake and burn targets from your body profile.
* **Fasting & OMAD Window Timer:** Configure single daily OMAD meal times or flexible eating windows with customizable advance notifications ($5$ to $60$ minutes prior) and a daily weigh-in reminder.
* **24-Hour Timeline & Calendar:** Review your meals and activities on an hour-by-hour vertical timeline with daily summaries and photo thumbnails. Past days preserve immutable snapshots of their active schedules and daily targets.
* **Home Screen Widgets:** Five device-theme-aware home screen widgets (**Nutrition Summary** (3×2–4×2), **Calories & Net** (2×1–4×1), **Fasting Timer** (2×1), **Calories & Fasting** (4×1), and **Weight & Goal** (2×1–4×1)) with synchronized updates.
* **Encrypted Multi-Provider API Key Manager:** Securely store multiple Gemini, Claude, and ChatGPT API keys encrypted on-device with live connection testing (`Valid`, `Invalid`, `Rate Limited`).
* **Personalized Dashboard & Display:** Set custom calorie and macro goals, toggle dashboard metric visibility, choose $12$h/$24$h clock and date formats, and switch between System, Light, and Dark themes.

## Installation

### Option 1: Download Pre-Built APK
Download the latest installable APK directly from the [Releases page](https://github.com/nitaidor/OMADometer/releases/latest).

### Option 2: Build from Source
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
   .\gradlew.bat assembleDebug  # Windows
   ./gradlew assembleDebug      # Linux / macOS
   ```
The compiled APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Usage (Development & Testing)

* **Install and run on a connected device/emulator:**
  ```bash
  ./gradlew installDebug
  adb shell am start -n com.omadometer.app/.MainActivity
  ```
* **Run local unit tests:**
  ```bash
  ./gradlew testDebugUnitTest
  ```
* **Run instrumented UI & database tests:**
  ```bash
  ./gradlew connectedDebugAndroidTest
  ```
* **Release Builds & Emulator Launch:**

   **Note:** Building a release-signed APK requires a private `omadometer-release.jks` keystore file in the project root, which is excluded from Git for security. If you cloned this repository, generate your own keystore once before running the release commands below (or use `installDebug` above for standard debug testing):
  ```
  keytool -genkey -v -keystore omadometer-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias omadometer
  ```
  *(If you run `./gradlew assembleRelease` without a keystore configured, Gradle falls back to debug signing.)*

  * **Build the signed release APK:**
    ```powershell
    # Windows
    $pw = Read-Host "Keystore password (hidden)" -AsSecureString
    $plainPw = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($pw))
    $env:SIGNING_KEYSTORE_PATH = (Resolve-Path "omadometer-release.jks").Path
    $env:SIGNING_KEYSTORE_PASSWORD = $plainPw
    $env:SIGNING_KEY_ALIAS = "omadometer"
    $env:SIGNING_KEY_PASSWORD = $plainPw
    .\gradlew.bat assembleRelease
    ```
    ```bash
    # Linux / macOS
    SIGNING_KEYSTORE_PATH="$(pwd)/omadometer-release.jks" \
    SIGNING_KEYSTORE_PASSWORD="your-password" \
    SIGNING_KEY_ALIAS="omadometer" \
    SIGNING_KEY_PASSWORD="your-password" \
    ./gradlew assembleRelease
    ```
    The signed APK will be generated at `app/build/outputs/apk/release/app-release.apk`.

  * **Build, sign, and launch on the Windows `medium_phone` emulator:**
    ```powershell
    .\run-emulator.bat
    ```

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