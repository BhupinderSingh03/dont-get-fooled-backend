package com.dontgetfooled.notify

import com.dontgetfooled.config.DgfProperties
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient

/**
 * Sends the site owner a Telegram message when readers interact (votes, comments).
 * Runs in the background so a slow or failing Telegram call never affects visitors.
 * Without TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID set, it only logs.
 */
@Service
class NotificationService(props: DgfProperties) {

    private val log = LoggerFactory.getLogger(javaClass)
    private val telegram = props.notify.telegram
    private val enabled = telegram.botToken.isNotBlank() && telegram.chatId.isNotBlank()

    private val client: RestClient? = if (enabled) {
        RestClient.builder()
            .baseUrl("https://api.telegram.org")
            .requestFactory(SimpleClientHttpRequestFactory().apply { setConnectTimeout(5_000); setReadTimeout(10_000) })
            .build()
    } else {
        null
    }

    @Async
    fun notify(text: String) {
        if (client == null) {
            log.info("Notification (Telegram not configured): {}", text.lineSequence().firstOrNull())
            return
        }
        try {
            client.post()
                .uri("/bot{token}/sendMessage", telegram.botToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    mapOf(
                        "chat_id" to telegram.chatId,
                        // Plain text: no markup parsing, so reader-written text can't break the message
                        "text" to text.take(3_500),
                        "disable_web_page_preview" to true,
                    ),
                )
                .retrieve()
                .toBodilessEntity()
        } catch (e: Exception) {
            log.warn("Telegram notification failed: {}", e.message)
        }
    }
}
