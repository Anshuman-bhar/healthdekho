package com.healthdekho.ai;

import java.time.*;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static com.healthdekho.ai.RecommendationController.*;

@Service
class RecommendationService {
    private static final Logger LOG = LoggerFactory.getLogger(RecommendationService.class);
    private final RecommendationStore store;
    private final RecommendationModel provider;
    private final Clock clock;
    private final String deployment;
    private final int dailyLimit;

    RecommendationService(RecommendationStore store, RecommendationModel provider, Clock clock,
                          @Value("${healthdekho.ai.model:}") String deployment,
                          @Value("${healthdekho.ai.daily-limit:20}") int dailyLimit) {
        this.store = store;
        this.provider = provider;
        this.clock = clock;
        this.deployment = deployment.isBlank() ? "unconfigured" : "bedrock:" + deployment;
        this.dailyLimit = dailyLimit;
    }

    Result generate(long owner, Input input) {
        var today = LocalDate.now(clock);
        var dob = input.dob() == null ? store.dob(owner) : input.dob();
        int age = Period.between(dob, today).getYears();
        if (dob.isAfter(today) || age > 125)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date of birth is outside the supported range.");
        // Cost control: bound billable model calls per customer before touching the provider.
        if (store.countSince(owner, clock.instant().minus(Duration.ofHours(24))) >= dailyLimit)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Daily recommendation limit reached. You can still register from the catalog.");
        var candidates = store.candidates(owner, age, today);
        var context = Ranking.context(input, age, candidates);
        String safeJson = Ranking.serialize(context);
        var audit = new RecommendationStore.Audit(owner, age, safeJson, deployment, clock.instant());
        if (candidates.isEmpty()) return store.record(audit, "EMPTY", List.of());

        // No JDBC transaction/connection remains open while the external service is running.
        String output;
        try { output = provider.rank(safeJson); }
        catch (RuntimeException ex) {
            // Class name only: provider messages may echo request content.
            LOG.warn("Recommendation provider failure: {}", ex.getClass().getSimpleName());
            store.record(audit, "PROVIDER_FAILURE", List.of());
            throw unavailable();
        }
        List<Ranking.Choice> choices;
        try { choices = Ranking.validate(output, candidates, context); }
        catch (Ranking.Invalid ex) {
            store.record(audit, "INVALID_OUTPUT", List.of());
            throw unavailable();
        }
        var result = store.record(audit, "SUCCESS", choices);
        if ("STALE".equals(result.outcome()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Product availability changed. Generate a new recommendation.");
        return result;
    }

    private static ResponseStatusException unavailable() {
        // Do not include raw provider text or upstream exceptions in logs or API errors.
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Recommendations are temporarily unavailable. You can still register from the catalog.");
    }

    Result result(long owner, long id) { return store.result(owner, id); }
}
