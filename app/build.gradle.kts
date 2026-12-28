import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
}

android {
  namespace = "com.omadometer.app"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.omadometer.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 17
    versionName = "1.15.1"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    val localPropsText = providers.fileContents(
      rootProject.layout.projectDirectory.file("local.properties")
    ).asText.orNull
    val localProps = Properties().apply {
      if (!localPropsText.isNullOrBlank()) {
        load(localPropsText.reader())
      }
    }
    val cloudBackendUrl = (
      providers.environmentVariable("CLOUD_BACKEND_URL").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: localProps.getProperty("CLOUD_BACKEND_URL")?.trim().orEmpty()
    ).trimEnd('/')
    val escapedCloudBackendUrl = cloudBackendUrl
      .replace("\\", "\\\\")
      .replace("\"", "\\\"")
    buildConfigField("String", "CLOUD_BACKEND_URL", "\"$escapedCloudBackendUrl\"")
  }

  signingConfigs {
    create("release") {
      val envStorePath = System.getenv("SIGNING_KEYSTORE_PATH")
      val envStorePassword = System.getenv("SIGNING_KEYSTORE_PASSWORD")
      val envKeyAlias = System.getenv("SIGNING_KEY_ALIAS")
      val envKeyPassword = System.getenv("SIGNING_KEY_PASSWORD")

      if (!envStorePath.isNullOrBlank() && file(envStorePath).exists()) {
        // Used in GitHub Actions (reads key decoded from GitHub Secrets)
        storeFile = file(envStorePath)
        storePassword = envStorePassword
        keyAlias = envKeyAlias
        keyPassword = envKeyPassword
      } else if (file("omadometer-release.jks").exists()) {
        // Used locally on your PC if the file is present
        storeFile = file("omadometer-release.jks")
        storePassword = envStorePassword ?: ""
        keyAlias = envKeyAlias ?: "omadometer"
        keyPassword = envKeyPassword ?: ""
      } else {
        // Safe fallback for local debug builds
        initWith(signingConfigs.getByName("debug"))
      }
    }
  }

  flavorDimensions += "distribution"
  productFlavors {
    create("github") {
      dimension = "distribution"
      buildConfigField("boolean", "IS_PLAY_DISTRIBUTION", "false")
    }
    create("play") {
      dimension = "distribution"
      buildConfigField("boolean", "IS_PLAY_DISTRIBUTION", "true")
    }
  }

  bundle {
    language {
      enableSplit = false
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose & Material 3
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.compose.ui.tooling)

  // Room + KSP
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  // DataStore & Serialization & Networking & Background Backup
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.okhttp)
  "playImplementation"(libs.play.billing.ktx)

  // CameraX & Coil 3
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.coil3.compose)

  // Navigation 3
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Unit tests
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.androidx.room.testing)
  testImplementation(libs.okhttp.mockwebserver)

  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}