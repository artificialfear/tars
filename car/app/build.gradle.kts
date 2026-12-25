plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing works as in watch/: the TARS key if the repo has it, else the fixed debug key the watch app uses.
val ksPath: String? = System.getenv("TARS_KEYSTORE")
val ksPass: String? = System.getenv("TARS_KEYSTORE_PASS")
val hasKey = !ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && file(ksPath!!).exists()

android {
    namespace = "com.artificialfear.tars.car"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.artificialfear.tars.car"
        minSdk = 29
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("../../watch/app/debug.keystore")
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

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media:media:1.7.0")
    implementation("com.google.guava:guava:33.3.1-android")

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.2.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
