package com.hermes.dashboard.settings

import java.net.URI

object EndpointOrigin {
    fun normalize(input: String): Result<String> = runCatching {
        val candidate = input.trim()
        require(candidate.isNotEmpty()) { "Enter a Tailnet dashboard origin." }

        val withScheme = if (candidate.contains("://")) candidate else "https://$candidate"
        val uri = URI(withScheme)
        val scheme = uri.scheme?.lowercase()
        require(scheme == "https" || scheme == "http") {
            "The dashboard origin must use HTTPS or HTTP."
        }
        require(uri.userInfo == null) {
            "Credentials are not allowed in the dashboard origin."
        }
        require(uri.host != null) {
            "Enter a valid MagicDNS hostname or dashboard origin."
        }
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") {
            "Enter the origin only, without a path, query, or fragment."
        }
        require(uri.rawQuery == null && uri.rawFragment == null) {
            "Enter the origin only, without a path, query, or fragment."
        }

        val host = uri.host.lowercase().let { value ->
            if (':' in value) "[$value]" else value
        }
        val port = uri.port.takeIf { it >= 0 }?.let { ":$it" }.orEmpty()
        "$scheme://$host$port"
    }
}
