package com.healthdekho.core;

import java.math.*;
import java.time.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class Rules {
    static final BigDecimal ZERO = new BigDecimal("0.00");
    private Rules() {}
    static ResponseStatusException bad(String reason) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason); }
    static ResponseStatusException conflict(String reason) { return new ResponseStatusException(HttpStatus.CONFLICT,reason); }
    static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"Resource not found"); }
    static String money(BigDecimal amount) { return amount.setScale(2,RoundingMode.UNNECESSARY).toPlainString(); }
    static BigDecimal fee(BigDecimal principal) { return principal.movePointLeft(1).setScale(2,RoundingMode.HALF_UP); }
    static int interval(String frequency) {
        return switch (frequency) {
            case "MONTHLY" -> 1;
            case "QUARTERLY" -> 3;
            case "HALF_YEARLY" -> 6;
            case "YEARLY" -> 12;
            default -> throw bad("Unsupported premium frequency");
        };
    }
    static LocalDate due(LocalDate start,int index,int interval) { return start.plusMonths((long)index*interval); }
    static Contracts.Preview preview(Product p, LocalDate dob, LocalDate start, LocalDate today) {
        if(dob==null || dob.isAfter(today) || start==null || start.isBefore(dob) || start.getYear()>9999)
            throw bad("Invalid inception date or customer date of birth");
        int age=Period.between(dob,start).getYears();
        if(age<p.minAge || age>p.maxAge) throw bad("Entry age is outside the product limits");
        int interval=interval(p.frequency);
        if(p.termMonths<=0 || p.termMonths%interval!=0 || p.premium.signum()<=0 || p.sumInsured.signum()<=0)
            throw bad("Invalid product terms");
        int count=p.termMonths/interval;
        LocalDate maturity=start.plusMonths(p.termMonths).minusDays(1);
        return new Contracts.Preview(start,maturity,count,money(p.premium.multiply(BigDecimal.valueOf(count))));
    }
    static String status(BigDecimal outstanding,boolean overdue,BigDecimal paid) {
        if(outstanding.signum()==0) return "PAID";
        if(overdue) return "OVERDUE";
        return paid.signum()>0 ? "PARTIALLY_PAID" : "PENDING";
    }
    static BigDecimal allocate(Installment row, BigDecimal amount) {
        if(amount.signum()<=0) throw bad("Payment amount must be positive");
        if(amount.compareTo(row.outstanding())>0) throw conflict("Payment exceeds outstanding balance");
        BigDecimal fee=amount.min(row.penaltyRemaining());
        row.penaltyPaid=row.penaltyPaid.add(fee);
        row.principalPaid=row.principalPaid.add(amount.subtract(fee));
        return fee;
    }
}
