package io.github.professorengineergit.tentako.core

import java.net.URI

/**
 * Which GitHub the active account lives on: github.com or a GitHub Enterprise Server. Everything that builds
 * a web or API address reads it from here, so a server account works the same as a github.com one.
 */
object Hosts {
    const val DOTCOM_WEB = "https://github.com"
    const val DOTCOM_API = "https://api.github.com"

    @Volatile var web: String = DOTCOM_WEB
        private set
    @Volatile var api: String = DOTCOM_API
        private set

    val enterprise: Boolean get() = web != DOTCOM_WEB
    val webHost: String get() = URI(web).host

    /** GraphQL sits next to /api/v3 on a server, not under it */
    fun graphqlFor(api: String): String = if (api.endsWith("/api/v3")) api.removeSuffix("/v3") + "/graphql" else "$api/graphql"

    /** the website that belongs to an API address */
    fun webFor(api: String): String = when {
        api == DOTCOM_API -> DOTCOM_WEB
        api.endsWith("/api/v3") -> api.removeSuffix("/api/v3")
        else -> web
    }

    fun apiFor(server: String?): String = normalize(server)?.let { "$it/api/v3" } ?: DOTCOM_API

    /** null or blank = github.com */
    fun use(server: String?) {
        val base = normalize(server)
        web = base ?: DOTCOM_WEB
        api = base?.let { "$it/api/v3" } ?: DOTCOM_API
    }

    /** "ghe.example.com", "https://ghe.example.com/" → "https://ghe.example.com"; github.com counts as none */
    fun normalize(server: String?): String? {
        val raw = server?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
        val withScheme = if ("://" in raw) raw else "https://$raw"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (uri.scheme != "https") return null
        if (host == "github.com" || host == "www.github.com" || host == "api.github.com") return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "https://$host$port"
    }

    fun isApiHost(host: String): Boolean = host == "api.github.com" || (enterprise && host == webHost)
}
