package com.dontgetfooled.scamcheck

import com.dontgetfooled.ai.AiClient
import com.dontgetfooled.ai.ScamVerdict
import com.dontgetfooled.common.NotFoundException
import com.dontgetfooled.common.RateLimiter
import com.dontgetfooled.common.TooManyRequestsException
import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.post.PostResponse
import com.dontgetfooled.post.PostService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class ScamCheckRequest(
    @field:NotBlank @field:Size(max = 4_000)
    val message: String,
)

data class ScamCheckResponse(
    val verdict: ScamVerdict,
    val reasons: List<String>,
    val advice: List<String>,
    /** Platform posts explaining this kind of scam: the link back into the site. */
    val relatedPosts: List<PostResponse>,
    val disclaimer: String = "This is an automated check and can be wrong. When in doubt, don't respond.",
)

@Service
class ScamCheckService(
    private val aiClient: AiClient,
    private val postService: PostService,
) {
    fun check(message: String): ScamCheckResponse {
        val result = aiClient.checkMessage(message)
        val related = result.searchKeywords
            .take(3)
            .flatMap { postService.search(it, limit = 3) }
            .distinctBy { it.id }
            .take(3)
        return ScamCheckResponse(result.verdict, result.reasons, result.advice, related)
    }
}

@RestController
@RequestMapping("/api/scam-check")
class ScamCheckController(
    private val service: ScamCheckService,
    private val rateLimiter: RateLimiter,
    private val props: DgfProperties,
) {

    @PostMapping
    fun check(@Valid @RequestBody request: ScamCheckRequest, http: HttpServletRequest): ScamCheckResponse {
        if (!props.scamCheck.enabled) throw NotFoundException("The scam checker is not available right now.")
        // Behind a proxy/CDN, enable server.forward-headers-strategy so remoteAddr is the real client IP
        if (!rateLimiter.tryAcquire(http.remoteAddr)) {
            throw TooManyRequestsException("Too many checks. Please wait a minute and try again.")
        }
        return service.check(request.message)
    }
}

@Configuration
class ScamCheckConfig {
    /** One shared limit for the API and the website form, so the two can't be used to double the quota. */
    @Bean
    fun scamCheckRateLimiter(props: DgfProperties) = RateLimiter(props.scamCheck.rateLimitPerMinute)
}
