import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.maven.publish)
    alias(libs.plugins.dokka)
}
kotlin {
    jvmToolchain(17)
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":pdf-testing"))
        }
        commonMain.dependencies {
            api(project(":pdf-core"))
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Core Graphics and PDFKit rendering backend for PdfX.")
    }
}
