package io.github.ahmadrahahleh91.pdfx.buildlogic

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Writes and compares public/protected JVM signatures for an Android release AAR. */
@CacheableTask
public abstract class AndroidApiDumpTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val aar: RegularFileProperty

    @get:OutputFile public abstract val baseline: RegularFileProperty

    @get:Input public abstract val javapExecutable: Property<String>

    @TaskAction
    public fun writeBaseline() {
        baseline.get().asFile.apply {
            parentFile.mkdirs()
            writeText(androidApiSignature(aar.get().asFile, temporaryDir, javapExecutable.get()))
        }
    }
}

/** Checks a committed Android release-AAR API signature baseline. */
@CacheableTask
public abstract class AndroidApiCheckTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val aar: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val baseline: RegularFileProperty

    @get:Input public abstract val javapExecutable: Property<String>

    @TaskAction
    public fun checkBaseline() {
        val baselineFile = baseline.get().asFile
        val actual = androidApiSignature(aar.get().asFile, temporaryDir, javapExecutable.get())
        if (actual != baselineFile.readText()) {
            throw GradleException(
                "Android API changed for $path. Run ${path.removeSuffix("Check")}Dump and review " +
                    "the baseline diff."
            )
        }
    }
}

private fun androidApiSignature(
    aar: File,
    scratchDirectory: File,
    javapExecutable: String,
): String {
    val classesJar = File(scratchDirectory, "classes.jar")
    ZipFile(aar).use { archive ->
        val entry =
            archive.getEntry("classes.jar")
                ?: throw GradleException("${aar.name} does not contain classes.jar")
        archive.getInputStream(entry).use { input -> classesJar.outputStream().use(input::copyTo) }
    }
    val classNames =
        ZipFile(classesJar).use { archive ->
            archive
                .entries()
                .asSequence()
                .filter { entry ->
                    entry.name.endsWith(".class") && !entry.name.contains("module-info")
                }
                .map { entry -> entry.name.removeSuffix(".class").replace('/', '.') }
                .sorted()
                .toList()
        }
    val output = ByteArrayOutputStream()
    val result =
        ProcessBuilder(javapExecutable, "-protected", "-s", "-classpath", classesJar.absolutePath)
            .apply { command().addAll(classNames) }
            .redirectErrorStream(true)
            .start()
            .also { process -> process.inputStream.copyTo(output) }
            .waitFor()
    check(result == 0) {
        "javap failed while inspecting ${aar.name}: ${output.toString(Charsets.UTF_8)}"
    }
    return output
        .toString(Charsets.UTF_8)
        .lineSequence()
        .filterNot { line -> line.startsWith("Compiled from ") }
        .joinToString(separator = "\n", postfix = "\n")
}
