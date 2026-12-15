import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.maven.publish)
    alias(libs.plugins.dokka)
}
val enableJetpackViewer = providers.gradleProperty("pdfxJetpackViewer").map { it.toBoolean() }.orElse(true).get()

kotlin {
    jvmToolchain(17)
    android {
        namespace = "io.github.ahmadrahahleh.pdf.platform"
        compileSdk = 37
        minSdk = if (enableJetpackViewer) 31 else 23
        androidResources { enable = true }
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":pdf-compose"))
            api(project(":pdf-material3"))
            api(project(":pdf-network"))
            implementation(libs.compose.material3.mpp)
            implementation(libs.compose.foundation.mpp)
            implementation(libs.compose.runtime.mpp)
            implementation(libs.compose.ui.mpp)
            implementation(libs.kotlinx.coroutines.core)
        }
        androidMain {
            kotlin.srcDir(if (enableJetpackViewer) "src/androidJetpack/kotlin" else "src/androidFallback/kotlin")
            dependencies {
                implementation(libs.androidx.appcompat)
                if (enableJetpackViewer) { implementation(libs.androidx.pdf.fragment); implementation(libs.androidx.fragment.compose) }
            }
        }
    }
}

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Optional Jetpack PDF and PDFKit viewers with a Compose fallback.")
    }
}
