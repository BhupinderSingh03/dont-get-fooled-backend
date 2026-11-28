package com.dontgetfooled

import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.stats.DailySummaryService
import com.dontgetfooled.stats.StatsRepository
import com.dontgetfooled.stats.zone
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StatsTest {

    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var stats: StatsRepository

    @Autowired lateinit var summary: DailySummaryService

    @Autowired lateinit var props: DgfProperties

    @Autowired lateinit var jdbc: JdbcTemplate

    @BeforeEach
    fun clean() {
        jdbc.update("DELETE FROM page_views_daily")
        jdbc.update("DELETE FROM visitors_daily")
        jdbc.update("DELETE FROM sources_daily")
    }

    private fun today() = LocalDate.now(props.stats.zone())

    /** Page views are written in the background; wait briefly for them to land. */
    private fun awaitViews(expected: Int) {
        repeat(50) {
            if (stats.days(today(), today()).first().views >= expected) return
            Thread.sleep(100)
        }
    }

    @Test
    fun `counts browser visits, ignores bots, and builds a readable summary`() {
        val browser = "Mozilla/5.0 (Linux; Android 14) Chrome/130 Mobile"
        mvc.get("/") { header("User-Agent", browser); header("Referer", "https://www.google.com/") }
        mvc.get("/about") { header("User-Agent", browser) }
        mvc.get("/") { header("User-Agent", "Googlebot/2.1 (+http://www.google.com/bot.html)") }
        mvc.get("/") { header("User-Agent", "WhatsApp/2.23.20") }

        awaitViews(2)
        Thread.sleep(300) // give any (wrongly) counted bot hits time to land too
        val day = stats.days(today(), today()).first()
        assertEquals(2, day.views)
        assertEquals(1, day.visitors)
        assertTrue(stats.sources(today()).any { it.source == "Google" && it.views == 1 })

        val text = summary.buildSummary(today())
        assertTrue("2 page views · 1 visitors" in text, text)
        assertTrue("Google 1" in text, text)
    }
}
