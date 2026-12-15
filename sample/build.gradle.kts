plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.ahmadrahahleh.pdf.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.ahmadrahahleh.pdf.sample"
        minSdk = 21
        targetSdk = 35
        versionCode = 1
        versionName = "0.3.0-SNAPSHOT"
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        getByName("release") {
            // The standalone sample is only a Macrobenchmark target; a debug key keeps local
            // device installation simple while remaining non-debuggable.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":pdf-compose"))
    implementation(project(":pdf-network"))
    implementation(project(":pdf-renderer"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
}
