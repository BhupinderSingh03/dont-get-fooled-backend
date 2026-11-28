package com.dontgetfooled.post

import com.dontgetfooled.ai.AiClient
import com.dontgetfooled.ai.PostReviewInput
import com.dontgetfooled.ai.PostReviewResult
import com.dontgetfooled.ai.ReviewDecision
import com.dontgetfooled.common.NotFoundException
import com.dontgetfooled.image.PostImageRepository
import com.dontgetfooled.image.ProcessedImage
import com.dontgetfooled.notify.NotificationService
import com.dontgetfooled.config.DgfProperties
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

@Service
class PostService(
    private val repository: PostRepository,
    private val imageRepository: PostImageRepository,
    private val aiClient: AiClient,
    private val transactions: TransactionTemplate,
    private val notifications: NotificationService,
    private val props: DgfProperties,
    private val slugs: SlugAssigner,
) {

    /**
     * Saves a submitted post after the AI check. The AI's decision can only be made
     * stricter by the platform's own fixed rules, never looser.
     * Not wrapped in a transaction: the AI call can take seconds and must not hold a DB connection.
     */
    fun submit(request: CreatePostRequest, image: ProcessedImage? = null): SubmissionResponse {
        val post = Post(
            title = request.title.trim(),
            category = request.category,
            claimLabel = request.claimLabel,
            language = request.language,
            theTrick = request.theTrick.trim(),
            whyItWorks = request.whyItWorks.trim(),
            protectionSteps = request.protectionSteps.map { it.trim() }.toMutableList(),
            evidenceLinks = request.evidenceLinks.map { it.trim() }.toMutableList(),
            writerBadge = request.writerBadge?.trim()?.ifBlank { null },
        )

        val aiResult = aiClient.reviewPost(
            PostReviewInput(
                title = post.title,
                category = post.category,
                claimLabel = post.claimLabel,
                theTrick = post.theTrick,
                whyItWorks = post.whyItWorks,
                protectionSteps = post.protectionSteps,
                evidenceLinks = post.evidenceLinks,
            ),
        )
        val (decision, notes) = applyPlatformRules(post, aiResult, hasImage = image != null)

        post.reviewNotes = notes.joinToString("\n").ifBlank { null }
        post.summary = aiResult.summary
        post.cardPoints = aiResult.cardPoints.take(5).toMutableList()
        when (decision) {
            ReviewDecision.PUBLISH -> post.publish()
            ReviewDecision.NEEDS_CHANGES -> post.status = PostStatus.NEEDS_CHANGES
            ReviewDecision.HUMAN_REVIEW -> post.status = PostStatus.PENDING_REVIEW
        }
        post.hasImage = image != null
        // Post and image are saved together: never a post pointing at a missing image
        transactions.executeWithoutResult {
            slugs.assign(post)
            // Flush so the post row exists before the image row that references it
            repository.saveAndFlush(post)
            if (image != null) imageRepository.save(post.id, image)
        }
        return SubmissionResponse(post.id, post.status, notes)
    }

    private fun applyPlatformRules(post: Post, ai: PostReviewResult, hasImage: Boolean): Pair<ReviewDecision, List<String>> {
        var decision = ai.decision
        val notes = ai.notes.toMutableList()
        if (post.claimLabel == ClaimLabel.FACT && post.evidenceLinks.isEmpty()) {
            decision = decision.strictest(ReviewDecision.NEEDS_CHANGES)
            notes += "Posts labelled FACT need at least one source link. Add a source or relabel as OPINION or EXPERIENCE."
        }
        if (post.category == Category.GOVERNMENT) {
            // Highest-risk category: a person always checks it before it goes live
            decision = decision.strictest(ReviewDecision.HUMAN_REVIEW)
            notes += "Government posts are checked by a moderator before publishing."
        }
        if (hasImage) {
            // Images can show names, faces or worse; a person checks them before they go public
            decision = decision.strictest(ReviewDecision.HUMAN_REVIEW)
            notes += "Posts with images are checked by a moderator before publishing."
        }
        return decision to notes.distinct()
    }

    /** Image bytes for a post, if it has one and the viewer may see it. */
    @Transactional(readOnly = true)
    fun findImage(id: UUID, includeUnpublished: Boolean) =
        repository.findById(id)
            .filter { it.hasImage && (includeUnpublished || it.status == PostStatus.PUBLISHED) }
            .map { imageRepository.find(id) }
            .orElse(null)

    @Transactional(readOnly = true)
    fun getPublished(id: UUID): PostResponse =
        repository.findById(id)
            .filter { it.status == PostStatus.PUBLISHED }
            .map { it.toResponse() }
            .orElseThrow { NotFoundException("Post $id not found") }

    /** Finds a published post by its readable slug or, for old links, by its id. */
    @Transactional(readOnly = true)
    fun findPublished(key: String): PostResponse? {
        val post = runCatching { UUID.fromString(key) }.getOrNull()
            ?.let { repository.findById(it).orElse(null) }
            ?: repository.findBySlug(key)
        return post?.takeIf { it.status == PostStatus.PUBLISHED }?.toResponse()
    }

    @Transactional(readOnly = true)
    fun listPublished(category: Category?, page: Int, size: Int): PageResponse<PostResponse> {
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "publishedAt"))
        val result = if (category == null) {
            repository.findByStatus(PostStatus.PUBLISHED, pageable)
        } else {
            repository.findByStatusAndCategory(PostStatus.PUBLISHED, category, pageable)
        }
        return result.toPageResponse { it.toResponse() }
    }

    @Transactional(readOnly = true)
    fun search(term: String, limit: Int): List<PostResponse> =
        repository.searchPublished(term.trim(), PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "helpedCount")))
            .content.map { it.toResponse() }

    @Transactional
    fun vote(id: UUID, type: VoteType) {
        val updated = when (type) {
            VoteType.HELPED -> repository.incrementHelped(id)
            VoteType.SEEN_TOO -> repository.incrementSeenToo(id)
        }
        if (updated == 0) throw NotFoundException("Post $id not found")
        val post = repository.findById(id).orElse(null) ?: return
        val what = when (type) {
            VoteType.HELPED -> "👍 Someone found this helpful (${post.helpedCount} total)"
            VoteType.SEEN_TOO -> "👀 Someone has seen this too (${post.seenTooCount} total)"
        }
        notifications.notify("$what\n\"${post.title}\"\n${props.siteUrl}${post.toResponse().url}")
    }

    // --- moderation ---

    @Transactional(readOnly = true)
    fun reviewQueue(page: Int, size: Int): PageResponse<AdminPostResponse> =
        repository.findByStatus(
            PostStatus.PENDING_REVIEW,
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt")),
        ).toPageResponse { it.toAdminResponse() }

    @Transactional
    fun approve(id: UUID): AdminPostResponse {
        val post = findAny(id)
        post.publish()
        return post.toAdminResponse()
    }

    @Transactional
    fun reject(id: UUID, reason: String?): AdminPostResponse {
        val post = findAny(id)
        post.status = PostStatus.REJECTED
        post.publishedAt = null
        if (!reason.isNullOrBlank()) post.reviewNotes = listOfNotNull(post.reviewNotes, "Rejected: $reason").joinToString("\n")
        return post.toAdminResponse()
    }

    private fun findAny(id: UUID): Post =
        repository.findById(id).orElseThrow { NotFoundException("Post $id not found") }

    private fun <T, R> Page<T>.toPageResponse(map: (T) -> R) =
        PageResponse(content.map(map), number, size, totalElements)
}
