package com.healthdekho.core;

import static org.assertj.core.api.Assertions.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;

class RulesTest {
    private final Clock clock=Clock.fixed(Instant.parse("2026-11-19T19:00:00Z"),ZoneId.of("Asia/Kolkata"));
    private final LocalDate today=LocalDate.now(clock);

    private Product term() {
        var p=new Product();
        p.minAge=18; p.maxAge=60; p.termMonths=240; p.frequency="MONTHLY";
        p.premium=new BigDecimal("1250.00"); p.sumInsured=new BigDecimal("5000000.00");
        return p;
    }

    @Test void acceptanceSchedule() {
        var preview=Rules.preview(term(),LocalDate.parse("1990-04-15"),today,today);
        assertThat(preview.installmentCount()).isEqualTo(240);
        assertThat(preview.maturityDate()).isEqualTo("2046-11-19");
        assertThat(preview.totalBasePremium()).isEqualTo("300000.00");
    }

    @ParameterizedTest
    @CsvSource({"MONTHLY,1","QUARTERLY,3","HALF_YEARLY,6","YEARLY,12"})
    void frequency(String name,int months) { assertThat(Rules.interval(name)).isEqualTo(months); }

    @Test void datesRemainAnchoredAtOriginalStart() {
        var start=LocalDate.parse("2028-01-31");
        assertThat(Rules.due(start,1,1)).isEqualTo("2028-02-29");
        assertThat(Rules.due(start,2,1)).isEqualTo("2028-03-31");
    }

