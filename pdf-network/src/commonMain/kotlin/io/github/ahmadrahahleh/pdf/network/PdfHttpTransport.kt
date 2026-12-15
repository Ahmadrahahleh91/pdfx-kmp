package io.github.ahmadrahahleh.pdf.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout

/** Caller owns this client. No redirects are followed, including cross-origin credential forwarding. */
public expect fun createPdfHttpClient(): HttpClient
internal fun HttpClientConfig<*>.configurePdfTransport() {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) { requestTimeoutMillis = 120_000; connectTimeoutMillis = 15_000; socketTimeoutMillis = 30_000 }
}
