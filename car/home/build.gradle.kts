plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Google Play wants an upload key of Mat's own (secrets PLAY_KEYSTORE_B64 and PLAY_KEYSTORE_PASS); it refuses the debug key.
// Without it the app still builds and is tested, but there's nothing to upload.
val ksPath: String? = System.getenv("PLAY_KEYSTORE")
val ksPass: String? = System.getenv("PLAY_KEYSTORE_PASS")
val hasKey = !ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && file(ksPath!!).exists()

android {
    namespace = "com.artificialfear.tars.home"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.artificialfear.tars.home"
        minSdk = 29
        targetSdk = 36          // Google Play asks for 36 from new apps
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
            create("play") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = "upload"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (hasKey) signingConfigs.getByName("play") else signingConfigs.getByName("debug")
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
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")

    androidTestImplementation("androidx.car.app:app-testing:1.7.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.2.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
