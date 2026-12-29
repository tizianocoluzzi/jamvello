package com.jamvello.data.remote

import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl

private const val DEFAULT_HTTP_PORT = 8000
private val PATHS = listOf("", "api/v1")
private val HOST = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?")

/** Where the Cloud API runs, for example `http://192.168.1.20:8000`. */
data class ServerAddress(val scheme: String, val host: String, val port: Int) {
    override fun toString() = "$scheme://$host:$port"

    /** Android 17 asks the user before an app may contact other devices on the same network. */
    val isOnLocalNetwork: Boolean
        get() {
            if (host == "localhost" || host.startsWith("127.")) return false
            val parts = host.split('.').map { it.toIntOrNull() }
            if (parts.size == 4 && null !in parts) {
                val (first, second) = parts.map { it!! }
                return first == 10 || first == 192 && second == 168 || first == 172 && second in 16..31 ||
                    first == 169 && second == 254 || first == 100 && second in 64..127
            }
            return '.' !in host || host.endsWith(".local")
        }

    companion object {
        /** Accepts `192.168.1.20`, `my-pc:9000` or a full address. Null when it is not an address. */
        fun parse(text: String): ServerAddress? {
            val trimmed = text.trim()
            val url = parseUrl(if ("://" in trimmed) trimmed else "http://$trimmed") ?: return null
            val isSupported = url.protocol == URLProtocol.HTTP || url.protocol == URLProtocol.HTTPS
            if (!isSupported || !HOST.matches(url.host) || url.encodedPath.trim('/') !in PATHS) return null
            if (url.user != null || url.encodedQuery.isNotEmpty() || url.encodedFragment.isNotEmpty()) return null
            val port = when {
                url.specifiedPort != 0 -> url.specifiedPort
                url.protocol == URLProtocol.HTTP -> DEFAULT_HTTP_PORT
                else -> url.protocol.defaultPort
            }
            return if (port in 1..65535) ServerAddress(url.protocol.name, url.host, port) else null
        }
    }
}
