plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase config is only present once the Firebase project exists; builds work without it.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "org.kagaz.scanner"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.navgurukul.kagaz"
        minSdk = 26
        targetSdk = 36
        // CI passes -PversionCode=<run number>; local builds default to 1.
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "1.7.3"
    }

    // Upload key comes from environment variables (CI secrets) or ~/.gradle/gradle.properties.
    // Without it, release builds fall back to the debug key so they still install for testing.
    val uploadStore = (System.getenv("KAGAZ_KEYSTORE") ?: project.findProperty("kagaz.keystore") as String?)
        ?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (uploadStore != null) create("upload") {
            storeFile = uploadStore
            storePassword = System.getenv("KAGAZ_KEYSTORE_PASSWORD") ?: project.findProperty("kagaz.keystorePassword") as String?
            keyAlias = System.getenv("KAGAZ_KEY_ALIAS") ?: project.findProperty("kagaz.keyAlias") as String? ?: "upload"
            keyPassword = System.getenv("KAGAZ_KEY_PASSWORD") ?: project.findProperty("kagaz.keyPassword") as String?
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // Robolectric runs the app's screens as plain unit tests, with no emulator (LaunchSmokeTest).
    testOptions { unitTests.isIncludeAndroidResources = true }
    androidResources { generateLocaleConfig = true } // lists our languages in the phone's App languages setting
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1") // LaunchSmokeTest: opens the first screen without an emulator
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // On-device ML Kit (Google Play services). No server, no account, free.
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1") // models managed by Play services, run offline
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-chinese:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-japanese:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.1")
    implementation("com.google.android.gms:play-services-base:18.5.0") // ModuleInstall API
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.zxing:core:3.5.3") // QR generation, pure Java, offline
}

tasks.withType<Test>().configureEach {
    // Lets the PDF/Word unit tests drop sample files for manual checking.
    System.getenv("KAGAZ_TEST_OUT")?.let { systemProperty("kagaz.testOut", it) }
}
