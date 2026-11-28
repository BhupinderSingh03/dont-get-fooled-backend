package com.dontgetfooled.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AnthropicAiClientTest {

    @Test
    fun `extracts JSON wrapped in code fences`() {
        val text = "Here you go:\n```json\n{\"verdict\":\"SUSPICIOUS\"}\n```"
        assertEquals("{\"verdict\":\"SUSPICIOUS\"}", AnthropicAiClient.extractJson(text))
    }

    @Test
    fun `fails when there is no JSON`() {
        assertFailsWith<IllegalArgumentException> { AnthropicAiClient.extractJson("sorry, I can't") }
    }

    @Test
    fun `stricter review decision wins`() {
        assertEquals(ReviewDecision.HUMAN_REVIEW, ReviewDecision.PUBLISH.strictest(ReviewDecision.HUMAN_REVIEW))
        assertEquals(ReviewDecision.NEEDS_CHANGES, ReviewDecision.NEEDS_CHANGES.strictest(ReviewDecision.PUBLISH))
    }
}
