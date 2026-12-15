plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "io.github.ahmadrahahleh.pdf.catalog"
    compileSdk = 37
    defaultConfig { applicationId = "io.github.ahmadrahahleh.pdf.catalog"; minSdk = if (providers.gradleProperty("pdfxJetpackViewer").orNull == "false") 23 else 31; targetSdk = 37; versionCode = 1; versionName = "0.13.0-alpha03" }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation(project(":samples:catalog:shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
}
