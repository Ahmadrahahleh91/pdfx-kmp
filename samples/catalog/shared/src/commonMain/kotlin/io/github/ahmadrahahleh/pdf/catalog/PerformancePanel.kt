package io.github.ahmadrahahleh.pdf.catalog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ahmadrahahleh.pdf.compose.PdfRenderDiagnostics
import io.github.ahmadrahahleh.pdf.network.PdfCacheMetrics

/** Frame-clock callbacks are a responsiveness proxy, not presented-GPU FPS. */
@Composable internal fun PerformancePanel(render:PdfRenderDiagnostics,rasterBytes:Long,cache:PdfCacheMetrics,native:Boolean,modifier:Modifier=Modifier) {
    var measuring by remember { mutableStateOf(false) }; var report by remember { mutableStateOf("Not measured") }
    LaunchedEffect(measuring) {
        if(!measuring)return@LaunchedEffect
        val start=withFrameNanos{it};var previous=start;var frames=0;var longest=0L
        while(true){val current=withFrameNanos{it};frames++;longest=maxOf(longest,current-previous);previous=current;if(current-start>=5_000_000_000L){report="${(frames*1_000_000_000.0/(current-start)).toInt()} callbacks/s · longest ${longest/1_000_000} ms";measuring=false;break}}
    }
    Card(modifier){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("Live diagnostics",style=MaterialTheme.typography.titleMedium)
        Text(if(native) "Platform owns raster memory" else "L1 ${render.memoryCacheBytes/1024} KB · ${render.memoryHits} hits / ${render.memoryMisses} misses",style=MaterialTheme.typography.bodySmall)
        Text("L2 ${rasterBytes/1024} KB · ${render.diskHits} hits; rendered ${render.renderCount}",style=MaterialTheme.typography.bodySmall)
        Text("L3 ${cache.bytes/1024} KB · ${cache.hits} hits / ${cache.misses} misses",style=MaterialTheme.typography.bodySmall)
        Text(report,style=MaterialTheme.typography.bodySmall)
        TextButton(onClick={measuring=!measuring;report=if(measuring)"Measuring for 5 seconds — scroll or zoom" else "Cancelled"}){Text(if(measuring)"Stop measurement" else "Measure frame callbacks")}
    }}
}
