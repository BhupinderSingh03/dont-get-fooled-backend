package com.dontgetfooled

import com.dontgetfooled.post.PostRepository
import com.dontgetfooled.post.PostStatus
import com.dontgetfooled.post.SeedPostLoader
import com.dontgetfooled.post.Slugs
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@ActiveProfiles("test")
class SeedAndSlugTest {

    @Autowired lateinit var loader: SeedPostLoader

    @Autowired lateinit var repository: PostRepository

    @Test
    fun `slugs are short, lowercase and readable`() {
        assertEquals("your-kyc-has-expired-how-fake-kyc-messages-work", Slugs.from("\"Your KYC has expired\": how fake KYC messages work"))
        assertEquals("earn-5-000-a-day", Slugs.from("Earn ₹5,000 a day"))
        assertTrue(Slugs.from("a ".repeat(100)).length <= 80)
    }

    @Test
    fun `seed posts load once, published, each with a unique slug and sources`() {
        repository.deleteAll()
        loader.load()
        val first = repository.findAll()
        loader.load()
        assertEquals(first.size.toLong(), repository.count(), "loading twice must not duplicate posts")
        assertTrue(first.size >= 10)
        assertTrue(first.filter { it.category.name != "GOVERNMENT" }.all { it.status == PostStatus.PUBLISHED })
        assertTrue(first.all { it.evidenceLinks.isNotEmpty() && it.protectionSteps.isNotEmpty() })
        assertEquals(first.size, first.mapNotNull { it.slug }.toSet().size)
    }
}
