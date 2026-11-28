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
    val grievance: Grievance = Grievance(),
    /** Content of Google Search Console's verification meta tag, if set. */
    val googleSiteVerification: String = "",
    val notify: Notify = Notify(),
    val stats: Stats = Stats(),
) {
    data class Stats(
        /** Days are counted in this time zone (your readers are in India). */
        val timezone: String = "Asia/Kolkata",
        /** The daily Telegram summary is sent at this local time... */
        val summaryAt: String = "09:00",
        /** ...in this time zone. */
        val summaryTimezone: String = "Europe/Berlin",
    )

    data class Notify(val telegram: Telegram = Telegram())

    data class Telegram(val botToken: String = "", val chatId: String = "")

    /** Grievance officer shown on /about (India's IT Rules expect platforms to publish one). */
    data class Grievance(val name: String = "", val email: String = "")

    data class Ai(
        val provider: String,
        val anthropic: Anthropic,
    )

    data class Anthropic(
        val apiKey: String = "",
        val model: String,
        val baseUrl: String,
    )

    data class ScamCheck(
        val rateLimitPerMinute: Int,
        /** Off for now: the keyword-only checker is too easy to fool. Turn on with SCAM_CHECK_ENABLED=true. */
        val enabled: Boolean = false,
    )

    data class Cors(val allowedOrigins: List<String>)
}
