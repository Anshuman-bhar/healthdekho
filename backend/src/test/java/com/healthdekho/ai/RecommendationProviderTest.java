package com.healthdekho.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Provider wiring that does not need AWS: fail-closed configuration and fence stripping. */
class RecommendationProviderTest {
    private static final String JSON = "{\"items\":[]}";

    @ParameterizedTest
    @CsvSource({"'',''", "us-east-1,''", "'',some.model-v1", "'  ',some.model-v1"})
    void incompleteConfigurationYieldsAModelThatFailsClosed(String region, String model) {
        var unconfigured = new RecommendationProvider().recommendationModel(region, model, 600);
        assertThatThrownBy(() -> unconfigured.rank(JSON)).isInstanceOf(IllegalStateException.class).hasMessage("Provider not configured");
    }

    @Test void completeConfigurationBuildsTheBedrockModelWithoutCallingAws() {
        assertThat(new RecommendationProvider().recommendationModel("us-east-1", "some.model-v1", 600)).isNotNull();
    }

    @Test void stripFenceLeavesPlainJsonAlone() {
        assertThat(RecommendationProvider.stripFence(null)).isNull();
        assertThat(RecommendationProvider.stripFence("  " + JSON + "\n")).isEqualTo(JSON);
    }

    @Test void stripFenceRemovesAClosedFenceWithOrWithoutLanguageTag() {
        assertThat(RecommendationProvider.stripFence("```json\n" + JSON + "\n```")).isEqualTo(JSON);
        assertThat(RecommendationProvider.stripFence("```\n" + JSON + "\n```")).isEqualTo(JSON);
    }

    @Test void stripFenceKeepsMalformedFencesSoTheStrictValidatorRejectsThem() {
        assertThat(RecommendationProvider.stripFence("```" + JSON)).isEqualTo("```" + JSON);
        assertThat(RecommendationProvider.stripFence("```json\n" + JSON)).isEqualTo("```json\n" + JSON);
    }
}
