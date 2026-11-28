package com.dontgetfooled.ai

/**
 * Keyword-based stand-in for an AI model. Needs no API key, so it is used for
 * local development, tests, and as a fallback when the AI provider fails.
 */
class RuleBasedAiClient : AiClient {

    private val scamSignals = mapOf(
        "kyc" to "Asks you to update KYC through a link or call; banks don't do this",
        "otp" to "Mentions an OTP; never share an OTP with anyone",
        "digital arrest" to "\"Digital arrest\" is not a real legal process in India",
        "lottery" to "Promises a lottery or prize you never entered",
        "you have won" to "Promises a prize you never entered",
        "refund" to "Unexpected refund offers are a common way to get your bank details",
        "blocked" to "Threatens that your account or SIM will be blocked",
        "urgent" to "Creates urgency so you act before thinking",
        "click" to "Pushes you to click a link",
        "work from home" to "Easy work-from-home offers often ask for a deposit later",
        "part time job" to "Part-time job offers via WhatsApp/Telegram are a common scam",
        "investment" to "Promises investment returns from an unknown sender",
        "guaranteed return" to "Guaranteed high returns are a classic fraud sign",
        "customs" to "Parcel or customs fees requested over phone/WhatsApp",
        "electricity" to "Threat to cut electricity tonight unless you pay now",
        "apk" to "Asks you to install an APK file, which can take over your phone",
        "screen share" to "Asks you to share your screen or install AnyDesk/TeamViewer",
        "anydesk" to "Asks you to install remote-access apps",
        "upi pin" to "You never need a UPI PIN to *receive* money",
    )

    override fun checkMessage(message: String): ScamCheckResult {
        val text = message.lowercase()
        val hits = scamSignals.filterKeys { it in text }
        val verdict = when {
            hits.size >= 2 -> ScamVerdict.LIKELY_SCAM
            hits.size == 1 -> ScamVerdict.SUSPICIOUS
            else -> ScamVerdict.LIKELY_SAFE
        }
        val reasons = if (hits.isEmpty()) {
            listOf("No common scam patterns found. That doesn't guarantee it's safe.")
        } else {
            hits.values.toList()
        }
        return ScamCheckResult(
            verdict = verdict,
            reasons = reasons,
            advice = defaultAdvice,
            searchKeywords = hits.keys.toList(),
        )
    }

    override fun reviewPost(input: PostReviewInput): PostReviewResult {
        val notes = mutableListOf<String>()
        var decision = ReviewDecision.PUBLISH
        if (input.protectionSteps.isEmpty()) {
            notes += "Add at least one step readers can take to protect themselves."
            decision = decision.strictest(ReviewDecision.NEEDS_CHANGES)
        }
        return PostReviewResult(
            decision = decision,
            notes = notes,
            // No AI summary: pages fall back to a cleanly shortened version of the trick
            summary = null,
            cardPoints = input.protectionSteps.take(5),
        )
    }

    companion object {
        val defaultAdvice = listOf(
            "Don't click links or call numbers from the message.",
            "Never share OTP, UPI PIN, card or bank details.",
            "Verify by calling the official number from the bank's or company's website.",
            "If you lost money, call 1930 or report at cybercrime.gov.in as soon as possible.",
        )
    }
}
