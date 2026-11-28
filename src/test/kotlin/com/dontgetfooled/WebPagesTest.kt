package com.dontgetfooled

import com.dontgetfooled.post.PostRepository
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebPagesTest {

    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var repository: PostRepository

    @BeforeEach
    fun clean() = repository.deleteAll()

    private fun writePost(title: String = "Fake parcel customs fee calls") =
        mvc.post("/write") {
            param("title", title)
            param("category", "ONLINE_SCAMS")
            param("claimLabel", "EXPERIENCE")
            param("language", "en")
            param("theTrick", "Caller says your parcel is stuck at customs and asks for a fee by UPI.")
            param("whyItWorks", "Everyone is waiting for some delivery.")
            param("protectionSteps", "Check tracking on the courier's own site\nNever pay fees over UPI to callers")
            param("writerBadge", "Courier staff, 5 yrs")
        }

    @Test
    fun `home page shows the scam checker`() {
        mvc.get("/").andExpect {
            status { isOk() }
            content { string(containsString("Got a suspicious message?")) }
        }
    }

    @Test
    fun `writing a post publishes it and its page has a WhatsApp share link`() {
        writePost().andExpect {
            status { isOk() }
            content { string(containsString("Your post is live")) }
        }
        val saved = repository.findAll().single()
        val id = saved.id
        val slug = saved.slug!!
        assertEquals("fake-parcel-customs-fee-calls", slug)

        // Old id-based link redirects permanently to the readable address
        mvc.get("/posts/$id").andExpect {
            status { isMovedPermanently() }
            redirectedUrl("/posts/$slug")
        }
        mvc.get("/posts/$slug").andExpect {
            status { isOk() }
            content { string(containsString("Fake parcel customs fee calls")) }
            content { string(containsString("https://wa.me/?text=")) }
            content { string(containsString("Never pay fees over UPI to callers")) }
        }
        mvc.get("/category/online-scams").andExpect { content { string(containsString("Fake parcel customs fee calls")) } }
        mvc.get("/sitemap.xml").andExpect { content { string(containsString("/posts/$slug")) } }
        mvc.get("/posts/$slug").andExpect { content { string(containsString("application/ld+json")) } }
    }

    @Test
    fun `missing fields show errors instead of saving`() {
        mvc.post("/write") { param("title", "Only a title") }.andExpect {
            status { isOk() }
            content { string(containsString("Please fix")) }
            content { string(not(containsString("Your post is live"))) }
        }
    }

    @Test
    fun `vote redirects back to the post`() {
        writePost()
        val post = repository.findAll().single()
        mvc.post("/posts/${post.id}/vote") { param("type", "HELPED") }.andExpect {
            status { is3xxRedirection() }
            redirectedUrl("/posts/${post.slug}?voted=1")
        }
    }

    @Test
    fun `about page shows a placeholder until the grievance officer is configured`() {
        mvc.get("/about").andExpect {
            status { isOk() }
            content { string(containsString("to be added before launch")) }
        }
    }

    @Test
    fun `unknown pages return 404`() {
        mvc.get("/posts/not-a-uuid").andExpect { status { isNotFound() } }
        mvc.get("/category/nope").andExpect { status { isNotFound() } }
    }
}
