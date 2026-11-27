package com.healthdekho.ai;

import static com.healthdekho.core.Fixtures.assertStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.healthdekho.core.CustomerRepository;
import com.healthdekho.core.Fixtures;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Recommendation persistence rules (stale detection, ownership, single selection) against mocked repositories. */
class RecommendationStoreTest {
    static final long OWNER = 1001;
    static final String CONTEXT = "{\"type\":\"HEALTH\",\"termMonths\":12,\"goalTypes\":[],\"ageBand\":\"30-39\",\"candidates\":[]}";
    final Clock clock = Clock.fixed(Instant.parse("2026-11-20T04:00:00Z"), ZoneId.of("Asia/Kolkata"));
    final LocalDate today = LocalDate.now(clock);
    final CustomerRepository people = mock(CustomerRepository.class);
    final CatalogProductRepository catalog = mock(CatalogProductRepository.class);
    final RecommendationRequestRepository requests = mock(RecommendationRequestRepository.class);
    final RecommendationItemRepository items = mock(RecommendationItemRepository.class);
    final RecommendationStore store = new RecommendationStore(people, catalog, requests, items, clock);
    final RecommendationStore.Audit audit = new RecommendationStore.Audit(OWNER, 36, CONTEXT, "bedrock:test", clock.instant());
    final CatalogProduct product = product();
    final Ranking.Candidate candidate = new Ranking.Candidate(202, "HD-HEALTH-001", "HEALTH", 12);

    private static CatalogProduct product() {
        var p = new CatalogProduct();
        p.id = 202L; p.code = "HD-HEALTH-001"; p.name = "Family Health Cover"; p.type = "HEALTH"; p.termMonths = 12;
        p.frequency = "MONTHLY"; p.premium = new BigDecimal("18000.00"); p.sumInsured = new BigDecimal("500000.00");
        p.minAge = 18; p.maxAge = 65; p.active = true;
        return p;
    }

    /** Saving a request assigns it id 7 and makes it readable by its owner, like the real repository would. */
    private AtomicReference<RecommendationRequest> persistRequests() {
        var saved = new AtomicReference<RecommendationRequest>();
        when(requests.save(any(RecommendationRequest.class))).thenAnswer(a -> {
            RecommendationRequest r = a.getArgument(0);
            r.id = 7L;
            saved.set(r);
            return r;
        });
        when(requests.findByIdAndCustomerId(eq(7L), eq(OWNER))).thenAnswer(a -> Optional.ofNullable(saved.get()));
        return saved;
    }

    @Test void dobComesFromTheCustomerAndAnUnknownCustomerIsNotFound() {
        when(people.findById(OWNER)).thenReturn(Optional.of(Fixtures.customer(OWNER, "a@b.co", "h", "Aarav", LocalDate.parse("1990-04-15"), true)));
        assertThat(store.dob(OWNER)).isEqualTo("1990-04-15");
        assertStatus(() -> store.dob(999), HttpStatus.NOT_FOUND);
    }

    @Test void candidatesAreMappedFromTheCatalogAndRequestsAreCountedPerCustomer() {
        when(catalog.findCandidates(OWNER, 36, today)).thenReturn(List.of(product));
        assertThat(store.candidates(OWNER, 36, today)).containsExactly(candidate);
        var since = clock.instant().minusSeconds(60);
        when(requests.countByCustomerIdAndCreatedAtGreaterThanEqual(OWNER, since)).thenReturn(3L);
        assertThat(store.countSince(OWNER, since)).isEqualTo(3);
    }

