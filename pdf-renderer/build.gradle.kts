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
        namespace = "io.github.ahmadrahahleh.pdf.renderer"
        compileSdk = 37
        minSdk = 23
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTestBuilder {}
        withDeviceTestBuilder { sourceSetTreeName = "test" }
    }
    sourceSets {
        androidMain.dependencies {
            api(project(":pdf-core"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.androidx.annotation)
        }
        getByName("androidDeviceTest") { dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.ext.junit)
            implementation(kotlin("test-junit"))
        } }
        getByName("androidHostTest") { dependencies { implementation(kotlin("test-junit")); implementation(libs.kotlinx.coroutines.test) } }
    }
}

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Native Android PdfRenderer backend for PdfX.")
    }
}
