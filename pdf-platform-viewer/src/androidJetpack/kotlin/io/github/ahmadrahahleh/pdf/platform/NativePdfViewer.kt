package io.github.ahmadrahahleh.pdf.platform

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.fragment.compose.AndroidFragment
import androidx.pdf.viewer.fragment.PdfViewerFragment
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.ahmadrahahleh.pdf.compose.PdfViewerConfig
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import java.io.File
import kotlinx.coroutines.*

public actual fun isPlatformPdfViewerAvailable(): Boolean = Build.VERSION.SDK_INT >= 31 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S)>=13
private fun Context.activity(): AppCompatActivity? = when(this) { is AppCompatActivity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

@Composable internal actual fun NativePdfViewer(source: PdfDocumentSource, modifier: Modifier, config: PdfViewerConfig) {
    val context=LocalContext.current
    val activity=context.activity()
    if(activity==null){Text("Native viewer requires AppCompatActivity.",modifier);return}
    var uri by remember(source){mutableStateOf<Uri?>(null)}
    var failed by remember(source){mutableStateOf(false)}
    LaunchedEffect(source) {
        var file:File?=null
        try {
            uri=withContext(Dispatchers.IO){
                if(source is PdfDocumentSource.Uri) source.uri else {
                    val dir=File(context.cacheDir,"pdfx-native").apply{mkdirs()}
                    val temp=File.createTempFile("document-",".pdf",dir);file=temp
                    val input=when(source){
                        is PdfDocumentSource.Bytes->source.bytes.inputStream()
                        is PdfDocumentSource.Path->File(source.path).inputStream()
                        is PdfDocumentSource.File->source.file.inputStream()
                        is PdfDocumentSource.Asset->context.assets.open(source.path)
                        is PdfDocumentSource.Resource->context.resources.openRawResource(source.resourceId)
                        is PdfDocumentSource.Stream->source.openStream()
                        else->error("Unsupported PDF source")
                    }
                    input.use{stream->temp.outputStream().use{out-> val buffer=ByteArray(64*1024);var total=0L;while(true){currentCoroutineContext().ensureActive();val n=stream.read(buffer);if(n<0)break;total+=n;require(total<=100L*1024*1024);out.write(buffer,0,n)}}}
                    FileProvider.getUriForFile(context,context.packageName+".pdfx.native",temp)
                }
            }
            awaitCancellation()
        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{file?.delete()}
    }
    val documentUri=uri
    if(failed){Text("Unable to open PDF",modifier);return}
    if(documentUri==null){CircularProgressIndicator();return}
    var fragment by remember(documentUri) { mutableStateOf<PdfViewerFragment?>(null) }
    Column(modifier) {
        TextButton(onClick = { fragment?.let { it.isTextSearchActive = !it.isTextSearchActive } }, enabled = fragment != null) { Text("Search") }
        key(documentUri) {
            AndroidFragment<PdfViewerFragment>(modifier=Modifier.weight(1f).fillMaxWidth(), onUpdate={
                fragment=it
                if (it.documentUri != documentUri) it.documentUri=documentUri
            })
        }
    }
}
