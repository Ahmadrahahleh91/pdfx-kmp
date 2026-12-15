plugins {
    id("pdfx.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    explicitApi()
}

android {
    buildFeatures {
        compose = true
    }
}
