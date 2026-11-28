package com.dontgetfooled.ai

import com.dontgetfooled.post.Category
import com.dontgetfooled.post.ClaimLabel

/**
 * Everything the platform asks of an AI model. Keep providers behind this
 * interface so the model or vendor can be swapped without touching callers.
 */
interface AiClient {
    fun reviewPost(input: PostReviewInput): PostReviewResult
    fun checkMessage(message: String): ScamCheckResult
}

data class PostReviewInput(
    val title: String,
    val category: Category,
    val claimLabel: ClaimLabel,
    val theTrick: String,
    val whyItWorks: String,
    val protectionSteps: List<String>,
    val evidenceLinks: List<String>,
)

enum class ReviewDecision {
    PUBLISH,
    NEEDS_CHANGES,
    HUMAN_REVIEW,
    ;

    /** The stricter of two decisions wins. */
    fun strictest(other: ReviewDecision): ReviewDecision = if (other.ordinal > ordinal) other else this
}

data class PostReviewResult(
    val decision: ReviewDecision,
    val notes: List<String> = emptyList(),
    val summary: String? = null,
    val cardPoints: List<String> = emptyList(),
)

enum class ScamVerdict { LIKELY_SCAM, SUSPICIOUS, LIKELY_SAFE }

data class ScamCheckResult(
    val verdict: ScamVerdict,
    val reasons: List<String>,
    val advice: List<String>,
    /** Words used to find related posts on the platform. */
    val searchKeywords: List<String> = emptyList(),
)
