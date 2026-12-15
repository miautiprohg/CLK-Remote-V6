plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "br.clk.remote"
    compileSdk = 36

    defaultConfig {
        applicationId = "br.clk.remote"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "9.0"
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("CLK_KEYSTORE") ?: "../clk-release.jks")
            storePassword = System.getenv("CLK_STORE_PASS") ?: "clkremote"
            keyAlias = System.getenv("CLK_KEY_ALIAS") ?: "clk"
            keyPassword = System.getenv("CLK_KEY_PASS") ?: "clkremote"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
