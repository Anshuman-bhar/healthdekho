package com.healthdekho.core;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface InstallmentRepository extends JpaRepository<Installment, Long> {
    List<Installment> findByPolicyIdInOrderByPolicyIdAscSequenceAsc(Collection<Long> policyIds);

    /** Rows are locked in a stable order so concurrent payment batches cannot deadlock or double-apply. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Installment i where i.policyId = :policy and i.id in :ids order by i.id")
    List<Installment> lockByPolicyAndIds(@Param("policy") long policy, @Param("ids") Collection<Long> ids);
}
