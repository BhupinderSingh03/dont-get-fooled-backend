package com.dontgetfooled.stats

import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.notify.NotificationService
import com.dontgetfooled.web.AdminWebController
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.web.servlet.HandlerInterceptor
import java.net.URI
import java.security.MessageDigest
import java.sql.Date
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

data class DayStats(val day: LocalDate, val views: Int, val visitors: Int)
data class PathViews(val path: String, val views: Int)
data class SourceViews(val source: String, val views: Int)

@Repository
class StatsRepository(private val jdbc: JdbcTemplate) {

    fun addView(day: LocalDate, path: String) {
        jdbc.update(
            """INSERT INTO page_views_daily (day, path, views) VALUES (?, ?, 1)
               ON CONFLICT (day, path) DO UPDATE SET views = page_views_daily.views + 1""",
            Date.valueOf(day), path,
        )
    }

    fun addVisitor(day: LocalDate, hash: String) {
        jdbc.update(
            "INSERT INTO visitors_daily (day, visitor_hash) VALUES (?, ?) ON CONFLICT DO NOTHING",
            Date.valueOf(day), hash,
        )
    }

    fun addSource(day: LocalDate, source: String) {
        jdbc.update(
            """INSERT INTO sources_daily (day, source, views) VALUES (?, ?, 1)
               ON CONFLICT (day, source) DO UPDATE SET views = sources_daily.views + 1""",
            Date.valueOf(day), source,
        )
    }

    fun days(from: LocalDate, to: LocalDate): List<DayStats> =
        jdbc.query(
            """SELECT d.day,
                      COALESCE((SELECT SUM(views) FROM page_views_daily p WHERE p.day = d.day), 0),
                      COALESCE((SELECT COUNT(*) FROM visitors_daily v WHERE v.day = d.day), 0)
               FROM generate_series(?::date, ?::date, interval '1 day') AS d(day)
               ORDER BY d.day DESC""",
            { rs, _ -> DayStats(rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getInt(3)) },
            Date.valueOf(from), Date.valueOf(to),
        )

    fun topPaths(from: LocalDate, to: LocalDate, prefix: String, limit: Int): List<PathViews> =
        jdbc.query(
            """SELECT path, SUM(views) AS v FROM page_views_daily
               WHERE day BETWEEN ? AND ? AND path LIKE ? GROUP BY path ORDER BY v DESC LIMIT ?""",
            { rs, _ -> PathViews(rs.getString(1), rs.getInt(2)) },
            Date.valueOf(from), Date.valueOf(to), "$prefix%", limit,
        )

    fun sources(day: LocalDate): List<SourceViews> =
        jdbc.query(
            "SELECT source, views FROM sources_daily WHERE day = ? ORDER BY views DESC",
            { rs, _ -> SourceViews(rs.getString(1), rs.getInt(2)) },
            Date.valueOf(day),
        )

    fun commentsBetween(from: Instant, to: Instant): Int =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM comments WHERE created_at >= ? AND created_at < ?",
            Int::class.java, Timestamp.from(from), Timestamp.from(to),
        ) ?: 0

    fun titles(ids: Collection<UUID>): Map<UUID, String> {
        if (ids.isEmpty()) return emptyMap()
        val placeholders = ids.joinToString(",") { "?" }
        return jdbc.query(
            "SELECT id, title FROM posts WHERE id IN ($placeholders)",
            { rs, _ -> rs.getObject(1, UUID::class.java) to rs.getString(2) },
            *ids.toTypedArray(),
        ).toMap()
    }

    /** True only for the first caller for a given day: makes sending the summary exactly-once. */
    fun claimSummary(day: LocalDate): Boolean =
        jdbc.update(
            "INSERT INTO daily_summaries (day, sent_at) VALUES (?, ?) ON CONFLICT DO NOTHING",
            Date.valueOf(day), Timestamp.from(Instant.now()),
        ) == 1

    fun deleteVisitorsBefore(day: LocalDate) {
        jdbc.update("DELETE FROM visitors_daily WHERE day < ?", Date.valueOf(day))
    }
}

