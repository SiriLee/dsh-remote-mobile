package dev.slev.dshremote

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Parsing and normalization helpers for user-entered DSH addresses.
 *
 * Only HTTP(S) URLs are accepted. A shorthand input without a scheme (for
 * example `192.168.1.108:8080`) is assumed to be plain HTTP; when its port is
 * also omitted, the DSH default port 3080 is used. Any port number is allowed;
 * reachability is controlled by the network and the host firewall.
 */
object UrlTools {
    private const val DEFAULT_DSH_PORT = 3080
    private val schemePattern = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    data class Target(val baseUrl: String, val openUrl: String)

    fun parseInput(raw: String): Target? = parse(raw, requireScheme = false)

    /** Parses a URL decoded from a QR code. The QR code must contain a scheme. */
    fun parseScannedUrl(raw: String): Target? = parse(raw, requireScheme = true)

    private fun parse(raw: String, requireScheme: Boolean): Target? {
        val text = raw.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null

        val hasScheme = schemePattern.containsMatchIn(text)
        if (requireScheme && !hasScheme) return null

        val candidate = if (hasScheme) text else "http://$text"
        val uri = try {
            URI(candidate)
        } catch (_: URISyntaxException) {
            return null
        }

        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.rawUserInfo != null) return null

        val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null
        var port = uri.port
        if (port !in -1..65535) return null
        if (uri.rawAuthority?.endsWith(":") == true) return null
        if (port == -1 && !hasScheme) port = DEFAULT_DSH_PORT

        val defaultPort = if (scheme == "https") 443 else 80
        val normalizedPort = if (port == defaultPort) -1 else port
        val hostPart = when {
            host.startsWith("[") && host.endsWith("]") -> host
            host.contains(':') -> "[$host]"
            else -> host
        }
        val hostAndPort = if (normalizedPort == -1) hostPart else "$hostPart:$normalizedPort"

        val rawPath = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
        val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        val basePath = if (path.endsWith("/")) path else "$path/"
        val baseUrl = "$scheme://$hostAndPort$basePath"

        val openUrl = buildString {
            append(scheme).append("://").append(hostAndPort).append(path)
            uri.rawQuery?.let { append('?').append(it) }
            uri.rawFragment?.let { append('#').append(it) }
        }
        return Target(baseUrl = baseUrl, openUrl = openUrl)
    }

    fun isHttpUrl(url: String): Boolean {
        val uri = parseUri(url) ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US)
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }

    fun isSameOrigin(baseUrl: String, otherUrl: String): Boolean {
        val base = parseUri(baseUrl) ?: return false
        val other = parseUri(otherUrl) ?: return false
        val baseScheme = base.scheme?.lowercase(Locale.US) ?: return false
        val otherScheme = other.scheme?.lowercase(Locale.US) ?: return false
        if (baseScheme != otherScheme) return false
        if (baseScheme != "http" && baseScheme != "https") return false
        val baseHost = base.host?.lowercase(Locale.US) ?: return false
        val otherHost = other.host?.lowercase(Locale.US) ?: return false
        return baseHost == otherHost && effectivePort(base) == effectivePort(other)
    }

    /** Returns the serialized origin (`scheme://host[:port]`) for origin-rule APIs. */
    fun origin(url: String): String? {
        val uri = parseUri(url) ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null
        val hostPart = when {
            host.startsWith("[") && host.endsWith("]") -> host
            host.contains(':') -> "[$host]"
            else -> host
        }
        val port = effectivePort(uri)
        val defaultPort = if (scheme == "https") 443 else 80
        return if (port == defaultPort) "$scheme://$hostPart" else "$scheme://$hostPart:$port"
    }

    /** Returns `host:port/path` without the scheme or trailing slash, for display. */
    fun displayHost(url: String): String {
        val uri = parseUri(url) ?: return url
        val authority = uri.rawAuthority ?: return url
        val path = uri.rawPath.orEmpty().trimEnd('/')
        return if (path.isEmpty()) authority else authority + path
    }

    private fun parseUri(value: String): URI? = try {
        URI(value)
    } catch (_: URISyntaxException) {
        null
    }

    private fun effectivePort(uri: URI): Int {
        if (uri.port != -1) return uri.port
        return if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
    }
}
