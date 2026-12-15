package io.github.ahmadrahahleh.pdf.network
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
public actual fun createPdfHttpClient(): HttpClient = HttpClient(Darwin) { configurePdfTransport() }
