pluginManagement {
    includeBuild("build-logic/convention")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "pdfx-kmp"
include(":pdf-core")
include(":pdf-renderer")
include(":pdf-renderer-ios")
include(":pdf-renderer-pdfbox")
include(":pdf-network")
include(":pdf-compose")
include(":pdf-material3")
include(":pdf-testing")
include(":pdf-compose-testing")
include(":samples:catalog")
include(":samples:catalog:shared")

include(":pdf-platform-viewer")
