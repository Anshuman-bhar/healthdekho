package com.healthdekho.core;

import static com.healthdekho.core.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.healthdekho.core.Contracts.Registration;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

/** Policy registration, catalog and search rules without a database. */
class PolicyServiceTest {
    final Clock clock = Clock.fixed(Instant.parse("2026-11-20T04:00:00Z"), ZoneId.of("Asia/Kolkata"));
    final LocalDate today = LocalDate.now(clock);
    final CustomerRepository customers = mock(CustomerRepository.class);
    final ProductRepository products = mock(ProductRepository.class);
    final CustomerPolicyRepository policies = mock(CustomerPolicyRepository.class, CALLS_REAL_METHODS);
    final InstallmentRepository installments = mock(InstallmentRepository.class);
    final PaymentRepository payments = mock(PaymentRepository.class);
    final RecommendationSelection selections = mock(RecommendationSelection.class);
    final LedgerService ledger = new LedgerService(policies, installments, payments, customers, clock);
    final PolicyService service = new PolicyService(customers, products, policies, installments, ledger, selections, clock);
    final Product product = product();

    private void signedIn() { when(customers.lockActive(OWNER)).thenReturn(Optional.of(owner())); }
    private void productAvailable() { signedIn(); when(products.findForRegistration(202L)).thenReturn(Optional.of(product)); }

    @Test void everyOwnerScopedReadFirstLocksTheActiveCustomerAndMaturesElapsedPolicies() {
        assertStatus(() -> service.catalog(OWNER), HttpStatus.NOT_FOUND);
        signedIn();
        when(products.findAvailableFor(OWNER)).thenReturn(List.of(product));
        var view = service.catalog(OWNER).getFirst();
        assertThat(view.code()).isEqualTo("HD-HEALTH-001");
        assertThat(view.premium()).isEqualTo("1500.00");
        assertThat(view.sumInsured()).isEqualTo("500000.00");
        verify(policies).matureElapsed(OWNER, today);
    }

    @Test void listAndDetailReturnOnlyTheCallersPolicies() {
        signedIn();
        var held = policy(55, "HDP-2026-0001", LocalDate.parse("2026-11-01"), today);
        var rows = List.of(installment(1, 55, 1, "2026-11-01", "1500.00"));
        when(policies.findByCustomerIdOrderByNumber(OWNER)).thenReturn(List.of(held));
        when(policies.findByCustomerIdAndNumber(OWNER, "HDP-2026-0001")).thenReturn(Optional.of(held));
        when(installments.findByPolicyIdInOrderByPolicyIdAscSequenceAsc(List.of(55L))).thenReturn(rows);

        assertThat(service.list(OWNER)).singleElement().satisfies(s -> assertThat(s.number()).isEqualTo("HDP-2026-0001"));
        assertThat(service.detail(OWNER, "HDP-2026-0001").totalBasePremium()).isEqualTo("1500.00");
        assertStatus(() -> service.detail(OWNER, "HDP-2026-9999"), HttpStatus.NOT_FOUND);
    }

    @Test void previewPricesTheScheduleWithoutSavingAnything() {
        productAvailable();
        var preview = service.preview(OWNER, new Registration(202L, today, null));
        assertThat(preview.installmentCount()).isEqualTo(12);
        assertThat(preview.maturityDate()).isEqualTo("2027-11-19");
        assertThat(preview.totalBasePremium()).isEqualTo("18000.00");
        verify(policies, never()).save(any());
        verifyNoInteractions(selections);
    }

    @Test void productMustExistBeActiveAndNotAlreadyHeld() {
        signedIn();
        assertStatus(() -> service.preview(OWNER, new Registration(202L, today, null)), HttpStatus.NOT_FOUND);
        product.active = false;
        when(products.findForRegistration(202L)).thenReturn(Optional.of(product));
        assertStatus(() -> service.preview(OWNER, new Registration(202L, today, null)), HttpStatus.NOT_FOUND);
        product.active = true;
        when(policies.existsByCustomerIdAndProductIdAndCoverageStatus(OWNER, 202L, "ACTIVE")).thenReturn(true);
        assertStatus(() -> service.preview(OWNER, new Registration(202L, today, null)), HttpStatus.CONFLICT);
    }

    @Test void previewRejectsAnEntryAgeOutsideTheProductLimits() {
        productAvailable();
        product.maxAge = 30;
        assertStatus(() -> service.preview(OWNER, new Registration(202L, today, null)), HttpStatus.BAD_REQUEST);
    }

    @Test @SuppressWarnings("unchecked") void registerCreatesPolicyAndMonthlyScheduleAndConsumesTheRecommendation() {
        productAvailable();
        when(policies.save(any(CustomerPolicy.class))).thenAnswer(a -> { CustomerPolicy p = a.getArgument(0); p.id = 77L; return p; });
        var saved = new ArrayList<Installment>();
        when(installments.saveAll(any())).thenAnswer(a -> { saved.addAll((Collection<Installment>) a.getArgument(0)); return saved; });

        var summary = service.register(OWNER, new Registration(202L, today, 9L));

        assertThat(summary.number()).matches("HDP-2026-[0-9a-f-]{36}");
        assertThat(summary.coverageStatus()).isEqualTo("ACTIVE");
        assertThat(summary.paymentStatus()).isEqualTo("PENDING");
        assertThat(summary.totalBasePremium()).isEqualTo("18000.00");
        assertThat(summary.maturityDate()).isEqualTo("2027-11-19");
        assertThat(saved).hasSize(12);
        assertThat(saved.get(0).dueDate).isEqualTo(today);
        assertThat(saved.get(1).dueDate).isEqualTo(today.plusMonths(1));
        assertThat(saved).allSatisfy(i -> { assertThat(i.policyId).isEqualTo(77L); assertThat(i.premium).isEqualByComparingTo("1500.00"); });
        var order = inOrder(selections);
        order.verify(selections).verify(OWNER, 202L, 9L);
        order.verify(selections).select(OWNER, 202L, 9L);
    }

