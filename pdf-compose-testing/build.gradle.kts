import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.maven.publish)
    alias(libs.plugins.dokka)
}
kotlin {
    jvmToolchain(17)
    android {
        namespace = "io.github.ahmadrahahleh.pdf.compose.testing"
        compileSdk = 37
        minSdk = 23
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":pdf-compose"))
            api(project(":pdf-testing"))
            implementation(libs.compose.runtime.mpp)
        }
    }
}

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Viewer state snapshots and assertions for PdfX.")
    }
}
