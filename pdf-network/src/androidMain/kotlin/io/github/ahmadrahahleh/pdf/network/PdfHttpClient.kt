package io.github.ahmadrahahleh.pdf.network
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
public actual fun createPdfHttpClient(): HttpClient = HttpClient(OkHttp) {
    configurePdfTransport()
    engine { config { followRedirects(false); followSslRedirects(false) } }
}
