import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
    android {
        namespace = "io.github.ahmadrahahleh.pdf.catalog.shared"
        compileSdk = 37
        minSdk = if (providers.gradleProperty("pdfxJetpackViewer").orNull == "false") 23 else 31
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies {
            implementation(project(":pdf-compose"))
            implementation(project(":pdf-material3"))
            implementation(project(":pdf-testing"))
            implementation(project(":pdf-network"))
            implementation(project(":pdf-platform-viewer"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.compose.runtime.mpp)
            implementation(libs.compose.foundation.mpp)
            implementation(libs.compose.ui.mpp)
            implementation(libs.compose.material3.mpp)
            implementation(libs.jetbrains.navigation3.ui)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(project(":pdf-renderer"))
            implementation(project(":pdf-renderer-pdfbox"))
        }
        iosMain.dependencies { implementation(project(":pdf-renderer-ios")) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }

    // Xcode's Embed Frameworks phase calls embedAndSignAppleFrameworkForXcode.
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "PdfXCatalogShared"
            isStatic = true
        }
    }
}
