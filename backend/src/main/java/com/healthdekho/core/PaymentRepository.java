package com.healthdekho.core;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** A posted payment together with the sequence number of the installment it settled. */
record Receipt(Payment payment, Integer sequence) {}

interface PaymentRepository extends JpaRepository<Payment, Long> {
    @Query("""
        select new com.healthdekho.core.Receipt(t, i.sequence) from Payment t, Installment i
        where t.installmentId = i.id and t.customerId = :owner and i.policyId = :policy
        order by t.date desc, t.id desc
        """)
    List<Receipt> findReceiptsByPolicy(@Param("owner") long owner, @Param("policy") long policy);

    @Query("""
        select new com.healthdekho.core.Receipt(t, i.sequence) from Payment t, Installment i
        where t.installmentId = i.id and t.customerId = :owner and t.requestKey = :key
        order by t.installmentId
        """)
    List<Receipt> findReceiptsByKey(@Param("owner") long owner, @Param("key") String key);
}