    @Test void bothAgeLimitsAreInclusive() {
        var p=term();
        assertThat(Rules.preview(p,today.minusYears(18),today,today)).isNotNull();
        assertThat(Rules.preview(p,today.minusYears(61).plusDays(1),today,today)).isNotNull();
        assertThatThrownBy(()->Rules.preview(p,today.minusYears(18).plusDays(1),today,today)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->Rules.preview(p,today.minusYears(61),today,today)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->Rules.preview(p,today.plusDays(1),today.plusYears(20),today)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void rejectIndivisibleContract() {
        var p=term(); p.frequency="YEARLY"; p.termMonths=10;
        assertThatThrownBy(()->Rules.preview(p,today.minusYears(25),today,today)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void feeIsAssessedOnlyOnceAfterGraceAndPaidFirst() {
        var i=new Installment(1,2,LocalDate.parse("2026-12-20"),new BigDecimal("1250.00"));
        i.principalPaid=new BigDecimal("500.00");
        i.assess(i.graceEnd);
        assertThat(i.assessedOn).isNull();
        assertThat(i.status(i.graceEnd)).isEqualTo("PARTIALLY_PAID");
        var late=i.graceEnd.plusDays(1);
        i.assess(late);
        assertThat(i.status(late)).isEqualTo("OVERDUE");
        assertThat(i.outstanding()).isEqualByComparingTo("825.00");
        assertThat(Rules.allocate(i,new BigDecimal("20.00"))).isEqualByComparingTo("20.00");
        assertThat(i.principalRemaining()).isEqualByComparingTo("750.00");
        i.assess(late.plusMonths(2));
        assertThat(i.assessedOn).isEqualTo(late);
        assertThat(i.penaltyAssessed).isEqualByComparingTo("75.00");
        assertThat(Rules.allocate(i,new BigDecimal("805.00"))).isEqualByComparingTo("55.00");
        assertThat(i.status(late)).isEqualTo("PAID");
        assertThatThrownBy(()->Rules.allocate(i,new BigDecimal("0.01"))).isInstanceOf(ResponseStatusException.class);
    }

    @Test void rejectNonpositiveAndRoundHalfUp() {
        var i=new Installment(1,1,today,new BigDecimal("100.05"));
        assertThatThrownBy(()->Rules.allocate(i,BigDecimal.ZERO)).isInstanceOf(ResponseStatusException.class);
        i.assess(i.graceEnd.plusDays(1));
        assertThat(i.penaltyAssessed).isEqualByComparingTo("10.01");
    }

    @Test void errorHelpersCarryTheDocumentedHttpStatus() {
        assertThat(Rules.bad("x").getStatusCode().value()).isEqualTo(400);
        assertThat(Rules.conflict("x").getStatusCode().value()).isEqualTo(409);
        assertThat(Rules.missing().getStatusCode().value()).isEqualTo(404);
    }

    @Test void unsupportedFrequencyIsRejected() {
        assertThatThrownBy(()->Rules.interval("WEEKLY")).isInstanceOf(ResponseStatusException.class);
    }

    @ParameterizedTest
    @CsvSource({"0.00,false,0.00,PAID", "0.00,true,0.00,PAID", "10.00,true,0.00,OVERDUE", "10.00,false,5.00,PARTIALLY_PAID", "10.00,false,0.00,PENDING"})
    void paymentStatusPrecedenceIsPaidThenOverdueThenPartialThenPending(String outstanding,boolean overdue,String paid,String expected) {
        assertThat(Rules.status(new BigDecimal(outstanding),overdue,new BigDecimal(paid))).isEqualTo(expected);
    }

    @Test void previewRejectsMissingOrInconsistentDatesAndNonPositiveTerms() {
        var p=term(); var dob=today.minusYears(30);
        assertThatThrownBy(()->Rules.preview(p,null,today,today)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->Rules.preview(p,dob,null,today)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->Rules.preview(p,dob,dob.minusDays(1),today)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->Rules.preview(p,dob,LocalDate.of(10000,1,1),today)).isInstanceOf(ResponseStatusException.class);
        var free=term(); free.premium=BigDecimal.ZERO;
        assertThatThrownBy(()->Rules.preview(free,dob,today,today)).isInstanceOf(ResponseStatusException.class);
        var uncovered=term(); uncovered.sumInsured=BigDecimal.ZERO;
        assertThatThrownBy(()->Rules.preview(uncovered,dob,today,today)).isInstanceOf(ResponseStatusException.class);
        var noTerm=term(); noTerm.termMonths=0;
        assertThatThrownBy(()->Rules.preview(noTerm,dob,today,today)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void overpaymentIsAConflictAndMoneyRefusesToRound() {
        var i=new Installment(1,1,today,new BigDecimal("100.00"));
        assertThatThrownBy(()->Rules.allocate(i,new BigDecimal("100.01"))).isInstanceOfSatisfying(ResponseStatusException.class,
                e->assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThatThrownBy(()->Rules.money(new BigDecimal("1.005"))).isInstanceOf(ArithmeticException.class);
        assertThat(Rules.money(new BigDecimal("7"))).isEqualTo("7.00");
    }

    @Test void feeIsNotAssessedWhenNothingIsOwedOrWhileWithinGrace() {
        var settled=new Installment(1,1,today.minusMonths(3),new BigDecimal("100.00"));
        settled.principalPaid=new BigDecimal("100.00");
        settled.assess(today);
        assertThat(settled.assessedOn).isNull();
        assertThat(settled.overdue(today)).isFalse();
        var withinGrace=new Installment(1,2,today.minusDays(10),new BigDecimal("100.00"));
        withinGrace.assess(today);
        assertThat(withinGrace.penaltyAssessed).isEqualByComparingTo("0.00");
        assertThat(withinGrace.overdue(today)).isFalse();
    }

    @Test void canonicalPaymentIdentityIncludesPolicyAndMethodButNormalizesDecimalScale() {
        var amounts=new TreeMap<Long,BigDecimal>(); amounts.put(1L,new BigDecimal("5"));
        var a=LedgerService.fingerprint(10,Contracts.Method.UPI,amounts);
        amounts.put(1L,new BigDecimal("5.00"));
        assertThat(LedgerService.fingerprint(10,Contracts.Method.UPI,amounts)).isEqualTo(a);
        assertThat(LedgerService.fingerprint(10,Contracts.Method.CARD,amounts)).isNotEqualTo(a);
        assertThat(LedgerService.fingerprint(11,Contracts.Method.UPI,amounts)).isNotEqualTo(a);
    }
}
