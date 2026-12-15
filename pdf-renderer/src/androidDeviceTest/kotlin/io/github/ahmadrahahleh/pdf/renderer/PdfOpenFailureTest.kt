package io.github.ahmadrahahleh.pdf.renderer

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Device checks for renderer error mapping without leaving an opened document behind. */
@RunWith(AndroidJUnit4::class)
class PdfOpenFailureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val arguments get() = InstrumentationRegistry.getArguments()

    @Test
    fun corruptPdf_reportsInvalidDocument() = runBlocking {
        val error = openFailure(fixture("pdfFixturePath"))

        assertTrue("Expected InvalidDocument, but was $error", error is PdfException.InvalidDocument)
    }

    @Test
    fun protectedPdf_reportsTheExpectedCapabilityState() = runBlocking {
        val error = openFailure(fixture("passwordFixturePath"))

        val expected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            PdfException.PasswordRequired::class.java
        } else {
            PdfException.UnsupportedFeature::class.java
        }
        assertTrue("Expected ${expected.simpleName}, but was $error", expected.isInstance(error))
    }

    private suspend fun openFailure(file: File): Throwable? = runCatching {
        AndroidPdfRenderEngine(context).open(PdfDocumentSource.File(file))
    }.exceptionOrNull()

    private fun fixture(argument: String): File {
        val path = checkNotNull(arguments.getString(argument)) {
            "$argument must reference a readable local PDF fixture."
        }
        return File(path).also { file ->
            check(file.isFile && file.canRead()) { "$argument is not readable: $path" }
        }
    }
}
