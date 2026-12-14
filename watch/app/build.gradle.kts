plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing: if the build has a keystore (TARS_KEYSTORE + TARS_KEYSTORE_PASS, from GitHub secrets), every
// build is signed with the same key, so new versions install over old ones. Without it, the debug key
// is used, and updating means uninstalling first.
val ksPath: String? = System.getenv("TARS_KEYSTORE")
val ksPass: String? = System.getenv("TARS_KEYSTORE_PASS")
val hasKey = !ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && file(ksPath!!).exists()

android {
    namespace = "com.artificialfear.tars.watch"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.artificialfear.tars.watch"
        minSdk = 30
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    signingConfigs {
        // A fixed debug key kept in the repo (Android's standard public password), so every CI build is
        // signed the same way and updates install over the old app without an uninstall.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasKey) {
            create("tars") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = "tars"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (hasKey) signingConfigs.getByName("tars") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.wear:wear-input:1.1.0")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.wear.tiles:tiles:1.4.0")
    implementation("androidx.wear.protolayout:protolayout:1.2.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
}
