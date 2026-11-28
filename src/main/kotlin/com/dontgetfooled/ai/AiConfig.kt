package com.dontgetfooled.ai

import com.dontgetfooled.config.DgfProperties
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient

@Configuration
class AiConfig {

    @Bean
    fun aiClient(props: DgfProperties, objectMapper: ObjectMapper): AiClient =
        when (props.ai.provider) {
            "anthropic" -> {
                val anthropic = props.ai.anthropic
                require(anthropic.apiKey.isNotBlank()) {
                    "AI_PROVIDER=anthropic requires ANTHROPIC_API_KEY to be set"
                }
                val requestFactory = SimpleClientHttpRequestFactory().apply {
                    setConnectTimeout(5_000)
                    setReadTimeout(30_000)
                }
                val restClient = RestClient.builder()
                    .baseUrl(anthropic.baseUrl)
                    .requestFactory(requestFactory)
                    .defaultHeader("x-api-key", anthropic.apiKey)
                    .defaultHeader("anthropic-version", "2023-06-01")
                    .build()
                AnthropicAiClient(restClient, anthropic.model, objectMapper)
            }
            "rule-based" -> RuleBasedAiClient()
            else -> error("Unknown AI provider '${props.ai.provider}'. Use 'anthropic' or 'rule-based'.")
        }
}
