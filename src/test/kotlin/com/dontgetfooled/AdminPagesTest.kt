package com.dontgetfooled

import com.dontgetfooled.post.PostRepository
import com.dontgetfooled.post.PostStatus
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminPagesTest {

    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var repository: PostRepository

    @BeforeEach
    fun clean() = repository.deleteAll()

    private fun pendingGovernmentPost(): String {
        mvc.post("/write") {
            param("title", "How to file an RTI")
            param("category", "GOVERNMENT")
            param("claimLabel", "OPINION")
            param("language", "en")
            param("theTrick", "Files get stuck without records.")
            param("whyItWorks", "Nobody is accountable on paper.")
            param("protectionSteps", "File an RTI")
        }
        val post = repository.findAll().single()
        assertEquals(PostStatus.PENDING_REVIEW, post.status)
        return post.id.toString()
    }

    @Test
    fun `queue needs login, wrong key is refused, and a moderator can approve with a valid token`() {
        val id = pendingGovernmentPost()

        mvc.get("/admin").andExpect { redirectedUrl("/admin/login") }
        mvc.post("/admin/login") { param("key", "wrong") }
            .andExpect { content { string(containsString("Wrong admin key")) } }

        val login = mvc.post("/admin/login") { param("key", "test-admin-key") }
            .andExpect { redirectedUrl("/admin") }
            .andReturn()
        val session = login.request.getSession(false) as MockHttpSession
        val csrf = session.getAttribute("dgfCsrf") as String

        mvc.get("/admin") { this.session = session }
            .andExpect { content { string(containsString("How to file an RTI")) } }

        // Missing or wrong token: nothing happens
        mvc.post("/admin/posts/$id/approve") { this.session = session; param("csrf", "forged") }
            .andExpect { redirectedUrl("/admin/login") }
        assertEquals(PostStatus.PENDING_REVIEW, repository.findAll().single().status)

        mvc.post("/admin/posts/$id/approve") { this.session = session; param("csrf", csrf) }
            .andExpect { redirectedUrl("/admin") }
        assertEquals(PostStatus.PUBLISHED, repository.findAll().single().status)
    }
}
