package com.healthdekho.core;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class Contracts {
    private Contracts() {}

    public record ProductView(long id, String code, String name, String type, int termMonths,
                              String frequency, String premium, String sumInsured) {}
    public record Registration(@NotNull @Positive Long productId, @NotNull LocalDate startDate,
                               @Positive Long recommendationItemId) {}
    public record Preview(LocalDate startDate, LocalDate maturityDate, int installmentCount,
                          String totalBasePremium) {}
    public record Summary(String number, String customerName, LocalDate dob, long productId,
                          String productCode, String name, String type, int termMonths, String frequency,
                          String premium, String sumInsured, LocalDate startDate, LocalDate maturityDate,
                          String coverageStatus, String paymentStatus, String totalBasePremium,
                          String principalPaid, String principalRemaining, String penaltyRemaining,
                          String totalOutstanding) {}
    public record PageResult(List<Summary> content, int number, int size, long totalElements, long totalPages) {}
    public record InstallmentView(long id, int sequence, LocalDate dueDate, LocalDate graceEnd, String premium,
                                  String principalPaid, String principalRemaining, String penaltyAssessed,
                                  String penaltyRemaining, String outstanding, String status) {}
    public enum Method { CASH, CARD, UPI, BANK_TRANSFER, NET_BANKING }
    public record PaymentItem(@NotNull @Positive Long installmentId,
                              @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount) {}
    public record PaymentBatch(@NotNull Method method, @NotEmpty @Size(max=1000) List<@NotNull @Valid PaymentItem> items) {}
    public record PaymentView(String reference, long installmentId, int sequence, LocalDate date, Method method,
                              String amount, String principal, String penalty) {}
}
