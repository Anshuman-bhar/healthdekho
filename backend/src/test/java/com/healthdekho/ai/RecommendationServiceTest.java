package com.healthdekho.ai;

import java.time.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;
import static com.healthdekho.ai.RecommendationController.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecommendationServiceTest {
    final Clock clock = Clock.fixed(Instant.parse("2026-11-20T04:00:00Z"), ZoneId.of("Asia/Kolkata"));
    final RecommendationStore store = mock(RecommendationStore.class);
    final Ranking.Candidate candidate = new Ranking.Candidate(202, "HD-HEALTH-001", "HEALTH", 12);
    final Input input = new Input(null, "Health for Ada; sensitive: +91-55555 secret@example.org", 12, "HEALTH");
    static final String OK = """
        {"items":[{"code":"HD-HEALTH-001","rank":1,"reason":"GOAL_MATCH","suitability":"HIGH","rationale":"Family health cover suits your stated health preference."}]}
        """;

    RecommendationService service(RecommendationModel model, List<Ranking.Candidate> options) {
        when(store.dob(3)).thenReturn(LocalDate.of(2000,11,21));
        when(store.candidates(3,25,LocalDate.now(clock))).thenReturn(options);
        when(store.record(any(), any(), anyList())).thenAnswer(args ->
                new Result(7, args.getArgument(1), clock.instant(), List.of()));
        return new RecommendationService(store, model, clock, "synthetic", 20);
    }

    @Test void sendsOnlyCatalogAndControlledPreferences_andAuditsExactlyThatContext() {
        var received = new AtomicReference<String>();
        var svc = service(json -> { received.set(json); return OK; }, List.of(candidate));
        assertThat(svc.generate(3,input).outcome()).isEqualTo("SUCCESS");
        assertThat(received.get()).isEqualTo("""
                {"type":"HEALTH","termMonths":12,"goalTypes":["HEALTH"],"ageBand":"20-29","candidates":[{"code":"HD-HEALTH-001","type":"HEALTH","termMonths":12}]}""");
        var audit = ArgumentCaptor.forClass(RecommendationStore.Audit.class);
        verify(store).record(audit.capture(), eq("SUCCESS"), eq(List.of(new Ranking.Choice(candidate,1,"HIGH",
                "Family health cover suits your stated health preference."))));
        assertThat(audit.getValue().context()).isEqualTo(received.get());
        assertThat(audit.getValue().age()).isEqualTo(25);
        assertThat(audit.getValue().deployment()).isEqualTo("bedrock:synthetic");
    }

    @Test void dropsAnItemWithAFalseClaimButKeepsVerifiedOnes() {
        var other = new Ranking.Candidate(203, "HD-SAV-001", "SAVINGS", 120);
        var mixed = """
            {"items":[{"code":"HD-HEALTH-001","rank":1,"reason":"GOAL_MATCH","suitability":"HIGH","rationale":"Family health cover suits your stated health preference."},
                      {"code":"HD-SAV-001","rank":2,"reason":"TERM_MATCH","suitability":"MEDIUM","rationale":"This savings plan has the same term you asked about."}]}""";
        var svc = service(json -> mixed, List.of(candidate, other));
        assertThat(svc.generate(3,input).outcome()).isEqualTo("SUCCESS");
        verify(store).record(any(), eq("SUCCESS"), eq(List.of(new Ranking.Choice(candidate,1,"HIGH",
                "Family health cover suits your stated health preference."))));
    }

    @Test void acceptsRationaleThatQuotesAGivenTermButRejectsInventedNumbers() {
        var svc = service(json -> OK.replace("Family health cover suits your stated health preference.",
                "This health plan matches your preferred 12 month term."), List.of(candidate));
        assertThat(svc.generate(3,input).outcome()).isEqualTo("SUCCESS");
        var invented = service(json -> OK.replace("Family health cover suits your stated health preference.",
                "This health plan pays 500000 and matches your goals."), List.of(candidate));
        assertThatThrownBy(() -> invented.generate(3,input)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void dailyLimitStopsBillableCallsBeforeProvider() {
        var model = mock(RecommendationModel.class);
        var svc = service(model, List.of(candidate));
        when(store.countSince(eq(3L), any())).thenReturn(20L);
        assertThatThrownBy(() -> svc.generate(3,input)).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(429));
        verifyNoInteractions(model);
        verify(store, never()).record(any(), any(), anyList());
    }

    @Test void emptySkipsProvider() {
        var model = mock(RecommendationModel.class);
        assertThat(service(model,List.of()).generate(3,input).outcome()).isEqualTo("EMPTY");
        verifyNoInteractions(model);
        verify(store).record(any(),eq("EMPTY"),eq(List.of()));
    }

    @Test void providerFailureNeverReturnsStaticOffersOrErrorBody() {
        var svc = service(json -> { throw new RuntimeException("upstream-private"); },List.of(candidate));
        assertThatThrownBy(() -> svc.generate(3,input)).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> { assertThat(ex.getStatusCode().value()).isEqualTo(503); assertThat(ex.getMessage()).doesNotContain("upstream-private"); });
        verify(store).record(any(),eq("PROVIDER_FAILURE"),eq(List.of()));
    }

    @ParameterizedTest @ValueSource(strings = {"unknown","duplicate","bad-rank","extra-property","prose","suitability","empty","trailing-json","duplicate-key","digits","promise","missing-rationale","short-rationale"})
    void invalidResponsesAuditedButNeverSavedAsOffers(String testCase) {
        String item = "{\"code\":\"HD-HEALTH-001\",\"rank\":2,\"reason\":\"ELIGIBLE\",\"suitability\":\"HIGH\",\"rationale\":\"Covers the family health preference well.\"}";
        String invalid = switch(testCase) {
            case "unknown" -> OK.replace("HD-HEALTH-001","INVENTED");
            case "duplicate" -> OK.replace("}]", "}," + item + "]");
            case "bad-rank" -> OK.replace(":1",":2");
            case "extra-property" -> OK.replace("\"reason\":","\"premium\":1,\"reason\":");
            case "prose" -> OK.replace("GOAL_MATCH","Pays guaranteed benefits");
            case "suitability" -> OK.replace("HIGH","GUARANTEED");
            case "trailing-json" -> OK + "{}";
            case "duplicate-key" -> OK.replace("\"rank\":1","\"rank\":2,\"rank\":1");
            case "digits" -> OK.replace("Family health cover suits","Family health cover for 5 lakh suits");
            case "promise" -> OK.replace("suits your stated","gives guaranteed value for your stated");
            case "missing-rationale" -> OK.replace(",\"rationale\":\"Family health cover suits your stated health preference.\"","");
            case "short-rationale" -> OK.replace("Family health cover suits your stated health preference.","Good fit.");
            default -> "{\"items\":[]}";
        };
        var svc = service(json -> invalid,List.of(candidate));
        assertThatThrownBy(() -> svc.generate(3,input)).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
        verify(store).record(any(),eq("INVALID_OUTPUT"),eq(List.of()));
    }

    @Test void rejectsFactuallyFalseRationale() {
        var svc = service(json -> OK.replace("GOAL_MATCH","TERM_MATCH"),List.of(candidate));
        assertThatThrownBy(() -> svc.generate(3,new Input(null,null,24,"HEALTH")))
                .isInstanceOf(ResponseStatusException.class);
        verify(store).record(any(),eq("INVALID_OUTPUT"),eq(List.of()));
    }

    @Test void staleCatalogAfterAValidAnswerIsAConflictNotAnOffer() {
        var svc = service(json -> OK, List.of(candidate));
        doReturn(new Result(7, "STALE", clock.instant(), List.of())).when(store).record(any(), eq("SUCCESS"), anyList());
        assertThatThrownBy(() -> svc.generate(3,input)).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(409));
    }

    @Test void rejectsAnImplausiblyOldDobAndAnUnconfiguredDeploymentIsLabelled() {
        var model = mock(RecommendationModel.class);
        var svc = new RecommendationService(store,model,clock,"",20);
        assertThatThrownBy(() -> svc.generate(3,new Input(LocalDate.now(clock).minusYears(126),null,null,null)))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(model);

        when(store.dob(3)).thenReturn(LocalDate.of(2000,11,21));
        when(store.candidates(3,25,LocalDate.now(clock))).thenReturn(List.of());
        svc.generate(3,input);
        var audit = ArgumentCaptor.forClass(RecommendationStore.Audit.class);
        verify(store).record(audit.capture(),eq("EMPTY"),eq(List.of()));
        assertThat(audit.getValue().deployment()).isEqualTo("unconfigured");
    }

    @Test void resultIsReadThroughTheStoreForTheSameOwner() {
        var stored = new Result(9, "SUCCESS", clock.instant(), List.of());
        when(store.result(3,9)).thenReturn(stored);
        assertThat(new RecommendationService(store,mock(RecommendationModel.class),clock,"synthetic",20).result(3,9)).isSameAs(stored);
    }

    @Test void rejectsFutureDobBeforeProviderOrDatabase() {
        var model = mock(RecommendationModel.class);
        var svc = new RecommendationService(store,model,clock,"synthetic",20);
        assertThatThrownBy(() -> svc.generate(3,new Input(LocalDate.now(clock).plusDays(1),null,null,null)))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(store,model);
    }
}
