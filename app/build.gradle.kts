import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.smartledger.k7m2qx"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val releaseKeystorePath = providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull
        ?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("KEYSTORE_PATH").orNull?.takeIf { it.isNotBlank() }
        ?: "${rootDir}/my-upload-key.jks"
      val releaseStorePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").orNull
        ?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("STORE_PASSWORD").orNull
      val releaseKeyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").orNull
        ?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
        ?: "upload"
      val releaseKeyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull
        ?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("KEY_PASSWORD").orNull
      storeFile = file(releaseKeystorePath)
      storePassword = releaseStorePassword
      keyAlias = releaseKeyAlias
      keyPassword = releaseKeyPassword
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    resources {
      excludes += setOf(
        "META-INF/DEPENDENCIES",
        "META-INF/LICENSE",
        "META-INF/LICENSE.txt",
        "META-INF/NOTICE",
        "META-INF/NOTICE.txt"
      )
    }
  }
}

val releaseKeystoreFileForValidation = file(
  providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("KEYSTORE_PATH").orNull?.takeIf { it.isNotBlank() }
    ?: "${rootDir}/my-upload-key.jks"
)
val hasReleaseStorePassword = !providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").orNull.isNullOrBlank() ||
  !providers.environmentVariable("STORE_PASSWORD").orNull.isNullOrBlank()
val hasReleaseKeyAlias = !providers.environmentVariable("RELEASE_KEY_ALIAS").orNull.isNullOrBlank() ||
  !providers.environmentVariable("KEY_ALIAS").orNull.isNullOrBlank() ||
  !providers.environmentVariable("KEYSTORE_PATH").orNull.isNullOrBlank()
val hasReleaseKeyPassword = !providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull.isNullOrBlank() ||
  !providers.environmentVariable("KEY_PASSWORD").orNull.isNullOrBlank()

tasks.matching { it.name == "validateSigningRelease" }.configureEach {
  val ksFile = releaseKeystoreFileForValidation
  val hasStorePass = hasReleaseStorePassword
  val hasAlias = hasReleaseKeyAlias
  val hasKeyPass = hasReleaseKeyPassword
  doFirst {
    val missing = buildList {
      if (!ksFile.exists() || ksFile.length() == 0L) add("RELEASE_KEYSTORE_BASE64 / RELEASE_KEYSTORE_PATH")
      if (!hasStorePass) add("RELEASE_KEYSTORE_PASSWORD")
      if (!hasAlias) add("RELEASE_KEY_ALIAS")
      if (!hasKeyPass) add("RELEASE_KEY_PASSWORD")
    }
    if (missing.isNotEmpty()) {
      throw GradleException(
        "Release signing credentials/keystore missing: ${missing.joinToString(", ")}. " +
          "Provide all 4 GitHub Actions secrets to build a signed Release APK. " +
          "Debug builds remain independent and unaffected."
      )
    }
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.jxl)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.pdfbox.android)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.androidx.biometric)
  implementation(libs.play.services.auth)
  implementation(libs.vico.compose)
  implementation(libs.vico.compose.m3)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