    @Test @SuppressWarnings("unchecked") void registerWithoutRecommendationSkipsSelectionAndFollowsTheFrequency() {
        product.frequency = "QUARTERLY";
        productAvailable();
        when(policies.save(any(CustomerPolicy.class))).thenAnswer(a -> { CustomerPolicy p = a.getArgument(0); p.id = 78L; return p; });
        var saved = new ArrayList<Installment>();
        when(installments.saveAll(any())).thenAnswer(a -> { saved.addAll((Collection<Installment>) a.getArgument(0)); return saved; });

        service.register(OWNER, new Registration(202L, today, null));

        assertThat(saved).extracting(i -> i.dueDate).containsExactly(today, today.plusMonths(3), today.plusMonths(6), today.plusMonths(9));
        verifyNoInteractions(selections);
    }

    @Test void aPolicyWhoseTermAlreadyElapsedIsIssuedAsMatured() {
        productAvailable();
        when(policies.save(any(CustomerPolicy.class))).thenAnswer(a -> { CustomerPolicy p = a.getArgument(0); p.id = 79L; return p; });
        var summary = service.register(OWNER, new Registration(202L, LocalDate.parse("2020-01-01"), null));
        assertThat(summary.coverageStatus()).isEqualTo("MATURED");
    }

    @Test void registrationIsRefusedWhenARecommendationItemDoesNotBelongToTheCaller() {
        productAvailable();
        doThrow(new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND)).when(selections).verify(OWNER, 202L, 9L);
        assertStatus(() -> service.register(OWNER, new Registration(202L, today, 9L)), HttpStatus.NOT_FOUND);
        verify(policies, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "null, null, null, 0, 20",
            "HDP-1, rohan, null, 0, 20",
            "null, rohan, 2000-01-10, 0, 20",
            "null, '   ', null, 0, 20",
            "'   ', null, null, 0, 20",
            "HDP-1, null, null, -1, 20",
            "HDP-1, null, null, 0, 0",
            "HDP-1, null, null, 0, 101",
            "HDP-1, null, null, 2147483647, 2"})
    void invalidSearchCriteriaAndPaginationAreRejectedBeforeAnyLookup(String number, String name, LocalDate dob, int page, int size) {
        assertStatus(() -> service.search(OWNER, number, name, dob, page, size), HttpStatus.BAD_REQUEST);
        verifyNoInteractions(customers);
    }

    @Test void searchCriteriaLongerThanTwoHundredCharactersAreRejected() {
        assertStatus(() -> service.search(OWNER, "x".repeat(201), null, null, 0, 20), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.search(OWNER, null, "n".repeat(201), null, 0, 20), HttpStatus.BAD_REQUEST);
    }

    @Test void searchPicksTheQueryByCriteriaTrimsInputAndReportsPaging() {
        signedIn();
        var held = policy(55, "HDP-2026-0001", LocalDate.parse("2026-11-01"), today);
        when(installments.findByPolicyIdInOrderByPolicyIdAscSequenceAsc(List.of(55L)))
                .thenReturn(List.of(installment(1, 55, 1, "2026-11-01", "1500.00")));
        var page = new PageImpl<>(List.of(held), PageRequest.of(1, 5), 11);
        when(policies.searchByName(eq(OWNER), eq("rohan"), any(Pageable.class))).thenReturn(page);
        when(policies.searchByNumber(eq(OWNER), eq("HDP-2026-0001"), any(Pageable.class))).thenReturn(page);
        when(policies.searchByNumberAndDob(eq(OWNER), eq("HDP-2026-0001"), eq(LocalDate.parse("1990-04-15")), any(Pageable.class)))
                .thenReturn(page);

        var byName = service.search(OWNER, null, "  rohan ", null, 1, 5);
        assertThat(byName.content()).hasSize(1);
        assertThat(byName.number()).isEqualTo(1);
        assertThat(byName.size()).isEqualTo(5);
        assertThat(byName.totalElements()).isEqualTo(11);
        assertThat(byName.totalPages()).isEqualTo(3);
        service.search(OWNER, " HDP-2026-0001 ", null, null, 1, 5);
        service.search(OWNER, "HDP-2026-0001", null, LocalDate.parse("1990-04-15"), 1, 5);

        verify(policies).searchByName(eq(OWNER), eq("rohan"), any(Pageable.class));
        verify(policies).searchByNumber(eq(OWNER), eq("HDP-2026-0001"), any(Pageable.class));
        verify(policies).searchByNumberAndDob(eq(OWNER), eq("HDP-2026-0001"), any(LocalDate.class), any(Pageable.class));
    }
}
