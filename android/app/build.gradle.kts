import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun localProp(name: String, fallback: String = ""): String =
    "\"${localProperties.getProperty(name, fallback).replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "com.evgarct.form"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.evgarct.form"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Real values live in android/local.properties (gitignored), see android/local.properties.example.
        buildConfigField("String", "HERMES_URL", localProp("hermes.api.url", "https://hermes.safronov.dev/agent"))
        buildConfigField("String", "HERMES_KEY", localProp("hermes.api.key"))
        // The Hermes cron job that reads queued meal photos; the app starts it after an upload.
        buildConfigField("String", "HERMES_PHOTO_JOB_ID", localProp("hermes.photo.job.id", "72df5ed034b4"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ""
        }
        create("chiron") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".chiron"
            versionNameSuffix = "-chiron"
            matchingFallbacks += "debug"
        }
    }
    if (providers.gradleProperty("chironTests").isPresent) testBuildType = "chiron"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.08.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    // Explicit alpha override: Material 3 Expressive's public API
    // (MaterialExpressiveTheme, MotionScheme) isn't in the stable 1.4.0 line the
    // BOM tracks yet — it needs 1.5.0-alpha19+. See project memory
    // project-android-compose-bom-agp.md for context.
    implementation("androidx.compose.material3:material3:1.5.0-alpha28")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    add("chironImplementation", "androidx.compose.ui:ui-test-manifest")
    add("chironImplementation", "androidx.lifecycle:lifecycle-process:2.8.7")

    implementation("androidx.navigation:navigation-compose:2.8.5")

    // Networking & Serialization
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Images
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Barcode scanning
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.guava:guava:33.3.1-android")

    // Health Connect
    implementation("androidx.health.connect:connect-client:1.1.0")

    // Background sync
    implementation("androidx.work:work-runtime-ktx:2.11.2")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
