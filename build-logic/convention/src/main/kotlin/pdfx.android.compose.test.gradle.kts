import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    add("androidTestImplementation", catalog.findLibrary("androidx-activity-compose").get())
    add("androidTestImplementation", catalog.findLibrary("androidx-compose-ui-test-junit4").get())
    add("androidTestImplementation", catalog.findLibrary("androidx-test-espresso-core").get())
    add("androidTestImplementation", catalog.findLibrary("androidx-test-runner").get())
    add("debugImplementation", catalog.findLibrary("androidx-compose-ui-test-manifest").get())
}
