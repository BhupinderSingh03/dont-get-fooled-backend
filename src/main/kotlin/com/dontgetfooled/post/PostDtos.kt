package com.dontgetfooled.post

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

data class CreatePostRequest(
    @field:NotBlank @field:Size(max = 200)
    val title: String,
    val category: Category,
    val claimLabel: ClaimLabel,
    @field:Pattern(regexp = "en|hi|pa", message = "language must be en, hi or pa")
    val language: String = "en",
    @field:NotBlank @field:Size(max = 10_000)
    val theTrick: String,
    @field:NotBlank @field:Size(max = 5_000)
    val whyItWorks: String,
    @field:Size(max = 10)
    val protectionSteps: List<@NotBlank @Size(max = 500) String> = emptyList(),
    @field:Size(max = 10)
    val evidenceLinks: List<@Pattern(regexp = "https?://\\S+", message = "must be an http(s) link") String> = emptyList(),
    @field:Size(max = 100)
    val writerBadge: String? = null,
)

/** What the writer sees after submitting: whether it went live and what to fix. */
data class SubmissionResponse(
    val id: UUID,
    val status: PostStatus,
    val notes: List<String>,
)

data class PostResponse(
    val id: UUID,
    /** Public address of the post page, e.g. /posts/how-fake-kyc-calls-work */
    val url: String,
    val title: String,
    val category: Category,
    val claimLabel: ClaimLabel,
    val language: String,
    val theTrick: String,
    val whyItWorks: String,
    val protectionSteps: List<String>,
    val evidenceLinks: List<String>,
    val writerBadge: String?,
    val summary: String?,
    val cardPoints: List<String>,
    /** Relative URL of the post's image, or null when it has none. */
    val imageUrl: String?,
    val helpedCount: Int,
    val seenTooCount: Int,
    val publishedAt: Instant?,
)

/** Moderator view: includes status and review notes. */
data class AdminPostResponse(
    val post: PostResponse,
    val status: PostStatus,
    val reviewNotes: String?,
    val createdAt: Instant,
)

enum class VoteType { HELPED, SEEN_TOO }

data class VoteRequest(val type: VoteType)

data class PageResponse<T>(
    val items: List<T>,
    val page: Int,
    val size: Int,
    val totalItems: Long,
)

fun Post.toResponse() = PostResponse(
    id = id,
    url = "/posts/" + (slug ?: id.toString()),
    title = title,
    category = category,
    claimLabel = claimLabel,
    language = language,
    theTrick = theTrick,
    whyItWorks = whyItWorks,
    protectionSteps = protectionSteps.toList(),
    evidenceLinks = evidenceLinks.toList(),
    writerBadge = writerBadge,
    summary = summary,
    cardPoints = cardPoints.toList(),
    imageUrl = if (hasImage) "/images/posts/$id.jpg" else null,
    helpedCount = helpedCount,
    seenTooCount = seenTooCount,
    publishedAt = publishedAt,
)

fun Post.toAdminResponse() = AdminPostResponse(
    post = toResponse(),
    status = status,
    reviewNotes = reviewNotes,
    createdAt = createdAt,
)
