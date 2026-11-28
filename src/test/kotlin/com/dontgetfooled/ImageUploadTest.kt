package com.dontgetfooled

import com.dontgetfooled.post.PostRepository
import com.dontgetfooled.post.PostStatus
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ImageUploadTest {

    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var repository: PostRepository

    @BeforeEach
    fun clean() = repository.deleteAll()

    private fun png(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out)
        return out.toByteArray()
    }

    private fun submit(file: MockMultipartFile) = mvc.multipart("/write") {
        file(file)
        param("title", "Screenshot of a fake KYC SMS")
        param("category", "ONLINE_SCAMS")
        param("claimLabel", "EXPERIENCE")
        param("language", "en")
        param("theTrick", "An SMS says your KYC expired.")
        param("whyItWorks", "Fear of a blocked account.")
        param("protectionSteps", "Never click KYC links")
    }

    @Test
    fun `post with image goes to review, image is hidden until published, then served as resized jpeg`() {
        submit(MockMultipartFile("image", "shot.png", "image/png", png(2400, 1200)))
            .andExpect { content { string(containsString("a moderator will check it")) } }

        val post = repository.findAll().single()
        assertEquals(PostStatus.PENDING_REVIEW, post.status)
        assertTrue(post.hasImage)

        mvc.get("/images/posts/${post.id}.jpg").andExpect { status { isNotFound() } }

        post.publish()
        repository.save(post)

        val bytes = mvc.get("/images/posts/${post.id}.jpg")
            .andExpect {
                status { isOk() }
                content { contentType("image/jpeg") }
            }.andReturn().response.contentAsByteArray
        val stored = ImageIO.read(bytes.inputStream())
        assertEquals(1200, stored.width)
        assertEquals(600, stored.height)

        mvc.get("/posts/${post.slug}").andExpect {
            content { string(containsString("og:image")) }
            content { string(containsString("/images/posts/${post.id}.jpg")) }
        }
    }

    @Test
    fun `a file that is not an image is refused with a message`() {
        submit(MockMultipartFile("image", "virus.png", "image/png", "not an image".toByteArray()))
            .andExpect { content { string(containsString("Image: Unsupported image")) } }
        assertEquals(0, repository.count())
    }
}
