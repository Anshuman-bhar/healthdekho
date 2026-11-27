package com.healthdekho.core;

import static com.healthdekho.core.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.healthdekho.core.Contracts.Method;
import com.healthdekho.core.Contracts.InstallmentView;
import com.healthdekho.core.Contracts.PaymentBatch;
import com.healthdekho.core.Contracts.PaymentItem;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

/** Ledger rules (penalty, fee-first allocation, idempotency, ownership) without a database. */
class LedgerServiceTest {
    final Clock clock = Clock.fixed(Instant.parse("2026-11-20T04:00:00Z"), ZoneId.of("Asia/Kolkata"));
    final LocalDate today = LocalDate.now(clock);
    final CustomerRepository customers = mock(CustomerRepository.class);
    final CustomerPolicyRepository policies = mock(CustomerPolicyRepository.class, CALLS_REAL_METHODS);
    final InstallmentRepository installments = mock(InstallmentRepository.class);
    final PaymentRepository payments = mock(PaymentRepository.class);
    final LedgerService ledger = new LedgerService(policies, installments, payments, customers, clock);
    final CustomerPolicy policy = policy(55, "HDP-2026-0001", LocalDate.parse("2026-09-01"), today);

    private void owned() {
        when(customers.lockActive(OWNER)).thenReturn(Optional.of(owner()));
        when(policies.findByCustomerIdAndNumber(OWNER, policy.number)).thenReturn(Optional.of(policy));
    }

    private static PaymentItem item(long id, String amount) { return new PaymentItem(id, new BigDecimal(amount)); }
    private static PaymentBatch batch(PaymentItem... items) { return new PaymentBatch(Method.UPI, List.of(items)); }

    // 1 is overdue (grace ended 2026-10-01) and 2 is not yet due.
    private List<Installment> rows() {
        return List.of(installment(1, 55, 1, "2026-09-01", "1500.00"), installment(2, 55, 2, "2026-12-01", "1500.00"));
    }

    @Test void summaryReportsOverdueWithTenPercentFeeAndTotals() {
        var s = ledger.summary(owner(), policy, rows(), today);
        assertThat(s.paymentStatus()).isEqualTo("OVERDUE");
        assertThat(s.customerName()).isEqualTo("Aarav Sharma");
        assertThat(s.totalBasePremium()).isEqualTo("3000.00");
        assertThat(s.principalPaid()).isEqualTo("0.00");
        assertThat(s.principalRemaining()).isEqualTo("3000.00");
        assertThat(s.penaltyRemaining()).isEqualTo("150.00");
        assertThat(s.totalOutstanding()).isEqualTo("3150.00");
    }

    @Test void summaryStatusMovesThroughPendingPartialAndPaid() {
        var fresh = List.of(installment(2, 55, 1, "2026-12-01", "1500.00"));
        assertThat(ledger.summary(owner(), policy, fresh, today).paymentStatus()).isEqualTo("PENDING");
        fresh.get(0).principalPaid = new BigDecimal("500.00");
        assertThat(ledger.summary(owner(), policy, fresh, today).paymentStatus()).isEqualTo("PARTIALLY_PAID");
        fresh.get(0).principalPaid = new BigDecimal("1500.00");
        var paid = ledger.summary(owner(), policy, fresh, today);
        assertThat(paid.paymentStatus()).isEqualTo("PAID");
        assertThat(paid.totalOutstanding()).isEqualTo("0.00");
    }

    @Test void summariesGroupInstallmentsByPolicyAndSkipTheQueryWhenThereAreNoPolicies() {
        assertThat(ledger.summaries(owner(), List.of(), today)).isEmpty();
        verifyNoInteractions(installments);

        var second = policy(56, "HDP-2026-0002", LocalDate.parse("2026-12-01"), today);
        var other = installment(3, 56, 1, "2026-12-01", "800.00");
        var all = new java.util.ArrayList<>(rows());
        all.add(other);
        when(installments.findByPolicyIdInOrderByPolicyIdAscSequenceAsc(List.of(55L, 56L))).thenReturn(all);
        var result = ledger.summaries(owner(), List.of(policy, second), today);
        assertThat(result).extracting(s -> s.number()).containsExactly("HDP-2026-0001", "HDP-2026-0002");
        assertThat(result.get(0).totalBasePremium()).isEqualTo("3000.00");
        assertThat(result.get(1).totalBasePremium()).isEqualTo("800.00");
    }

    @Test void scheduleAssessesFeeAndReportsEachInstallmentStatus() {
        owned();
        when(installments.findByPolicyIdInOrderByPolicyIdAscSequenceAsc(List.of(55L))).thenReturn(rows());
        var views = ledger.schedule(OWNER, policy.number);
        assertThat(views).extracting(InstallmentView::status).containsExactly("OVERDUE", "PENDING");
        assertThat(views.get(0).penaltyAssessed()).isEqualTo("150.00");
        assertThat(views.get(0).outstanding()).isEqualTo("1650.00");
        assertThat(views.get(1).graceEnd()).isEqualTo("2027-01-01");
    }

    @Test void scheduleAndHistoryNeverRevealAnotherCustomersPolicy() {
        assertStatus(() -> ledger.schedule(OWNER, "HDP-2026-0001"), HttpStatus.NOT_FOUND);
        when(customers.lockActive(OWNER)).thenReturn(Optional.of(owner()));
        assertStatus(() -> ledger.schedule(OWNER, "HDP-2026-0001"), HttpStatus.NOT_FOUND);
        assertStatus(() -> ledger.history(OWNER, "HDP-2026-0001"), HttpStatus.NOT_FOUND);
    }

