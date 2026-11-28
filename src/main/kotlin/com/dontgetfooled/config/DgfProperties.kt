package com.dontgetfooled.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "dgf")
data class DgfProperties(
    val adminKey: String,
    /** Public address of the site, used for canonical links, share links and the sitemap. */
    val siteUrl: String,
    val ai: Ai,
    val scamCheck: ScamCheck,
    val cors: Cors,
) {
    data class Ai(
        val provider: String,
        val anthropic: Anthropic,
    )

    data class Anthropic(
        val apiKey: String = "",
        val model: String,
        val baseUrl: String,
    )

    data class ScamCheck(val rateLimitPerMinute: Int)

    data class Cors(val allowedOrigins: List<String>)
}
