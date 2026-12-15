import org.gradle.api.Action
import org.gradle.api.component.SoftwareComponent
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.register

plugins {
    `maven-publish`
    signing
}

group = providers.gradleProperty("GROUP").orElse("io.github.ahmadrahahleh91").get()

version = providers.gradleProperty("VERSION_NAME").orElse("0.1.0-SNAPSHOT").get()

val sourcesJar =
    tasks.register<Jar>("sourcesJar") {
        archiveClassifier.set("sources")
        from("src/main/kotlin", "src/main/java")
    }
val dokkaJar =
    tasks.register<Jar>("dokkaJavadocJar") {
        archiveClassifier.set("javadoc")
        dependsOn("dokkaGenerate")
        from(layout.buildDirectory.dir("dokka/html"))
    }

fun MavenPublication.configurePom(includeCustomSources: Boolean) {
    if (includeCustomSources) artifact(sourcesJar)
    artifact(dokkaJar)
    pom {
        name.set(project.name)
        description.set("FormX Compose: headless form state and validation for Android.")
        url.set(
            providers
                .gradleProperty("POM_URL")
                .orElse("https://github.com/Ahmadrahahleh91/pdfx-compose")
                .get()
        )
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        scm {
            url.set(
                providers
                    .gradleProperty("POM_SCM_URL")
                    .orElse("https://github.com/Ahmadrahahleh91/pdfx-compose")
                    .get()
            )
            connection.set(
                providers
                    .gradleProperty("POM_SCM_CONNECTION")
                    .orElse("scm:git:git://github.com/Ahmadrahahleh91/pdfx-compose.git")
                    .get()
            )
            developerConnection.set(
                providers
                    .gradleProperty("POM_SCM_DEV_CONNECTION")
                    .orElse("scm:git:ssh://github.com/Ahmadrahahleh91/pdfx-compose.git")
                    .get()
            )
        }
        developers {
            developer {
                id.set(providers.gradleProperty("POM_DEVELOPER_ID").orElse("Ahmadrahahleh91").get())
                name.set(
                    providers.gradleProperty("POM_DEVELOPER_NAME").orElse("Ahmad Al-Rahahleh").get()
                )
            }
        }
    }
}

plugins.withId("java") {
    extensions.configure<PublishingExtension> {
        publications.create<MavenPublication>("release") {
            from(components.getByName("java"))
            configurePom(includeCustomSources = true)
        }
    }
}

plugins.withId("com.android.library") {
    components.all(
        Action<SoftwareComponent> {
            val component = this
            if (component.name == "release") {
                extensions.configure<PublishingExtension> {
                    publications.create<MavenPublication>("release") {
                        from(component)
                        // The Android component already carries the sources variant configured by
                        // the Android
                        // library convention; adding the custom JVM sources JAR would duplicate its
                        // classifier.
                        configurePom(includeCustomSources = false)
                    }
                }
            }
        }
    )
}

extensions.configure<PublishingExtension> {
    repositories {
        maven {
            name = "localStaging"
            url = rootProject.layout.buildDirectory.dir("staging-repository").get().asFile.toURI()
        }
    }
}

val signingKey = providers.gradleProperty("SIGNING_KEY").orNull
val signingPassword = providers.gradleProperty("SIGNING_PASSWORD").orNull

if (signingKey != null && signingPassword != null) {
    signing {
        useInMemoryPgpKeys(signingKey, signingPassword)
        sign(extensions.getByType(PublishingExtension::class).publications)
    }
}
