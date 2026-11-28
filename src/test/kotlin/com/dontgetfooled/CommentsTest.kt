package com.dontgetfooled

import com.dontgetfooled.comment.CommentRepository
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
class CommentsTest {

    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var posts: PostRepository

    @Autowired lateinit var comments: CommentRepository

    @BeforeEach
    fun clean() {
        comments.deleteAll()
        posts.deleteAll()
    }

    private fun publishedPostId(): String {
        mvc.post("/write") {
            param("title", "Fake parcel customs fee calls")
            param("category", "ONLINE_SCAMS")
            param("claimLabel", "EXPERIENCE")
            param("language", "en")
            param("theTrick", "Caller asks for a customs fee by UPI.")
            param("whyItWorks", "Everyone expects deliveries.")
            param("protectionSteps", "Check tracking on the official site")
        }
        return posts.findAll().single().id.toString()
    }

    @Test
    fun `reader can comment, links are refused, and bots filling the hidden field are ignored`() {
        val id = publishedPostId()

        mvc.post("/posts/$id/comments") {
            param("name", "Priya")
            param("body", "Got the same call last week, they knew my name.")
        }.andExpect { redirectedUrl("/posts/${posts.findAll().single().slug}#comments") }

        mvc.post("/posts/$id/comments") { param("body", "Earn money fast at www.spam-site.example") }
            .andExpect { flash { attribute("commentError", "Links aren't allowed in comments.") } }

        mvc.post("/posts/$id/comments") {
            param("body", "Bot text that should never appear")
            param("website", "http://bot.example")
        }

        assertEquals(1, comments.count())
        mvc.get("/posts/${posts.findAll().single().slug}").andExpect {
            content { string(containsString("Got the same call last week")) }
            content { string(containsString("Comments (1)")) }
            content { string(not(containsString("Bot text"))) }
        }
    }

    @Test
    fun `cannot comment on a post that does not exist`() {
        mvc.post("/posts/00000000-0000-0000-0000-000000000000/comments") { param("body", "hello there") }
            .andExpect { status { isNotFound() } }
    }
}