    @Test void historyMapsEachReceiptWithItsInstallmentSequence() {
        owned();
        var paid = payment(1, "TXN-HD-1", "50.00", "150.00", "f");
        when(payments.findReceiptsByPolicy(OWNER, 55L)).thenReturn(List.of(new Receipt(paid, 4)));
        var view = ledger.history(OWNER, policy.number).getFirst();
        assertThat(view.reference()).isEqualTo("TXN-HD-1");
        assertThat(view.sequence()).isEqualTo(4);
        assertThat(view.amount()).isEqualTo("200.00");
        assertThat(view.principal()).isEqualTo("50.00");
        assertThat(view.penalty()).isEqualTo("150.00");
    }

    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {" ", "has space", "slash/key", "<script>"})
    void malformedIdempotencyKeysAreRejectedBeforeAnyDatabaseAccess(String key) {
        assertStatus(() -> ledger.post(OWNER, policy.number, key, batch(item(1, "10.00"))), HttpStatus.BAD_REQUEST);
        verifyNoInteractions(customers, policies, installments, payments);
    }

    @Test void keyLengthLimitIsOneHundredTwentyEightInclusive() {
        assertStatus(() -> ledger.post(OWNER, policy.number, "k".repeat(129), batch(item(1, "10.00"))), HttpStatus.BAD_REQUEST);
        owned();
        when(installments.lockByPolicyAndIds(eq(55L), any())).thenReturn(List.of(rows().get(1)));
        assertThat(ledger.post(OWNER, policy.number, "k".repeat(128), batch(item(2, "10.00")))).hasSize(1);
    }

    @Test void postAppliesFeeFirstAcrossInstallmentsAndRecordsEachPayment() {
        owned();
        when(installments.lockByPolicyAndIds(eq(55L), any())).thenReturn(rows());
        var receipts = ledger.post(OWNER, policy.number, "key-1", batch(item(2, "1500.00"), item(1, "200.00")));

        assertThat(receipts).hasSize(2);
        var fee = receipts.get(0);
        assertThat(fee.sequence()).isEqualTo(1);
        assertThat(fee.penalty()).isEqualTo("150.00");
        assertThat(fee.principal()).isEqualTo("50.00");
        assertThat(fee.amount()).isEqualTo("200.00");
        assertThat(receipts.get(1).penalty()).isEqualTo("0.00");
        assertThat(receipts.get(1).principal()).isEqualTo("1500.00");

        var saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).allSatisfy(p -> {
            assertThat(p.customerId).isEqualTo(OWNER);
            assertThat(p.requestKey).isEqualTo("key-1");
            assertThat(p.method).isEqualTo(Method.UPI);
            assertThat(p.date).isEqualTo(today);
            assertThat(p.reference).startsWith("TXN-HD-");
            assertThat(p.fingerprint).hasSize(64);
        });
        assertThat(saved.getAllValues().get(0).fingerprint).isEqualTo(saved.getAllValues().get(1).fingerprint);
        assertThat(saved.getAllValues()).extracting(p -> p.reference).doesNotHaveDuplicates();
    }

    @Test void retryWithSameKeyAndSamePaymentReturnsTheOriginalReceiptsWithoutPostingAgain() {
        owned();
        var amounts = new TreeMap<>(Map.of(1L, new BigDecimal("200.00")));
        var fingerprint = LedgerService.fingerprint(55, Method.UPI, amounts);
        when(payments.findReceiptsByKey(OWNER, "key-1"))
                .thenReturn(List.of(new Receipt(payment(1, "TXN-HD-1", "50.00", "150.00", fingerprint), 1)));

        var replay = ledger.post(OWNER, policy.number, "key-1", batch(item(1, "200.00")));
        assertThat(replay).singleElement().satisfies(v -> assertThat(v.reference()).isEqualTo("TXN-HD-1"));
        verify(payments, never()).save(any());
        verify(installments, never()).lockByPolicyAndIds(anyLong(), any());
    }

    @Test void reusingAKeyForADifferentPaymentIsAConflict() {
        owned();
        var other = LedgerService.fingerprint(55, Method.UPI, new TreeMap<>(Map.of(1L, new BigDecimal("999.00"))));
        when(payments.findReceiptsByKey(OWNER, "key-1"))
                .thenReturn(List.of(new Receipt(payment(1, "TXN-HD-1", "50.00", "150.00", other), 1)));
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(1, "200.00"))), HttpStatus.CONFLICT);
        verify(payments, never()).save(any());
    }

    @Test void postRejectsRepeatedInstallmentUnknownCustomerForeignPolicyAndMissingRows() {
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(1, "10.00"))), HttpStatus.NOT_FOUND);
        when(customers.lockActive(OWNER)).thenReturn(Optional.of(owner()));
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(1, "10.00"))), HttpStatus.NOT_FOUND);

        owned();
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(1, "10.00"), item(1, "5.00"))),
                HttpStatus.BAD_REQUEST);
        when(installments.lockByPolicyAndIds(eq(55L), any())).thenReturn(List.of());
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(9, "10.00"))), HttpStatus.NOT_FOUND);
        verify(payments, never()).save(any());
    }

    @Test void overpaymentIsAConflictAndNonPositiveAmountsAreRejected() {
        owned();
        when(installments.lockByPolicyAndIds(eq(55L), any())).thenReturn(List.of(rows().get(1)));
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(2, "1500.01"))), HttpStatus.CONFLICT);
        assertStatus(() -> ledger.post(OWNER, policy.number, "key-1", batch(item(2, "0.00"))), HttpStatus.BAD_REQUEST);
        verify(payments, never()).save(any());
    }
}
