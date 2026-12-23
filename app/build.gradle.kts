import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Secrets live in local.properties (not committed) or in environment variables (CI).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(name: String): String =
    (localProps.getProperty(name) ?: System.getenv(name) ?: "").replace("\"", "")

android {
    namespace = "com.theftalert.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.theftalert.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        // Google Safe Browsing (or Web Risk) API key. Empty = on-device checks only.
        buildConfigField("String", "SAFE_BROWSING_API_KEY", "\"${secret("SAFE_BROWSING_API_KEY")}\"")
        // Base URL of the community report server in /server, e.g. https://reports.example.com
        // Empty = reports stay on this phone only.
        buildConfigField("String", "COMMUNITY_API_URL", "\"${secret("COMMUNITY_API_URL")}\"")
    }

    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Debug-signed so the CI build installs straight away. Use your own key before publishing.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
