package com.dontgetfooled.keepawake

import com.dontgetfooled.config.DgfProperties
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Render's free plan puts the site to sleep after 15 minutes without incoming requests.
 * Requesting our own public address every 10 minutes counts as incoming traffic.
 * It cannot wake a sleeping app; the next visitor (or an external pinger) does that.
 */
@Component
class KeepAwake(private val props: DgfProperties) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    @Scheduled(initialDelay = 60_000, fixedDelay = 10 * 60_000)
    fun ping() {
        // Only on a public https address: does nothing in local development and tests
        if (!props.siteUrl.startsWith("https://")) return
        try {
            // /about needs no database; the "monitor" user agent keeps it out of the visit counts
            val request = HttpRequest.newBuilder(URI.create(props.siteUrl.trimEnd('/') + "/about"))
                .header("User-Agent", "dgf-keep-awake-monitor")
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build()
            val status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
            if (status != 200) log.warn("Keep-awake ping returned HTTP {}", status)
        } catch (e: Exception) {
            log.warn("Keep-awake ping failed: {}", e.message)
        }
    }
}