    @Test void recordPersistsTheAuditAndEachChoiceThenReturnsTheStoredResult() {
        persistRequests();
        when(catalog.findCandidates(OWNER, 36, today)).thenReturn(List.of(product));
        var row = new RecommendationItem(7, 202, 1, "Family health cover suits your stated health preference.", "HIGH");
        row.id = 11L;
        when(items.findByRequestIdOrderByRankOrder(7L)).thenReturn(List.of(row));
        when(catalog.findAllById(List.of(202L))).thenReturn(List.of(product));

        var result = store.record(audit, "SUCCESS", List.of(new Ranking.Choice(candidate, 1, "HIGH", row.rationale)));

        assertThat(result.id()).isEqualTo(7);
        assertThat(result.outcome()).isEqualTo("SUCCESS");
        assertThat(result.createdAt()).isEqualTo(clock.instant());
        assertThat(result.items()).singleElement().satisfies(i -> {
            assertThat(i.id()).isEqualTo(11);
            assertThat(i.code()).isEqualTo("HD-HEALTH-001");
            assertThat(i.premium()).isEqualTo("18000.00");
            assertThat(i.sumInsured()).isEqualTo("500000.00");
            assertThat(i.rank()).isEqualTo(1);
            assertThat(i.suitability()).isEqualTo("HIGH");
            assertThat(i.selected()).isFalse();
        });
        var request = org.mockito.ArgumentCaptor.forClass(RecommendationRequest.class);
        verify(requests).save(request.capture());
        assertThat(request.getValue().calculatedAge).isEqualTo(36);
        assertThat(request.getValue().model).isEqualTo("bedrock:test");
        assertThat(request.getValue().promptVersion).isEqualTo(RecommendationProvider.VERSION);
        assertThat(request.getValue().promptContext).containsEntry("ageBand", "30-39");
        verify(items).save(any(RecommendationItem.class));
    }

    @Test void aChoiceThatLeftTheCatalogMeanwhileIsRecordedAsStaleWithoutItems() {
        persistRequests();
        when(catalog.findCandidates(OWNER, 36, today)).thenReturn(List.of());
        var result = store.record(audit, "SUCCESS", List.of(new Ranking.Choice(candidate, 1, "HIGH", "Family health cover suits your needs.")));
        assertThat(result.outcome()).isEqualTo("STALE");
        assertThat(result.items()).isEmpty();
        verify(items, never()).save(any());
    }

    @Test void auditOnlyOutcomesSkipTheCatalogCheck() {
        persistRequests();
        assertThat(store.record(audit, "PROVIDER_FAILURE", List.of()).outcome()).isEqualTo("PROVIDER_FAILURE");
        verify(catalog, never()).findCandidates(anyLong(), anyInt(), any());
    }

    @Test void anUnreadableContextCannotBeStored() {
        var broken = new RecommendationStore.Audit(OWNER, 36, "not json", "bedrock:test", clock.instant());
        assertThatThrownBy(() -> store.record(broken, "EMPTY", List.of())).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(requests);
    }

    @Test void resultIsVisibleOnlyToTheCustomerWhoOwnsIt() {
        assertStatus(() -> store.result(OWNER, 7), HttpStatus.NOT_FOUND);
    }

    @Test void verifyRequiresAnOwnedSuccessItemThatIsNotYetSelected() {
        var row = new RecommendationItem(7, 202, 1, "r", "HIGH");
        assertStatus(() -> store.verify(OWNER, 202, 11), HttpStatus.NOT_FOUND);
        when(items.findSelectable(OWNER, 202, 11)).thenReturn(Optional.of(row));
        store.verify(OWNER, 202, 11);
        row.selectedForRegistration = true;
        assertStatus(() -> store.verify(OWNER, 202, 11), HttpStatus.CONFLICT);
    }

    @Test void selectMarksTheItemOnceAndDistinguishesMissingFromAlreadyUsed() {
        when(items.markSelected(OWNER, 202, 11)).thenReturn(1);
        store.select(OWNER, 202, 11);

        when(items.markSelected(OWNER, 202, 12)).thenReturn(0);
        assertStatus(() -> store.select(OWNER, 202, 12), HttpStatus.NOT_FOUND);

        var used = new RecommendationItem(7, 202, 1, "r", "HIGH");
        used.selectedForRegistration = true;
        when(items.markSelected(OWNER, 202, 13)).thenReturn(0);
        when(items.findSelectable(OWNER, 202, 13)).thenReturn(Optional.of(used));
        assertStatus(() -> store.select(OWNER, 202, 13), HttpStatus.CONFLICT);

        var unusedButLost = new RecommendationItem(7, 202, 1, "r", "HIGH");
        when(items.markSelected(OWNER, 202, 14)).thenReturn(0);
        when(items.findSelectable(OWNER, 202, 14)).thenReturn(Optional.of(unusedButLost));
        assertStatus(() -> store.select(OWNER, 202, 14), HttpStatus.CONFLICT);
    }
}