/** Records page views in the background so visitors never wait for the database write. */
@Service
class PageViewService(
    private val stats: StatsRepository,
    private val props: DgfProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Async
    fun record(path: String, ip: String, userAgent: String, referer: String?, ownHost: String) {
        try {
            val day = LocalDate.now(props.stats.zone())
            stats.addView(day, path)
            stats.addVisitor(day, sha256("$day|${props.adminKey}|$ip|$userAgent"))
            sourceOf(referer, ownHost)?.let { stats.addSource(day, it) }
        } catch (e: Exception) {
            log.warn("Could not record page view: {}", e.message)
        }
    }

    private fun sourceOf(referer: String?, ownHost: String): String? {
        val host = referer?.let { runCatching { URI(it).host?.lowercase() }.getOrNull() }
            ?: return "Direct / WhatsApp / apps"
        return when {
            host == ownHost.lowercase() -> null // moving between pages on this site
            "google." in host -> "Google"
            "bing." in host || "duckduckgo." in host || "yahoo." in host -> "Other search"
            "facebook." in host || "instagram." in host || host == "l.facebook.com" -> "Facebook / Instagram"
            host == "t.co" || "twitter." in host || host == "x.com" -> "X / Twitter"
            "youtube." in host -> "YouTube"
            "linkedin." in host || host == "lnkd.in" -> "LinkedIn"
            "reddit." in host -> "Reddit"
            else -> "Other sites"
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Counts successful page loads of public pages by real browsers. */
class PageViewInterceptor(private val pageViews: PageViewService) : HandlerInterceptor {

    override fun afterCompletion(request: HttpServletRequest, response: HttpServletResponse, handler: Any, ex: Exception?) {
        if (request.method != "GET" || response.status != 200 || ex != null) return
        val userAgent = request.getHeader("User-Agent") ?: return
        if (BOTS.containsMatchIn(userAgent)) return
        if (request.getSession(false)?.getAttribute(AdminWebController.LOGGED_IN) == true) return
        pageViews.record(request.requestURI.take(300), request.remoteAddr, userAgent, request.getHeader("Referer"), request.serverName)
    }

    companion object {
        private val BOTS = Regex(
            "bot|crawl|spider|slurp|preview|facebookexternalhit|whatsapp|telegram|curl|wget|python|java/|okhttp|go-http-client|headless|lighthouse|monitor|uptime|render",
            RegexOption.IGNORE_CASE,
        )
    }
}

/**
 * Sends yesterday's numbers to Telegram once a day. On the free plan the app may be asleep
 * at the scheduled time, so it also checks at start-up: the first visit after 9:00 triggers it.
 */
@Service
class DailySummaryService(
    private val stats: StatsRepository,
    private val notifications: NotificationService,
    private val props: DgfProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val lastChecked = AtomicReference<LocalDate?>(null)

    @EventListener(ApplicationReadyEvent::class)
    fun onStartup() = sendIfDue()

    @Scheduled(initialDelay = 60_000, fixedDelay = 15 * 60_000)
    fun sendIfDue() {
        try {
            val now = ZonedDateTime.now(props.stats.summaryZone())
            if (now.toLocalTime().isBefore(props.stats.summaryTime())) return
            val day = LocalDate.now(props.stats.zone()).minusDays(1)
            if (lastChecked.get() == day) return
            if (stats.claimSummary(day)) {
                notifications.notify(buildSummary(day))
                stats.deleteVisitorsBefore(day.minusDays(2))
            }
            lastChecked.set(day)
        } catch (e: Exception) {
            log.warn("Daily summary failed: {}", e.message)
        }
    }

    fun buildSummary(day: LocalDate): String {
        val zone = props.stats.zone()
        val totals = stats.days(day, day).first()
        val top = stats.topPaths(day, day, "/posts/", 5)
        val titles = stats.titles(top.mapNotNull { postId(it.path) })
        val sources = stats.sources(day)
        val comments = stats.commentsBetween(day.atStartOfDay(zone).toInstant(), day.plusDays(1).atStartOfDay(zone).toInstant())
        val week = stats.days(day.minusDays(6), day)

        return buildString {
            append("📊 ${day.format(DateTimeFormatter.ofPattern("EEE d MMM"))}: ${totals.views} page views · ${totals.visitors} visitors")
            if (comments > 0) append(" · $comments comments")
            append("\n")
            append("Last 7 days: ${week.sumOf { it.views }} views\n")
            if (top.isNotEmpty()) {
                append("\nTop posts:\n")
                top.forEachIndexed { i, p ->
                    val title = postId(p.path)?.let { titles[it] } ?: p.path
                    append("${i + 1}. ${title.take(70)} (${p.views})\n")
                }
            }
            if (sources.isNotEmpty()) {
                append("\nArrived from: ")
                append(sources.joinToString(" · ") { "${it.source} ${it.views}" })
                append("\n")
            }
            if (totals.views == 0) append("\nNo visits recorded yet. Share a post to get started!\n")
        }
    }

    private fun postId(path: String): UUID? =
        path.removePrefix("/posts/").takeIf { it != path }?.let { runCatching { UUID.fromString(it) }.getOrNull() }
}

fun DgfProperties.Stats.zone(): ZoneId = ZoneId.of(timezone)
fun DgfProperties.Stats.summaryZone(): ZoneId = ZoneId.of(summaryTimezone)
fun DgfProperties.Stats.summaryTime(): LocalTime = LocalTime.parse(summaryAt)
