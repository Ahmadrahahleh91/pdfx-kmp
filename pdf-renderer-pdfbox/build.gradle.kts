import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.maven.publish)
    alias(libs.plugins.dokka)
}
kotlin {
    jvmToolchain(17)
    android {
        namespace = "io.github.ahmadrahahleh.pdf.renderer.pdfbox"
        compileSdk = 37
        minSdk = 23
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withDeviceTestBuilder { sourceSetTreeName = "test" }
    }
    sourceSets {
        getByName("androidDeviceTest") { dependencies {
            implementation(project(":pdf-testing"))
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.ext.junit)
            implementation(kotlin("test-junit"))
        } }
        androidMain.dependencies {
            api(project(":pdf-core"))
            implementation(project(":pdf-renderer"))
            implementation(libs.pdfbox.android)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Optional Android PDFBox rendering backend for PdfX.")
    }
}
