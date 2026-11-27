package com.healthdekho.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.beans.BeanUtils;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/** Test data builders for entities that have no public constructors or setters (database-free unit tests). */
public final class Fixtures {
    static final long OWNER = 1001;

    private Fixtures() {}

    public static Customer customer(long id, String email, String passwordHash, String name, LocalDate dob, boolean active) {
        var c = BeanUtils.instantiateClass(Customer.class);
        ReflectionTestUtils.setField(c, "id", id);
        ReflectionTestUtils.setField(c, "email", email);
        ReflectionTestUtils.setField(c, "passwordHash", passwordHash);
        ReflectionTestUtils.setField(c, "name", name);
        ReflectionTestUtils.setField(c, "dob", dob);
        ReflectionTestUtils.setField(c, "contact", "+91-90000-00000");
        ReflectionTestUtils.setField(c, "active", active);
        return c;
    }

    public static void assertStatus(ThrowingCallable call, HttpStatus expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(expected.value()));
    }

    static Customer owner() {
        return customer(OWNER, "aarav.sharma@example.com", "hash", "Aarav Sharma", LocalDate.parse("1990-04-15"), true);
    }

    static Product product() {
        var p = new Product();
        p.id = 202L; p.code = "HD-HEALTH-001"; p.name = "Family Health Cover"; p.type = "HEALTH";
        p.termMonths = 12; p.frequency = "MONTHLY";
        p.premium = new BigDecimal("1500.00"); p.sumInsured = new BigDecimal("500000.00");
        p.minAge = 18; p.maxAge = 65; p.active = true;
        return p;
    }

    static CustomerPolicy policy(long id, String number, LocalDate start, LocalDate today) {
        var p = new CustomerPolicy(OWNER, product(), number, start, start.plusMonths(12).minusDays(1), today);
        p.id = id;
        return p;
    }

    static Installment installment(long id, long policyId, int sequence, String due, String premium) {
        var i = new Installment(policyId, sequence, LocalDate.parse(due), new BigDecimal(premium));
        i.id = id;
        return i;
    }

    static Payment payment(long installmentId, String reference, String principal, String penalty, String fingerprint) {
        var p = new Payment();
        p.installmentId = installmentId; p.customerId = OWNER; p.reference = reference; p.fingerprint = fingerprint;
        p.requestKey = "key-1"; p.date = LocalDate.parse("2026-11-20"); p.method = Contracts.Method.UPI;
        p.principal = new BigDecimal(principal); p.penalty = new BigDecimal(penalty);
        return p;
    }
}
