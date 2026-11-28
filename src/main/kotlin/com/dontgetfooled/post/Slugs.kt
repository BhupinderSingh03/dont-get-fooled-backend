package com.dontgetfooled.post

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.text.Normalizer
import java.time.Instant
import java.time.temporal.ChronoUnit

object Slugs {
    private const val MAX = 80

    /** "'Your KYC has expired': how fake KYC works" -> "your-kyc-has-expired-how-fake-kyc-works" */
    fun from(title: String): String {
        val ascii = Normalizer.normalize(title, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val words = ascii.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().split(" ").filter { it.isNotEmpty() }
        val out = StringBuilder()
        for (w in words) {
            if (out.length + w.length + 1 > MAX) break
            if (out.isNotEmpty()) out.append('-')
            out.append(w)
        }
        return out.toString()
    }
}

@Component
class SlugAssigner(private val repository: PostRepository) {

    /** Gives a post a unique slug, adding -2, -3... if another post already uses it. */
    fun assign(post: Post) {
        if (post.slug != null) return
        val base = Slugs.from(post.title).ifEmpty { "post-" + post.id.toString().take(8) }
        var candidate = base
        var n = 2
        while (repository.existsBySlug(candidate)) candidate = "$base-${n++}"
        post.slug = candidate
    }
}

/** On start-up: give every older post a readable URL. */
@Component
class SlugBackfill(private val repository: PostRepository, private val slugs: SlugAssigner) {
    @EventListener(ApplicationReadyEvent::class)
    @Order(1)
    @Transactional
    fun run() {
        repository.findBySlugIsNull().forEach {
            slugs.assign(it)
            repository.saveAndFlush(it)
        }
    }
}

/** One editorial post as stored in the JSON files under src/main/resources/seed-posts */
data class SeedPost(
    val title: String,
    val category: Category,
    val claimLabel: ClaimLabel = ClaimLabel.FACT,
    val theTrick: String,
    val whyItWorks: String,
    val protectionSteps: List<String>,
    val evidenceLinks: List<String>,
    val writerBadge: String = "Don't Get Fooled editorial team",
)

/**
 * Publishes researched editorial posts shipped with the code, once each (matched by title).
 * Government posts still go to the moderation queue, like any other government post.
 */
@Component
class SeedPostLoader(
    private val repository: PostRepository,
    private val slugs: SlugAssigner,
    private val objectMapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    @Order(2)
    @Transactional
    fun load() {
        val files = PathMatchingResourcePatternResolver().getResources("classpath*:seed-posts/*.json").sortedBy { it.filename }
        var added = 0
        for (file in files) {
            val seeds: List<SeedPost> = file.inputStream.use { objectMapper.readValue(it) }
            seeds.forEachIndexed { i, seed ->
                if (repository.existsByTitle(seed.title)) return@forEachIndexed
                val post = Post(
                    title = seed.title,
                    category = seed.category,
                    claimLabel = seed.claimLabel,
                    language = "en",
                    theTrick = seed.theTrick,
                    whyItWorks = seed.whyItWorks,
                    protectionSteps = seed.protectionSteps.toMutableList(),
                    evidenceLinks = seed.evidenceLinks.toMutableList(),
                    writerBadge = seed.writerBadge,
                )
                if (seed.category == Category.GOVERNMENT) {
                    post.status = PostStatus.PENDING_REVIEW
                    post.reviewNotes = "Editorial post from the seed batch. Government posts are checked by a moderator before publishing."
                } else {
                    post.publish()
                    // Spread times slightly so the order within a batch is stable on the home page
                    post.publishedAt = Instant.now().minus((seeds.size - i).toLong(), ChronoUnit.MINUTES)
                }
                slugs.assign(post)
                repository.saveAndFlush(post)
                added++
            }
        }
        if (added > 0) log.info("Seed posts: added {}", added)
    }
}
