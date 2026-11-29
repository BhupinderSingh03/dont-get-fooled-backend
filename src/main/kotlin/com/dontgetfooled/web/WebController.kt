package com.dontgetfooled.web

import com.dontgetfooled.comment.CommentService
import com.dontgetfooled.comment.InvalidCommentException
import com.dontgetfooled.common.NotFoundException
import com.dontgetfooled.common.RateLimiter
import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.image.ImageProcessor
import com.dontgetfooled.image.InvalidImageException
import com.dontgetfooled.image.ProcessedImage
import com.dontgetfooled.post.Category
import com.dontgetfooled.post.ClaimLabel
import com.dontgetfooled.post.CreatePostRequest
import com.dontgetfooled.post.PostResponse
import com.dontgetfooled.post.PostService
import com.dontgetfooled.post.VoteType
import com.dontgetfooled.scamcheck.ScamCheckService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Validator
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.servlet.view.RedirectView
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/** Server-rendered website pages. Search engines index these; the JSON API lives under /api. */
@Controller
class WebController(
    private val postService: PostService,
    private val scamCheckService: ScamCheckService,
    private val scamCheckRateLimiter: RateLimiter,
    private val validator: Validator,
    private val props: DgfProperties,
    private val imageProcessor: ImageProcessor,
    private val commentService: CommentService,
) {
    private val voteLimiter = RateLimiter(limitPerMinute = 30)
    private val commentLimiter = RateLimiter(limitPerMinute = 5)

    @GetMapping("/")
    fun home(@RequestParam(defaultValue = "0") page: Int, model: Model): String {
        val result = postService.listPublished(null, page.coerceAtLeast(0), 24)
        model.addAttribute("posts", result.items)
        model.addAttribute("page", result.page)
        model.addAttribute("hasNext", (result.page + 1L) * result.size < result.totalItems)
        model.addAttribute("totalPosts", result.totalItems)
        return "home"
    }

    @PostMapping("/check")
    fun check(@RequestParam(defaultValue = "") message: String, http: HttpServletRequest, model: Model): String {
        if (!props.scamCheck.enabled) return "redirect:/"
        model.addAttribute("message", message)
        when {
            message.isBlank() -> model.addAttribute("checkError", "Paste the message you received.")
            message.length > 4_000 -> model.addAttribute("checkError", "That message is too long. Paste the main part (up to 4,000 characters).")
            !scamCheckRateLimiter.tryAcquire(http.remoteAddr) ->
                model.addAttribute("checkError", "Too many checks. Please wait a minute and try again.")
            else -> model.addAttribute("result", scamCheckService.check(message))
        }
        return home(0, model)
    }

    @GetMapping("/posts/{key}")
    fun post(@PathVariable key: String, model: Model): ModelAndView {
        val post = postService.findPublished(key) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        // Old /posts/<uuid> links: permanent redirect, so Google moves to the readable address
        if (key != post.url.removePrefix("/posts/")) {
            return ModelAndView(RedirectView(post.url).apply { setStatusCode(HttpStatus.MOVED_PERMANENTLY) })
        }
        val url = props.siteUrl + post.url
        model.addAttribute("post", post)
        model.addAttribute("canonicalUrl", url)
        model.addAttribute("ogImage", post.imageUrl?.let { props.siteUrl + it })
        model.addAttribute("comments", commentService.forPost(post.id))
        model.addAttribute("whatsappUrl", whatsappLink(post, url))
        return ModelAndView("post")
    }

    @PostMapping("/posts/{id}/vote")
    fun vote(@PathVariable id: String, @RequestParam type: String, http: HttpServletRequest): String {
        val post = findPost(id)
        val voteType = VoteType.entries.firstOrNull { it.name == type }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST)
        if (voteLimiter.tryAcquire(http.remoteAddr)) postService.vote(post.id, voteType)
        return "redirect:${post.url}?voted=1"
    }

    @PostMapping("/posts/{id}/comments")
    fun comment(
        @PathVariable id: String,
        @RequestParam(defaultValue = "") name: String,
        @RequestParam(defaultValue = "") body: String,
        // Honeypot: hidden from people, often filled in by spam bots
        @RequestParam(defaultValue = "") website: String,
        http: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        val post = findPost(id)
        val back = "redirect:${post.url}#comments"
        if (website.isNotEmpty()) return back
        if (!commentLimiter.tryAcquire(http.remoteAddr)) {
            redirect.addFlashAttribute("commentError", "You're commenting too fast. Please wait a minute.")
            redirect.addFlashAttribute("commentDraft", body)
            return back
        }
        try {
            commentService.add(post.id, name, body)
            redirect.addFlashAttribute("commentPosted", true)
        } catch (e: InvalidCommentException) {
            redirect.addFlashAttribute("commentError", e.message)
            redirect.addFlashAttribute("commentDraft", body)
            redirect.addFlashAttribute("commentName", name)
        }
        return back
    }

    @GetMapping("/category/{slug}")
    fun category(@PathVariable slug: String, @RequestParam(defaultValue = "0") page: Int, model: Model): String {
        val category = Category.fromSlug(slug) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val result = postService.listPublished(category, page.coerceAtLeast(0), 20)
        model.addAttribute("category", category)
        model.addAttribute("result", result)
        model.addAttribute("hasNext", (result.page + 1L) * result.size < result.totalItems)
        return "category"
    }

    @GetMapping("/write")
    fun writeForm(model: Model): String {
        model.addAttribute("form", WriteForm())
        return "write"
    }

    @PostMapping("/write")
    fun write(
        @ModelAttribute("form") form: WriteForm,
        @RequestParam(required = false) image: MultipartFile?,
        model: Model,
    ): String {
        val category = Category.entries.firstOrNull { it.name == form.category }
        val label = ClaimLabel.entries.firstOrNull { it.name == form.claimLabel }
        val errors = mutableListOf<String>()
        if (category == null) errors += "Choose a category."
        if (label == null) errors += "Choose what kind of post this is (fact, experience or opinion)."
        var processedImage: ProcessedImage? = null
        if (image != null && !image.isEmpty) {
            try {
                processedImage = imageProcessor.process(image.bytes)
            } catch (e: InvalidImageException) {
                errors += "Image: ${e.message}"
            }
        }
        if (errors.isEmpty()) {
            val request = CreatePostRequest(
                title = form.title,
                category = category!!,
                claimLabel = label!!,
                language = form.language,
                theTrick = form.theTrick,
                whyItWorks = form.whyItWorks,
                protectionSteps = form.protectionSteps.lines().map { it.trim() }.filter { it.isNotEmpty() },
                evidenceLinks = form.evidenceLinks.lines().map { it.trim() }.filter { it.isNotEmpty() },
                writerBadge = form.writerBadge.ifBlank { null },
            )
            errors += validator.validate(request).map { "${fieldName(it.propertyPath.toString())}: ${it.message}" }.sorted()
            if (errors.isEmpty()) {
                model.addAttribute("submission", postService.submit(request, processedImage))
                return "submitted"
            }
        }
        model.addAttribute("errors", errors)
        return "write"
    }

    @GetMapping("/about")
    fun about() = "about"

    @GetMapping("/sitemap.xml", produces = ["application/xml"])
    @ResponseBody
    fun sitemap(): String {
        val urls = buildList {
            add(props.siteUrl + "/")
            Category.entries.forEach { add("${props.siteUrl}/category/${it.slug}") }
            postService.listPublished(null, 0, 1_000).items.forEach { add(props.siteUrl + it.url) }
        }
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            append("""<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">""").append('\n')
            urls.forEach { append("  <url><loc>").append(xmlEscape(it)).append("</loc></url>\n") }
            append("</urlset>\n")
        }
    }

    @GetMapping("/robots.txt", produces = ["text/plain"])
    @ResponseBody
    fun robots() = "User-agent: *\nAllow: /\nDisallow: /api/\nDisallow: /admin\nSitemap: ${props.siteUrl}/sitemap.xml\n"

    private fun findPost(key: String): PostResponse =
        postService.findPublished(key) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

    private fun whatsappLink(post: PostResponse, url: String): String {
        val points = post.cardPoints.take(3).joinToString("\n") { "• $it" }
        val text = listOf("*${post.title}*", points, "Read more: $url").filter { it.isNotBlank() }.joinToString("\n\n")
        return "https://wa.me/?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20")
    }

    private fun xmlEscape(s: String) =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun fieldName(path: String) = when {
        path.startsWith("title") -> "Title"
        path.startsWith("theTrick") -> "The trick"
        path.startsWith("whyItWorks") -> "Why it works"
        path.startsWith("protectionSteps") -> "How to protect yourself"
        path.startsWith("evidenceLinks") -> "Evidence links"
        path.startsWith("writerBadge") -> "Your badge"
        path.startsWith("language") -> "Language"
        else -> path
    }
}

/** Form fields as typed by the writer; converted to CreatePostRequest after basic checks. */
class WriteForm(
    var title: String = "",
    var category: String = "",
    var claimLabel: String = "",
    var language: String = "en",
    var theTrick: String = "",
    var whyItWorks: String = "",
    var protectionSteps: String = "",
    var evidenceLinks: String = "",
    var writerBadge: String = "",
)

/** Data every page's header and footer needs. */
@ControllerAdvice(assignableTypes = [WebController::class])
class WebModelAdvice(private val props: DgfProperties) {
    @ModelAttribute("categories")
    fun categories() = Category.entries

    @ModelAttribute("labels")
    fun labels() = ClaimLabel.entries

    @ModelAttribute("scamCheckEnabled")
    fun scamCheckEnabled() = props.scamCheck.enabled

    @ModelAttribute("siteUrl")
    fun siteUrl() = props.siteUrl

    @ModelAttribute("googleSiteVerification")
    fun googleSiteVerification() = props.googleSiteVerification

    @ModelAttribute("grievance")
    fun grievance() = props.grievance
}
