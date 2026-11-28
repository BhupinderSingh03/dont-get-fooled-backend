package com.dontgetfooled

import com.dontgetfooled.post.PostRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {

    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var mapper: ObjectMapper

    @Autowired lateinit var repository: PostRepository

    @BeforeEach
    fun clean() = repository.deleteAll()

    private fun submit(body: Map<String, Any?>): JsonNode {
        val result = mvc.post("/api/posts") {
            contentType = MediaType.APPLICATION_JSON
            content = mapper.writeValueAsString(body)
        }.andExpect { status { isCreated() } }.andReturn()
        return mapper.readTree(result.response.contentAsString)
    }

    private val kycPost = mapOf(
        "title" to "How fake KYC update calls empty your account",
        "category" to "ONLINE_SCAMS",
        "claimLabel" to "EXPERIENCE",
        "theTrick" to "A caller says your KYC has expired and sends a link to update it.",
        "whyItWorks" to "Fear of a blocked account makes people act fast.",
        "protectionSteps" to listOf("Never update KYC through links", "Call your bank's official number"),
        "writerBadge" to "Bank employee, 8 yrs",
    )

    @Test
    fun `experience post with protection steps is published and listed`() {
        val response = submit(kycPost)
        assertEquals("PUBLISHED", response["status"].asText())

        mvc.get("/api/posts?category=ONLINE_SCAMS").andExpect {
            status { isOk() }
            jsonPath("$.totalItems") { value(1) }
            jsonPath("$.items[0].title") { value(kycPost["title"]) }
            jsonPath("$.items[0].protectionSteps.length()") { value(2) }
        }
    }

    @Test
    fun `fact post without a source needs changes and is not public`() {
        val response = submit(kycPost + ("claimLabel" to "FACT"))
        assertEquals("NEEDS_CHANGES", response["status"].asText())

        mvc.get("/api/posts/${response["id"].asText()}").andExpect { status { isNotFound() } }
    }

    @Test
    fun `government post waits for a moderator, who can approve it`() {
        val id = submit(kycPost + ("category" to "GOVERNMENT"))
            .also { assertEquals("PENDING_REVIEW", it["status"].asText()) }["id"].asText()

        mvc.get("/api/admin/posts/review-queue").andExpect { status { isUnauthorized() } }
        mvc.get("/api/admin/posts/review-queue") { header("X-Admin-Key", "test-admin-key") }.andExpect {
            status { isOk() }
            jsonPath("$.items[0].post.id") { value(id) }
        }
        mvc.post("/api/admin/posts/$id/approve") { header("X-Admin-Key", "test-admin-key") }
            .andExpect { jsonPath("$.status") { value("PUBLISHED") } }
        mvc.get("/api/posts/$id").andExpect { status { isOk() } }
    }

    @Test
    fun `votes increase counters`() {
        val id = submit(kycPost)["id"].asText()
        repeat(2) {
            mvc.post("/api/posts/$id/votes") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"type":"SEEN_TOO"}"""
            }.andExpect { status { isNoContent() } }
        }
        mvc.get("/api/posts/$id").andExpect { jsonPath("$.seenTooCount") { value(2) } }
    }

    @Test
    fun `invalid submission is rejected with a clear message`() {
        mvc.post("/api/posts") {
            contentType = MediaType.APPLICATION_JSON
            content = mapper.writeValueAsString(kycPost + ("title" to "") + ("evidenceLinks" to listOf("not-a-link")))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.detail") { exists() }
        }
    }

    @Test
    fun `scam checker flags a KYC scam and links related posts, then rate limits`() {
        submit(kycPost)
        val scam = """{"message":"Dear customer your KYC is expired, account will be blocked today. Click link to update"}"""

        mvc.post("/api/scam-check") {
            contentType = MediaType.APPLICATION_JSON
            content = scam
        }.andExpect {
            status { isOk() }
            jsonPath("$.verdict") { value("LIKELY_SCAM") }
            jsonPath("$.relatedPosts[0].title") { value(kycPost["title"]) }
        }
        repeat(2) {
            mvc.post("/api/scam-check") { contentType = MediaType.APPLICATION_JSON; content = scam }
        }
        mvc.post("/api/scam-check") { contentType = MediaType.APPLICATION_JSON; content = scam }
            .andExpect { status { isTooManyRequests() } }
    }
}
