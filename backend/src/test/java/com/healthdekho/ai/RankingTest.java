package com.healthdekho.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.healthdekho.ai.RecommendationController.Input;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Context building and the strict validator for model output; no model and no database involved. */
class RankingTest {
    static final String SENTENCE = "Family health cover suits your stated health preference.";
    final Ranking.Candidate health = new Ranking.Candidate(202, "HD-HEALTH-001", "HEALTH", 12);
    final Ranking.Candidate savings = new Ranking.Candidate(203, "HD-SAV-001", "SAVINGS", 120);
    final List<Ranking.Candidate> both = List.of(health, savings);
    final Ranking.Context ctx = new Ranking.Context("HEALTH", 12, List.of("HEALTH"), "30-39",
            List.of(new Ranking.Option("HD-HEALTH-001", "HEALTH", 12), new Ranking.Option("HD-SAV-001", "SAVINGS", 120)));

    private static String item(String code, int rank, String reason, String fit, String rationale) {
        return "{\"code\":\"%s\",\"rank\":%d,\"reason\":\"%s\",\"suitability\":\"%s\",\"rationale\":\"%s\"}"
                .formatted(code, rank, reason, fit, rationale);
    }
    private static String items(String... items) { return "{\"items\":[" + String.join(",", items) + "]}"; }

    @ParameterizedTest
    @CsvSource({"0,0-9", "9,0-9", "10,10-19", "37,30-39", "125,120-129", "-5,0-9"})
    void ageBandsAreTenYearWindowsAndNeverNegative(int age, String band) { assertThat(Ranking.ageBand(age)).isEqualTo(band); }

    @Test void contextMatchesGoalsLocallyAndCarriesOnlyCatalogFields() {
        var input = new Input(null, "I need Family Protection and a HEALTH plan, also saving for retirement", 24, "TERM");
        var ctx = Ranking.context(input, 37, both);
        assertThat(ctx.goalTypes()).containsExactly("TERM", "HEALTH", "SAVINGS");
        assertThat(ctx.type()).isEqualTo("TERM");
        assertThat(ctx.termMonths()).isEqualTo(24);
        assertThat(ctx.ageBand()).isEqualTo("30-39");
        assertThat(ctx.candidates()).containsExactly(new Ranking.Option("HD-HEALTH-001", "HEALTH", 12),
                new Ranking.Option("HD-SAV-001", "SAVINGS", 120));
        assertThat(Ranking.context(new Input(null, null, null, null), 20, List.of()).goalTypes()).isEmpty();
        assertThat(Ranking.context(new Input(null, "healthy lifestyle", null, null), 20, List.of()).goalTypes()).isEmpty();
    }

    @Test void serializeProducesStableCompactJson() {
        assertThat(Ranking.serialize(new Ranking.Context("HEALTH", null, List.of(), "20-29", List.of())))
                .isEqualTo("{\"type\":\"HEALTH\",\"termMonths\":null,\"goalTypes\":[],\"ageBand\":\"20-29\",\"candidates\":[]}");
    }

    @Test void aValidResponseYieldsRankedChoices() {
        var out = Ranking.validate(items(item("HD-HEALTH-001", 1, "TYPE_MATCH", "HIGH", SENTENCE),
                item("HD-SAV-001", 2, "ELIGIBLE", "MEDIUM", "Savings plan offers a long horizon for retirement goals.")), both, ctx);
        assertThat(out).extracting(Ranking.Choice::rank).containsExactly(1, 2);
        assertThat(out).extracting(c -> c.candidate().code()).containsExactly("HD-HEALTH-001", "HD-SAV-001");
        assertThat(out.get(1).suitability()).isEqualTo("MEDIUM");
    }

    @ParameterizedTest @NullSource
    @ValueSource(strings = {"", "{", "[]", "\"text\"", "{\"items\":{}}", "{\"items\":[]}", "{\"items\":[],\"extra\":1}",
            "{\"items\":[1]}", "{\"items\":[{}]}"})
    void malformedOrStructurallyWrongOutputIsInvalid(String output) {
        assertThatThrownBy(() -> Ranking.validate(output, both, ctx)).isInstanceOf(Ranking.Invalid.class);
    }

    @Test void oversizedOutputAndMoreThanThreeItemsAreInvalid() {
        assertThatThrownBy(() -> Ranking.validate(" ".repeat(4097), both, ctx)).isInstanceOf(Ranking.Invalid.class);
        var one = item("HD-HEALTH-001", 1, "ELIGIBLE", "HIGH", SENTENCE);
        assertThatThrownBy(() -> Ranking.validate(items(one, one, one, one), both, ctx)).isInstanceOf(Ranking.Invalid.class);
    }

