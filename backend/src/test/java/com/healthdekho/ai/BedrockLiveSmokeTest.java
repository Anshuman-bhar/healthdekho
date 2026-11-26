package com.healthdekho.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Live Amazon Bedrock call using synthetic data and the AWS default credential chain.
 * Opt in with RUN_AI_SMOKE=true, AWS_REGION and BEDROCK_MODEL_ID. Never part of CI.
 */
class BedrockLiveSmokeTest {
    @Test @EnabledIfEnvironmentVariable(named = "RUN_AI_SMOKE", matches = "true")
    void bedrockRanksSyntheticProductsThroughStrictValidation() {
        var env = System.getenv();
        var model = new RecommendationProvider().recommendationModel(
                env.getOrDefault("AWS_REGION", ""), env.getOrDefault("BEDROCK_MODEL_ID", ""), 600);
        var candidates = List.of(new Ranking.Candidate(1, "SYNTHETIC-HEALTH", "HEALTH", 12),
                new Ranking.Candidate(2, "SYNTHETIC-SAVINGS", "SAVINGS", 120),
                new Ranking.Candidate(3, "SYNTHETIC-TERM", "TERM", 240));
        var input = new RecommendationController.Input(null, "retirement savings", 120, "SAVINGS");
        var ctx = Ranking.context(input, 41, candidates);
        var raw = model.rank(Ranking.serialize(ctx));
        System.out.println("LIVE-BEDROCK raw: " + raw);
        var result = Ranking.validate(raw, candidates, ctx);
        assertThat(result).isNotEmpty();
        assertThat(result.get(0).candidate().code()).isEqualTo("SYNTHETIC-SAVINGS");
        result.forEach(c -> System.out.println("LIVE-BEDROCK rank " + c.rank() + " " + c.candidate().code() + ": " + c.rationale()));
    }
}
