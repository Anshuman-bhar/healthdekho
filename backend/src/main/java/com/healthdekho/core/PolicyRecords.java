package com.healthdekho.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import jakarta.persistence.*;

@MappedSuperclass
abstract class CatalogTerms {
    String code;
    String name;
    String type;
    int termMonths;
    String frequency;
    BigDecimal premium;
    BigDecimal sumInsured;
}

@Entity
@Table(name="insurance_product")
class Product extends CatalogTerms {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    int minAge;
    int maxAge;
    boolean active;
    protected Product() {}
}

@Entity
@Table(name="customer_policy")
class CustomerPolicy extends CatalogTerms {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    long customerId;
    long productId;
    String number;
    LocalDate startDate;
    LocalDate maturityDate;
    String coverageStatus;
    protected CustomerPolicy() {}
    CustomerPolicy(long customer, Product p, String number, LocalDate start, LocalDate maturity, LocalDate today) {
        this.number=number; customerId=customer; productId=p.id; code=p.code; name=p.name; type=p.type;
        termMonths=p.termMonths; frequency=p.frequency; premium=p.premium; sumInsured=p.sumInsured;
        startDate=start; maturityDate=maturity; coverageStatus=maturity.isBefore(today) ? "MATURED" : "ACTIVE";
    }
}

@Entity
@Table(name="premium_installment")
class Installment {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    long policyId;
    int sequence;
    LocalDate dueDate;
    LocalDate graceEnd;
    BigDecimal premium;
    BigDecimal principalPaid=Rules.ZERO;
    BigDecimal penaltyAssessed=Rules.ZERO;
    BigDecimal penaltyPaid=Rules.ZERO;
    LocalDate assessedOn;
    protected Installment() {}
    Installment(long policyId, int sequence, LocalDate due, BigDecimal premium) {
        this.policyId=policyId; this.sequence=sequence; this.dueDate=due; graceEnd=due.plusMonths(1); this.premium=premium;
    }
    BigDecimal principalRemaining() { return premium.subtract(principalPaid); }
    BigDecimal penaltyRemaining() { return penaltyAssessed.subtract(penaltyPaid); }
    BigDecimal outstanding() { return principalRemaining().add(penaltyRemaining()); }
    boolean overdue(LocalDate today) { return today.isAfter(graceEnd) && outstanding().signum()>0; }
    void assess(LocalDate today) {
        if (assessedOn==null && today.isAfter(graceEnd) && principalRemaining().signum()>0) {
            penaltyAssessed=Rules.fee(principalRemaining());
            assessedOn=today;
        }
    }
    String status(LocalDate today) {
        return Rules.status(outstanding(), overdue(today), principalPaid.add(penaltyPaid));
    }
}

@Entity
@org.hibernate.annotations.Immutable
@Table(name="premium_payment")
class Payment {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    long installmentId;
    long customerId;
    String requestKey;
    String fingerprint;
    String reference;
    LocalDate date;
    @Enumerated(EnumType.STRING) Contracts.Method method;
    BigDecimal principal;
    BigDecimal penalty;
    protected Payment() {}
}
