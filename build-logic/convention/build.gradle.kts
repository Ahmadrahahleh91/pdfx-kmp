plugins {
    `kotlin-dsl`
    alias(libs.plugins.spotless)
}

group = "io.github.ahmadrahahleh91.pdfx.buildlogic"

dependencies {
    implementation(libs.android.gradle.plugin)
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.kotlin.compose.gradle.plugin)
    implementation(libs.dokka.gradle.plugin)
}

spotless {
    kotlin {
        target("src/**/*.kt")
        ktfmt("0.64").kotlinlangStyle()
    }
    kotlinGradle {
        target("*.gradle.kts", "src/**/*.gradle.kts")
        ktfmt("0.64").kotlinlangStyle()
    }
}
