package com.dontgetfooled.post

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class Category(val displayName: String, val slug: String) {
    ONLINE_SCAMS("Online & UPI scams", "online-scams"),
    HOUSING("Housing & builders", "housing"),
    MONEY("Money & finance", "money"),
    TECH_AI("Tech & AI", "tech-ai"),
    GOVERNMENT("Government & schemes", "government"),
    HEALTH_EDUCATION("Health & education", "health-education"),
    ;

    companion object {
        fun fromSlug(slug: String): Category? = entries.firstOrNull { it.slug == slug }
    }
}

/** What kind of claim the post makes. Shown to readers on every post. */
enum class ClaimLabel(val displayName: String) {
    FACT("Fact: backed by sources"),
    EXPERIENCE("Experience: seen first-hand"),
    OPINION("Opinion: the writer's analysis"),
}

enum class PostStatus {
    /** AI check flagged it; waits for a human moderator. */
    PENDING_REVIEW,

    /** Writer must fix something (e.g. add a source) before it can go live. */
    NEEDS_CHANGES,
    PUBLISHED,
    REJECTED,
}

@Entity
@Table(name = "posts")
class Post(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(nullable = false)
    var title: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var category: Category,

    @Enumerated(EnumType.STRING)
    @Column(name = "claim_label", nullable = false)
    var claimLabel: ClaimLabel,

    @Column(nullable = false)
    var language: String,

    @Column(name = "the_trick", nullable = false)
    var theTrick: String,

    @Column(name = "why_it_works", nullable = false)
    var whyItWorks: String,

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "post_protection_steps", joinColumns = [JoinColumn(name = "post_id")])
    @OrderColumn(name = "position")
    @Column(name = "step", nullable = false)
    var protectionSteps: MutableList<String> = mutableListOf(),

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "post_evidence_links", joinColumns = [JoinColumn(name = "post_id")])
    @OrderColumn(name = "position")
    @Column(name = "url", nullable = false)
    var evidenceLinks: MutableList<String> = mutableListOf(),

    @Column(name = "writer_badge")
    var writerBadge: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: PostStatus = PostStatus.PENDING_REVIEW,

    @Column(name = "review_notes")
    var reviewNotes: String? = null,

    var summary: String? = null,

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "post_card_points", joinColumns = [JoinColumn(name = "post_id")])
    @OrderColumn(name = "position")
    @Column(name = "point", nullable = false)
    var cardPoints: MutableList<String> = mutableListOf(),

    var slug: String? = null,

    @Column(name = "has_image", nullable = false)
    var hasImage: Boolean = false,

    @Column(name = "helped_count", nullable = false)
    var helpedCount: Int = 0,

    @Column(name = "seen_too_count", nullable = false)
    var seenTooCount: Int = 0,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "published_at")
    var publishedAt: Instant? = null,
) {
    fun publish() {
        status = PostStatus.PUBLISHED
        publishedAt = Instant.now()
    }
}