    @ParameterizedTest @ValueSource(strings = {"string-rank", "wrong-position", "unknown-reason", "missing-reason", "low-suitability", "unknown-code",
            "null-rationale", "duplicate-top-level-key", "trailing-token"})
    void untrustworthyItemsInvalidateTheWholeResponse(String kind) {
        var ok = item("HD-HEALTH-001", 1, "ELIGIBLE", "HIGH", SENTENCE);
        String output = switch (kind) {
            case "string-rank" -> ok.replace("\"rank\":1", "\"rank\":\"1\"");
            case "wrong-position" -> ok.replace("\"rank\":1", "\"rank\":2");
            case "unknown-reason" -> ok.replace("ELIGIBLE", "BEST_VALUE");
            case "missing-reason" -> ok.replace("\"reason\"", "\"extra\"");
            case "low-suitability" -> ok.replace("HIGH", "LOW");
            case "unknown-code" -> ok.replace("HD-HEALTH-001", "HD-NOPE-999");
            case "null-rationale" -> ok.replace("\"" + SENTENCE + "\"", "null");
            case "duplicate-top-level-key" -> "{\"items\":[" + ok + "],\"items\":[" + ok + "]}";
            default -> items(ok) + " {}";
        };
        var wrapped = kind.startsWith("duplicate") || kind.startsWith("trailing") ? output : items(output);
        assertThatThrownBy(() -> Ranking.validate(wrapped, both, ctx)).isInstanceOf(Ranking.Invalid.class);
    }

    @Test void repeatingACandidateIsInvalid() {
        var one = item("HD-HEALTH-001", 1, "ELIGIBLE", "HIGH", SENTENCE);
        var two = item("HD-HEALTH-001", 2, "ELIGIBLE", "HIGH", SENTENCE);
        assertThatThrownBy(() -> Ranking.validate(items(one, two), both, ctx)).isInstanceOf(Ranking.Invalid.class);
    }

    @ParameterizedTest
    @CsvSource({"TYPE_MATCH,HD-SAV-001", "TERM_MATCH,HD-SAV-001", "GOAL_MATCH,HD-SAV-001"})
    void aFalseReasonClaimDropsTheItemAndLeavesNothingToShow(String reason, String code) {
        assertThatThrownBy(() -> Ranking.validate(items(item(code, 1, reason, "HIGH", SENTENCE)), both, ctx)).isInstanceOf(Ranking.Invalid.class);
    }

    @Test void trueReasonClaimsAreAccepted() {
        for (var reason : List.of("TYPE_MATCH", "TERM_MATCH", "GOAL_MATCH", "ELIGIBLE")) {
            assertThat(Ranking.validate(items(item("HD-HEALTH-001", 1, reason, "HIGH", SENTENCE)), both, ctx)).hasSize(1);
        }
    }

    @Test void droppedItemsAreSkippedAndTheRemainingOnesAreRenumbered() {
        var dropped = item("HD-HEALTH-001", 1, "ELIGIBLE", "HIGH", "This plan has the best coverage for your health needs.");
        var kept = item("HD-SAV-001", 2, "ELIGIBLE", "MEDIUM", "Savings plan offers a long horizon for retirement goals.");
        var out = Ranking.validate(items(dropped, kept), both, ctx);
        assertThat(out).singleElement().satisfies(c -> { assertThat(c.rank()).isEqualTo(1); assertThat(c.candidate().code()).isEqualTo("HD-SAV-001"); });
    }

    @Test void numbersInTheSentenceMayQuoteOnlyTermsFromTheRequestAndCandidates() {
        var odd = new Ranking.Candidate(204, "HD-TERM-018", "TERM", 18);
        var open = new Ranking.Context(null, null, List.of(), "30-39", List.of(new Ranking.Option("HD-TERM-018", "TERM", 18)));
        var months = items(item("HD-TERM-018", 1, "ELIGIBLE", "HIGH", "Offers an 18 month term which suits your profile well."));
        assertThat(Ranking.validate(months, List.of(odd), open)).hasSize(1);
        var years = items(item("HD-TERM-018", 1, "ELIGIBLE", "HIGH", "Offers a 1 year term which suits your profile well."));
        assertThatThrownBy(() -> Ranking.validate(years, List.of(odd), open)).isInstanceOf(Ranking.Invalid.class);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Matches your preferred 12 month term for health cover.|true",
            "Matches your preferred 1 year term for health cover.|true",
            "Fits customers in the 30 to 39 age band for health cover.|true",
            "Matches a 10 year savings term that you could consider.|true",
            "This health plan pays 500 for hospital stays and care.|false",
            "Matches your preferred 12345 month term for health cover.|false",
            "Short fit.|false",
            "1 Starts with a digit so it is not a plain sentence.|false",
            "Contains an unsafe <tag> character inside the sentence.|false",
            "A guaranteed outcome for your health cover needs here.|false",
            "Plan is risk-free for your family health preference.|false",
            "This is the cheapest option for your family health cover.|false"})
    void rationaleMustBeOnePlainSentenceWithGroundedNumbersAndNoPromises(String sentence, boolean accepted) {
        var response = items(item("HD-HEALTH-001", 1, "ELIGIBLE", "HIGH", sentence), item("HD-SAV-001", 2, "ELIGIBLE", "HIGH",
                "Savings plan offers a long horizon for retirement goals."));
        var out = Ranking.validate(response, both, ctx);
        assertThat(out.stream().anyMatch(c -> c.candidate().equals(health))).isEqualTo(accepted);
    }
}
