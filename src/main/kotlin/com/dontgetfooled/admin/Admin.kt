package com.dontgetfooled.admin

import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.stats.PageViewInterceptor
import com.dontgetfooled.stats.PageViewService
import com.dontgetfooled.post.AdminPostResponse
import com.dontgetfooled.post.PageResponse
import com.dontgetfooled.post.PostService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.security.MessageDigest
import java.util.UUID

data class RejectRequest(val reason: String? = null)

/** Moderator endpoints. Protected by the X-Admin-Key header until real user accounts exist. */
@RestController
@RequestMapping("/api/admin/posts")
class AdminController(private val postService: PostService) {

    @GetMapping("/review-queue")
    fun queue(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): PageResponse<AdminPostResponse> = postService.reviewQueue(page.coerceAtLeast(0), size.coerceIn(1, 100))

    @PostMapping("/{id}/approve")
    fun approve(@PathVariable id: UUID): AdminPostResponse = postService.approve(id)

    @PostMapping("/{id}/reject")
    fun reject(@PathVariable id: UUID, @RequestBody(required = false) request: RejectRequest?): AdminPostResponse =
        postService.reject(id, request?.reason)
}

class AdminKeyInterceptor(private val adminKey: String) : HandlerInterceptor {
    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val provided = request.getHeader("X-Admin-Key") ?: ""
        // Constant-time comparison so the key can't be guessed from response timing
        val ok = MessageDigest.isEqual(provided.toByteArray(), adminKey.toByteArray())
        if (!ok) response.sendError(HttpStatus.UNAUTHORIZED.value(), "Missing or wrong X-Admin-Key")
        return ok
    }
}

@Configuration
class WebConfig(
    private val props: DgfProperties,
    private val pageViews: PageViewService,
) : WebMvcConfigurer {

    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(AdminKeyInterceptor(props.adminKey)).addPathPatterns("/api/admin/**")
        registry.addInterceptor(PageViewInterceptor(pageViews))
            .addPathPatterns("/", "/posts/*", "/category/*", "/about", "/write")
    }

    override fun addCorsMappings(registry: CorsRegistry) {
        registry.addMapping("/api/**")
            .allowedOrigins(*props.cors.allowedOrigins.toTypedArray())
            .allowedMethods("GET", "POST")
    }
}
