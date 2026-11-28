package com.dontgetfooled.web

import com.dontgetfooled.post.PostService
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MaxUploadSizeExceededException
import java.time.Duration
import java.util.UUID

/** Serves post images. Images of unpublished posts are visible only to a logged-in moderator. */
@RestController
class ImageController(private val postService: PostService) {

    @GetMapping("/images/posts/{id}.jpg")
    fun image(@PathVariable id: String, request: HttpServletRequest): ResponseEntity<ByteArray> {
        val uuid = runCatching { UUID.fromString(id) }.getOrNull() ?: return ResponseEntity.notFound().build()
        val isModerator = request.getSession(false)?.getAttribute(AdminWebController.LOGGED_IN) == true
        val image = postService.findImage(uuid, includeUnpublished = isModerator)
            ?: return ResponseEntity.notFound().build()
        val cache = if (isModerator) CacheControl.noStore() else CacheControl.maxAge(Duration.ofDays(7)).cachePublic()
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(image.contentType))
            .cacheControl(cache)
            .header("X-Content-Type-Options", "nosniff")
            .body(image.bytes)
    }
}

/**
 * An upload over the size limit is rejected before any controller runs, so a controller-scoped
 * handler never sees it. This global one sends the writer back to the form with a message.
 */
@ControllerAdvice
class UploadLimitAdvice {
    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun tooLarge() = "redirect:/write?tooLarge"
}
