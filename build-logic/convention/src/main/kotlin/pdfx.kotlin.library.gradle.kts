plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
    explicitApi()
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
