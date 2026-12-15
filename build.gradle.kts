import org.gradle.api.credentials.HttpHeaderCredentials
import org.gradle.api.publish.PublishingExtension
import org.gradle.authentication.http.HttpHeaderAuthentication

plugins {
    base
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.dokka) apply false
    alias(libs.plugins.spotless)
}


// Set coordinates before the publishing plugin finalizes them.
val pdfxGroup = providers.gradleProperty("GROUP").get()
val pdfxVersion = providers.gradleProperty("VERSION_NAME").get()

allprojects {
    group = pdfxGroup
    version = pdfxVersion
}


val gitLabProjectId = providers.gradleProperty("gitLabMavenProjectId")
if (gitLabProjectId.isPresent) {
    val projectId = gitLabProjectId.get()
    require(projectId.matches(Regex("[0-9]+"))) { "gitLabMavenProjectId must be a numeric project ID." }
    subprojects {
        pluginManager.withPlugin("com.vanniktech.maven.publish") {
            extensions.configure<PublishingExtension> {
                repositories {
                    maven {
                        name = "GitLab"
                        url = uri("https://gitlab.com/api/v4/projects/$projectId/packages/maven")
                        credentials(HttpHeaderCredentials::class) {
                            name = "Deploy-Token"
                            value = providers.gradleProperty("gitLabMavenToken").orNull
                        }
                        authentication {
                            create<HttpHeaderAuthentication>("header")
                        }
                    }
                }
            }
        }
    }
}

spotless {
    kotlin {
        target("**/*.kt")
        targetExclude("**/build", "**/build/**", "**/.gradle", "**/.gradle/**")
        ktfmt("0.64").kotlinlangStyle()
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build", "**/build/**", "**/.gradle", "**/.gradle/**")
        ktfmt("0.64").kotlinlangStyle()
    }
    format("text") {
        target("**/*.md", "**/*.yml", "**/*.yaml", "**/*.toml", "**/*.properties")
        targetExclude("**/build", "**/build/**", "**/.gradle", "**/.gradle/**")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

tasks.register("verifyDocumentation") { dependsOn(":pdf-core:dokkaGenerate", ":pdf-renderer:dokkaGenerate", ":pdf-renderer-ios:dokkaGenerate", ":pdf-renderer-pdfbox:dokkaGenerate", ":pdf-network:dokkaGenerate", ":pdf-compose:dokkaGenerate", ":pdf-material3:dokkaGenerate", ":pdf-testing:dokkaGenerate", ":pdf-compose-testing:dokkaGenerate") }
