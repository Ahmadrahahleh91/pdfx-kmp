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
        namespace = "io.github.ahmadrahahleh.pdf.network"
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
            api(libs.kotlinx.coroutines.core)
            api(libs.ktor.client.core)
            api(libs.okio.core)
        }
        androidMain.dependencies { implementation(libs.ktor.client.okhttp) }
        iosMain.dependencies {
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies { implementation(kotlin("test")); implementation(libs.ktor.client.mock); implementation(libs.kotlinx.coroutines.test); implementation(libs.okio.fakefilesystem) }
        getByName("androidHostTest") { dependencies { implementation(kotlin("test-junit")); implementation(libs.kotlinx.coroutines.test) } }
    }
}

mavenPublishing {
    pom {
        name.set("PdfX: ${project.name}")
        description.set("Ktor and Okio streaming and disk caching for remote PDFs.")
    }
}
