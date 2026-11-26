package com.healthdekho.ai;

import java.time.Duration;
import java.util.List;
import org.springframework.ai.bedrock.converse.BedrockChatOptions;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;

@Configuration(proxyBeanMethods = false)
class RecommendationProvider {
    static final String VERSION = "bedrock-rank-v2";
    static final String INSTRUCTIONS = """
        You rank insurance products for a customer. Use only the product codes in the input JSON.
        Output only JSON, no markdown: {"items":[{"code":"...","rank":1,"suitability":"HIGH","reason":"ELIGIBLE","rationale":"..."}]}.
        Return one to three distinct candidates with ranks 1, 2, 3 in order. suitability is HIGH or MEDIUM.
        reason must be true: TYPE_MATCH if the candidate type equals the requested type; TERM_MATCH if its
        termMonths equals the requested termMonths; GOAL_MATCH if its type is in goalTypes; otherwise ELIGIBLE.
        rationale is one plain sentence of 20 to 200 characters explaining why the product fits the customer's
        stated preferences and age band. Use digits only for term lengths or the age band given in the input.
        Never mention prices, returns, guarantees, or any fact not in the input.
        """;

    @Bean @Lazy
    RecommendationModel recommendationModel(
            @Value("${healthdekho.ai.region:}") String region,
            @Value("${healthdekho.ai.model:}") String model,
            @Value("${healthdekho.ai.max-tokens:600}") int maxTokens) {
        if (region.isBlank() || model.isBlank()) return context -> { throw new IllegalStateException("Provider not configured"); };
        // Credentials come from the AWS default provider chain (environment, profile/SSO, or an attached IAM role).
        var chat = BedrockProxyChatModel.builder()
                .credentialsProvider(DefaultCredentialsProvider.builder().build())
                .region(Region.of(region))
                .connectionTimeout(Duration.ofSeconds(5))
                .timeout(Duration.ofSeconds(25))
                .defaultOptions(BedrockChatOptions.builder().model(model).maxTokens(maxTokens).temperature(0.0).build())
                .build();
        return adapt(chat);
    }

    static RecommendationModel adapt(ChatModel chat) {
        return context -> stripFence(chat.call(new Prompt(List.of(new SystemMessage(INSTRUCTIONS), new UserMessage(context))))
                .getResult().getOutput().getText());
    }

    // Some models wrap JSON in a markdown fence even when told not to; the strict validator still checks the content.
    static String stripFence(String text) {
        if (text == null) return null;
        var t = text.strip();
        if (t.startsWith("```")) {
            int open = t.indexOf('\n');
            int close = t.lastIndexOf("```");
            if (open > 0 && close > open) t = t.substring(open + 1, close).strip();
        }
        return t;
    }
}
