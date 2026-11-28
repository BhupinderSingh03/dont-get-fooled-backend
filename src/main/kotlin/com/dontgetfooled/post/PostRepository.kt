package com.dontgetfooled.post

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface PostRepository : JpaRepository<Post, UUID> {

    fun findByStatus(status: PostStatus, pageable: Pageable): Page<Post>

    fun findBySlug(slug: String): Post?

    fun existsBySlug(slug: String): Boolean

    fun existsByTitle(title: String): Boolean

    fun findBySlugIsNull(): List<Post>

    fun findByStatusAndCategory(status: PostStatus, category: Category, pageable: Pageable): Page<Post>

    /** Simple keyword search across published posts. Swap for Postgres full-text search later. */
    @Query(
        """
        select p from Post p
        where p.status = com.dontgetfooled.post.PostStatus.PUBLISHED
          and (lower(p.title) like lower(concat('%', :term, '%'))
               or lower(p.theTrick) like lower(concat('%', :term, '%')))
        """,
    )
    fun searchPublished(@Param("term") term: String, pageable: Pageable): Page<Post>

    // Atomic counter updates so concurrent votes are never lost
    @Modifying
    @Query("update Post p set p.helpedCount = p.helpedCount + 1 where p.id = :id and p.status = com.dontgetfooled.post.PostStatus.PUBLISHED")
    fun incrementHelped(@Param("id") id: UUID): Int

    @Modifying
    @Query("update Post p set p.seenTooCount = p.seenTooCount + 1 where p.id = :id and p.status = com.dontgetfooled.post.PostStatus.PUBLISHED")
    fun incrementSeenToo(@Param("id") id: UUID): Int
}
