plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The dictionary database and audio are generated, not checked in. See README: tools/download.sh, then tools/build_assets.py.
for (generated in listOf("src/main/assets/chinese.db", "src/main/assets/audio")) {
    if (!file(generated).exists()) {
        throw GradleException("Missing app/$generated. Run tools/download.sh and then python3 -I tools/build_assets.py first.")
    }
}

android {
    namespace = "io.github.chinesestudy"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.chinesestudy"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Debug-signed so the release APK can be sideloaded as-is.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    androidResources {
        // Recordings are played straight from the APK, which needs them stored uncompressed.
        noCompress += "mp3"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // AndroidX and Kotlin only: no Google Play Services, Firebase, ML Kit, analytics or crash reporting.
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
