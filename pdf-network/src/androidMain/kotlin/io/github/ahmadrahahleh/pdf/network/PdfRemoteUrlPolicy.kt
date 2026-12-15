package io.github.ahmadrahahleh.pdf.network

import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

internal object PdfRemoteUrlPolicy {
    fun initialUrl(source: PdfDocumentSource.Url, config: PdfNetworkConfig): URL =
        parseUrl(source.url).also { url -> validateScheme(url, config) }

    fun redirect(
        current: URL,
        location: String,
        headers: Map<String, String>,
        config: PdfNetworkConfig,
    ): PdfRemoteRedirect {
        val destination = URL(current, location).also { url -> validateScheme(url, config) }
        val crossOrigin = !current.hasSameOrigin(destination)
        require(!crossOrigin || config.allowCrossOriginRedirects) {
            "Cross-origin redirects are disabled by PdfNetworkConfig."
        }
        return PdfRemoteRedirect(
            url = destination,
            headers = if (crossOrigin) headers.withoutSensitiveHeaders() else headers,
        )
    }

    fun cacheKey(source: PdfDocumentSource.Url): String {
        val canonical = buildString {
            append(source.url)
            source.headers.entries
                .sortedWith(
                    compareBy<Map.Entry<String, String>>(
                        { it.key.lowercase(Locale.ROOT) },
                        { it.key },
                    ),
                )
                .forEach { (name, value) ->
                    append('\u0000')
                    append(name.lowercase(Locale.ROOT))
                    append('\u0000')
                    append(value)
                }
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    private fun parseUrl(value: String): URL = try {
        URL(value)
    } catch (error: Throwable) {
        throw IllegalArgumentException("The remote PDF URL is invalid.", error)
    }

    private fun validateScheme(url: URL, config: PdfNetworkConfig) {
        when (url.protocol.lowercase(Locale.ROOT)) {
            "https" -> Unit
            "http" -> require(config.allowCleartextHttp) {
                "Cleartext HTTP is disabled by PdfNetworkConfig."
            }

            else -> throw IllegalArgumentException("Only HTTP(S) PDF URLs are supported.")
        }
    }

    private fun URL.hasSameOrigin(other: URL): Boolean =
        protocol.equals(other.protocol, ignoreCase = true) &&
            host.equals(other.host, ignoreCase = true) &&
            effectivePort() == other.effectivePort()

    private fun URL.effectivePort(): Int = if (port >= 0) {
        port
    } else if (protocol.equals("https", ignoreCase = true)) {
        443
    } else {
        80
    }

    private fun Map<String, String>.withoutSensitiveHeaders(): Map<String, String> = filterKeys {
        it.lowercase(Locale.ROOT) !in SENSITIVE_REDIRECT_HEADERS
    }

    private val SENSITIVE_REDIRECT_HEADERS: Set<String> = setOf(
        "authorization",
        "cookie",
        "proxy-authorization",
    )
}

internal data class PdfRemoteRedirect(
    val url: URL,
    val headers: Map<String, String>,
)
