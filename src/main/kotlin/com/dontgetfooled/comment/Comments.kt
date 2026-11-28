package com.dontgetfooled.comment

import com.dontgetfooled.common.NotFoundException
import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.notify.NotificationService
import com.dontgetfooled.post.PostRepository
import com.dontgetfooled.post.PostStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "comments")
class Comment(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "post_id", nullable = false)
    val postId: UUID,

    @Column(name = "author_name")
    val authorName: String?,

    @Column(nullable = false)
    val body: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
)

interface CommentRepository : JpaRepository<Comment, UUID> {
    fun findByPostIdOrderByCreatedAtAsc(postId: UUID): List<Comment>
}

class InvalidCommentException(message: String) : RuntimeException(message)

data class CommentView(val id: UUID, val authorName: String, val body: String, val createdAt: Instant)

/** For the moderator page: a comment with the post it belongs to. */
data class AdminCommentView(val id: UUID, val postId: UUID, val postTitle: String, val authorName: String, val body: String, val createdAt: Instant)

@Service
class CommentService(
    private val comments: CommentRepository,
    private val posts: PostRepository,
    private val notifications: NotificationService,
    private val props: DgfProperties,
) {

    @Transactional(readOnly = true)
    fun forPost(postId: UUID): List<CommentView> =
        comments.findByPostIdOrderByCreatedAtAsc(postId).map { it.toView() }

    /**
     * Adds a comment to a published post. Comments go live immediately; links are not
     * allowed (stops most spam), and the moderator can delete any comment afterwards.
     */
    @Transactional
    fun add(postId: UUID, name: String?, body: String): CommentView {
        val post = posts.findById(postId).filter { it.status == PostStatus.PUBLISHED }
            .orElseThrow { NotFoundException("Post $postId not found") }
        val cleanBody = body.trim()
        val cleanName = name?.trim()?.take(60)?.ifBlank { null }
        when {
            cleanBody.length < 3 -> throw InvalidCommentException("Please write a little more.")
            cleanBody.length > 1_000 -> throw InvalidCommentException("Comments can be up to 1,000 characters.")
            LINK.containsMatchIn(cleanBody) || (cleanName != null && LINK.containsMatchIn(cleanName)) ->
                throw InvalidCommentException("Links aren't allowed in comments.")
        }
        val comment = comments.save(Comment(postId = postId, authorName = cleanName, body = cleanBody))
        notifications.notify(
            "💬 New comment on \"${post.title}\"\n" +
                "From: ${cleanName ?: "Anonymous"}\n\n$cleanBody\n\n${props.siteUrl}/posts/$postId#comments",
        )
        return comment.toView()
    }

    @Transactional(readOnly = true)
    fun recent(limit: Int): List<AdminCommentView> {
        val latest = comments.findAll(PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt"))).content
        val titles = posts.findAllById(latest.map { it.postId }.toSet()).associate { it.id to it.title }
        return latest.map {
            AdminCommentView(it.id, it.postId, titles[it.postId] ?: "(deleted post)", it.authorName ?: "Anonymous", it.body, it.createdAt)
        }
    }

    @Transactional
    fun delete(id: UUID) = comments.deleteById(id)

    private fun Comment.toView() = CommentView(id, authorName ?: "Anonymous", body, createdAt)

    companion object {
        // Case-insensitive for "http"/"www"; bare domains only in lowercase so "end.In the" isn't caught
        private val LINK = Regex("""(?i:https?://|www\.)|\b[a-z0-9-]+\.(com|in|net|org|xyz|info|link|ly|io|co|me|top|site|online)\b""")
    }
}
