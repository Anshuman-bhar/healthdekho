package com.healthdekho.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Spring Data JPA persistence of recommendations against real PostgreSQL. Needs a disposable DB (TEST_DB_URL). */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
@SpringBootTest
class RecommendationStoreIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", ""));
        registry.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/demo");
        registry.add("app.jwt-key", () -> "dGVzdC1vbmx5LWtleS0zMi1ieXRlcy1sb25nLXRlc3Q=");
        registry.add("healthdekho.ai.region", () -> "");
        registry.add("healthdekho.ai.model", () -> "");
    }

    static final long AARAV = 1001, MEERA = 1002;
    @Autowired RecommendationStore store;
    @Autowired PlatformTransactionManager transactions;

    private RecommendationStore.Audit audit() {
        return new RecommendationStore.Audit(AARAV, 36,
                "{\"type\":\"HEALTH\",\"termMonths\":12,\"goalTypes\":[],\"ageBand\":\"30-39\",\"candidates\":[]}",
                "bedrock:test", Instant.now());
    }

    @Test void candidatesExcludeHeldProductsAndPersistedItemsCanBeSelectedOnceByTheOwnerOnly() {
        var today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        var candidates = store.candidates(AARAV, 36, today);
        assertThat(candidates).extracting(Ranking.Candidate::code).contains("HD-HEALTH-001").doesNotContain("HD-TERM-001");

        var health = candidates.stream().filter(c -> c.code().equals("HD-HEALTH-001")).findFirst().orElseThrow();
        var saved = store.record(audit(), "SUCCESS",
                List.of(new Ranking.Choice(health, 1, "HIGH", "Family health cover suits your stated health preference.")));
        assertThat(saved.outcome()).isEqualTo("SUCCESS");
        assertThat(saved.items()).hasSize(1);
        var item = saved.items().get(0);
        assertThat(item.code()).isEqualTo("HD-HEALTH-001");
        assertThat(item.premium()).isEqualTo("18000.00");
        assertThat(item.selected()).isFalse();
        assertThat(store.result(AARAV, saved.id()).items()).hasSize(1);

        // Another customer can neither read the result nor claim the item.
        assertThatThrownBy(() -> store.result(MEERA, saved.id())).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> store.verify(MEERA, item.productId(), item.id())).isInstanceOf(ResponseStatusException.class);

        store.verify(AARAV, item.productId(), item.id());
        var tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(s -> store.select(AARAV, item.productId(), item.id()));
        assertThat(store.result(AARAV, saved.id()).items().get(0).selected()).isTrue();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> store.select(AARAV, item.productId(), item.id())))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(409));
    }

    @Test void countsRecentRequestsAndRecordsStaleWithoutItems() {
        var before = store.countSince(AARAV, Instant.now().minusSeconds(60));
        var stale = store.record(audit(), "SUCCESS",
                List.of(new Ranking.Choice(new Ranking.Candidate(999999L, "NOT-IN-CATALOG", "HEALTH", 12), 1, "HIGH",
                        "This product is not in the catalog at all.")));
        assertThat(stale.outcome()).isEqualTo("STALE");
        assertThat(stale.items()).isEmpty();
        assertThat(store.countSince(AARAV, Instant.now().minusSeconds(60))).isEqualTo(before + 1);
    }
}
