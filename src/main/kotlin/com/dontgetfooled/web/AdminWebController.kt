package com.dontgetfooled.web

import com.dontgetfooled.comment.CommentService
import com.dontgetfooled.common.NotFoundException
import com.dontgetfooled.common.RateLimiter
import com.dontgetfooled.config.DgfProperties
import com.dontgetfooled.post.PostService
import com.dontgetfooled.stats.StatsRepository
import com.dontgetfooled.stats.zone
import java.time.LocalDate
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpSession
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/**
 * Moderator pages: log in with the ADMIN_KEY, read pending posts, approve or reject.
 * Login is kept in a server-side session; every action form carries a per-session token
 * so other websites can't trigger approvals through a logged-in browser.
 */
@Controller
@RequestMapping("/admin")
class AdminWebController(
    private val postService: PostService,
    private val commentService: CommentService,
    private val stats: StatsRepository,
    private val props: DgfProperties,
) {
    private val loginLimiter = RateLimiter(limitPerMinute = 5)
    private val random = SecureRandom()

    @GetMapping("/login")
    fun loginForm(): String = "admin/login"

    @PostMapping("/login")
    fun login(@RequestParam(defaultValue = "") key: String, request: HttpServletRequest, model: Model): String {
        if (!loginLimiter.tryAcquire(request.remoteAddr)) {
            model.addAttribute("error", "Too many attempts. Wait a minute and try again.")
            return "admin/login"
        }
        if (!constantTimeEquals(key, props.adminKey)) {
            model.addAttribute("error", "Wrong admin key.")
            return "admin/login"
        }
        // New session on login so an old session id can't be reused
        request.getSession(false)?.invalidate()
        val session = request.getSession(true)
        session.setAttribute(LOGGED_IN, true)
        session.setAttribute(CSRF, newToken())
        session.maxInactiveInterval = 60 * 60
        return "redirect:/admin"
    }

    @PostMapping("/logout")
    fun logout(request: HttpServletRequest): String {
        request.getSession(false)?.invalidate()
        return "redirect:/admin/login"
    }

    @GetMapping
    fun queue(@RequestParam(defaultValue = "0") page: Int, request: HttpServletRequest, model: Model): String {
        val session = loggedIn(request) ?: return "redirect:/admin/login"
        model.addAttribute("result", postService.reviewQueue(page.coerceAtLeast(0), 20))
        model.addAttribute("recentComments", commentService.recent(30))
        val today = LocalDate.now(props.stats.zone())
        model.addAttribute("statsDays", stats.days(today.minusDays(6), today))
        val top = stats.topPaths(today.minusDays(6), today, "/posts/", 10)
        val titles = stats.titles(top.mapNotNull { runCatching { UUID.fromString(it.path.removePrefix("/posts/")) }.getOrNull() })
        model.addAttribute("topPosts", top.map { p ->
            val id = runCatching { UUID.fromString(p.path.removePrefix("/posts/")) }.getOrNull()
            mapOf("path" to p.path, "title" to (id?.let { titles[it] } ?: p.path), "views" to p.views)
        })
        model.addAttribute("csrf", session.getAttribute(CSRF))
        return "admin/queue"
    }

    @PostMapping("/posts/{id}/approve")
    fun approve(
        @PathVariable id: UUID,
        @RequestParam(defaultValue = "") csrf: String,
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        if (!validAction(request, csrf)) return "redirect:/admin/login"
        act(redirect) {
            val post = postService.approve(id)
            "Approved and published: \"${post.post.title}\""
        }
        return "redirect:/admin"
    }

    @PostMapping("/posts/{id}/reject")
    fun reject(
        @PathVariable id: UUID,
        @RequestParam(defaultValue = "") csrf: String,
        @RequestParam(required = false) reason: String?,
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        if (!validAction(request, csrf)) return "redirect:/admin/login"
        act(redirect) {
            val post = postService.reject(id, reason?.trim()?.take(500))
            "Rejected: \"${post.post.title}\""
        }
        return "redirect:/admin"
    }

    @PostMapping("/comments/{id}/delete")
    fun deleteComment(
        @PathVariable id: UUID,
        @RequestParam(defaultValue = "") csrf: String,
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        if (!validAction(request, csrf)) return "redirect:/admin/login"
        commentService.delete(id)
        redirect.addFlashAttribute("message", "Comment deleted.")
        return "redirect:/admin#comments"
    }

    private fun act(redirect: RedirectAttributes, action: () -> String) {
        try {
            redirect.addFlashAttribute("message", action())
        } catch (e: NotFoundException) {
            redirect.addFlashAttribute("message", "That post no longer exists.")
        }
    }

    private fun loggedIn(request: HttpServletRequest): HttpSession? =
        request.getSession(false)?.takeIf { it.getAttribute(LOGGED_IN) == true }

    private fun validAction(request: HttpServletRequest, csrf: String): Boolean {
        val expected = loggedIn(request)?.getAttribute(CSRF) as? String ?: return false
        return constantTimeEquals(csrf, expected)
    }

    private fun newToken(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    private fun constantTimeEquals(a: String, b: String) =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    companion object {
        const val LOGGED_IN = "dgfAdmin"
        const val CSRF = "dgfCsrf"
    }
}
