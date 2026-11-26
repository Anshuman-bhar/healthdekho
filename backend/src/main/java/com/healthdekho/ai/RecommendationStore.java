package com.healthdekho.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.healthdekho.core.Customer;
import com.healthdekho.core.CustomerRepository;
import com.healthdekho.core.RecommendationSelection;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.healthdekho.ai.RecommendationController.*;

/** Persistence facade for recommendations, built on Spring Data JPA repositories. */
@Repository
class RecommendationStore implements RecommendationSelection {
    private final CustomerRepository customers;
    private final CatalogProductRepository catalog;
    private final RecommendationRequestRepository requests;
    private final RecommendationItemRepository items;
    private final Clock clock;

    RecommendationStore(CustomerRepository customers, CatalogProductRepository catalog,
                        RecommendationRequestRepository requests, RecommendationItemRepository items, Clock clock) {
        this.customers = customers; this.catalog = catalog; this.requests = requests; this.items = items; this.clock = clock;
    }

    LocalDate dob(long owner) {
        return customers.findById(owner).map(Customer::getDob).orElseThrow(RecommendationStore::missing);
    }

    List<Ranking.Candidate> candidates(long owner, int age, LocalDate today) {
        return catalog.findCandidates(owner, age, today).stream()
                .map(p -> new Ranking.Candidate(p.id, p.code, p.type, p.termMonths)).toList();
    }

    long countSince(long owner, Instant since) {
        return requests.countByCustomerIdAndCreatedAtGreaterThanEqual(owner, since);
    }

    record Audit(long owner, int age, String context, String deployment, Instant time) {}

    @Transactional
    public Result record(Audit audit, String outcome, List<Ranking.Choice> choices) {
        if (!choices.isEmpty()) {
            var current = candidates(audit.owner, audit.age, LocalDate.now(clock));
            if (choices.stream().anyMatch(choice -> !current.contains(choice.candidate()))) {
                outcome = "STALE";
                choices = List.of();
            }
        }
        var request = requests.save(new RecommendationRequest(audit.owner, audit.age, asJson(audit.context),
                audit.deployment, RecommendationProvider.VERSION, audit.time, outcome));
        for (var choice : choices) {
            items.save(new RecommendationItem(request.id, choice.candidate().id(), choice.rank(),
                    choice.rationale(), choice.suitability()));
        }
        return result(audit.owner, request.id);
    }

    private static Map<String, Object> asJson(String context) {
        try { return Ranking.JSON.readValue(context, new TypeReference<>() {}); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot store prompt context"); }
    }

    @Transactional(readOnly = true)
    Result result(long owner, long id) {
        var head = requests.findByIdAndCustomerId(id, owner).orElseThrow(RecommendationStore::missing);
        var rows = items.findByRequestIdOrderByRankOrder(id);
        var products = catalog.findAllById(rows.stream().map(i -> i.productId).toList()).stream()
                .collect(Collectors.toMap(p -> p.id, Function.identity()));
        var result = rows.stream().map(i -> {
            var p = products.get(i.productId);
            return new Item(i.id, p.id, p.code, p.name, p.type, p.termMonths, p.frequency,
                    p.premium.toPlainString(), p.sumInsured.toPlainString(), i.rankOrder, i.rationale,
                    i.suitability, i.selectedForRegistration);
        }).toList();
        return new Result(id, head.outcome, head.createdAt, result);
    }

    @Override
    @Transactional(readOnly = true)
    public void verify(long customerId, long productId, long itemId) {
        var item = items.findSelectable(customerId, productId, itemId).orElseThrow(RecommendationStore::missing);
        if (item.selectedForRegistration) throw used();
    }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public void select(long customerId, long productId, long itemId) {
        if (items.markSelected(customerId, productId, itemId) != 1) { verify(customerId, productId, itemId); throw used(); }
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Recommendation resource not found.");
    }
    private static ResponseStatusException used() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Recommendation already selected.");
    }
}
