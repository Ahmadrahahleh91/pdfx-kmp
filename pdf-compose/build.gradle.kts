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
        namespace = "io.github.ahmadrahahleh.pdf.compose"
        compileSdk = 37
        minSdk = 23
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTestBuilder {}
    }
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":pdf-core"))
            api(libs.okio.core)
            api(libs.compose.runtime.mpp)
            api(libs.compose.ui.mpp)
            implementation(libs.compose.foundation.mpp)
            implementation(libs.compose.runtime.saveable.mpp)
            implementation(libs.compose.resources.mpp)
            implementation(libs.kotlinx.coroutines.core)
        }
        androidMain.dependencies {
            implementation(project(":pdf-renderer"))
        }
        iosMain.dependencies {
            implementation(project(":pdf-renderer-ios"))
        }
        getByName("androidHostTest") { dependencies { implementation(kotlin("test-junit")); implementation(libs.kotlinx.coroutines.test) } }
    }
}
compose.resources { packageOfResClass = "io.github.ahmadrahahleh.pdf.compose.resources" }

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Compose Multiplatform PDF viewer for Android and iOS.")
    }
}
