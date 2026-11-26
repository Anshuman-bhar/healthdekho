package com.healthdekho.core;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface CustomerPolicyRepository extends JpaRepository<CustomerPolicy, Long> {
    @Transactional
    @Modifying
    @Query("""
        update CustomerPolicy p set p.coverageStatus = 'MATURED'
        where p.customerId = :owner and p.coverageStatus = 'ACTIVE' and p.maturityDate < :today
        """)
    int matureElapsed(@Param("owner") long owner, @Param("today") LocalDate today);

    boolean existsByCustomerIdAndProductIdAndCoverageStatus(long customerId, long productId, String coverageStatus);

    Optional<CustomerPolicy> findByCustomerIdAndNumber(long customerId, String number);

    List<CustomerPolicy> findByCustomerIdOrderByNumber(long customerId);

    /** A policy number alone never grants access: it must belong to the caller. */
    default CustomerPolicy requireOwned(long owner, String number) {
        return findByCustomerIdAndNumber(owner, number).orElseThrow(Rules::missing);
    }

    // Search is always constrained to the caller's own policies; the date of birth and name belong to the same customer.
    @Query(value = "select p from CustomerPolicy p where p.customerId = :owner and p.number = :number order by p.number",
           countQuery = "select count(p) from CustomerPolicy p where p.customerId = :owner and p.number = :number")
    Page<CustomerPolicy> searchByNumber(@Param("owner") long owner, @Param("number") String number, Pageable page);

    @Query(value = """
        select p from CustomerPolicy p where p.customerId = :owner and p.number = :number
        and exists (select 1 from Customer c where c.id = p.customerId and c.dob = :dob) order by p.number
        """,
           countQuery = """
        select count(p) from CustomerPolicy p where p.customerId = :owner and p.number = :number
        and exists (select 1 from Customer c where c.id = p.customerId and c.dob = :dob)
        """)
    Page<CustomerPolicy> searchByNumberAndDob(@Param("owner") long owner, @Param("number") String number,
                                              @Param("dob") LocalDate dob, Pageable page);

    @Query(value = """
        select p from CustomerPolicy p where p.customerId = :owner
        and exists (select 1 from Customer c where c.id = p.customerId and locate(lower(:name), lower(c.name)) > 0)
        order by p.number
        """,
           countQuery = """
        select count(p) from CustomerPolicy p where p.customerId = :owner
        and exists (select 1 from Customer c where c.id = p.customerId and locate(lower(:name), lower(c.name)) > 0)
        """)
    Page<CustomerPolicy> searchByName(@Param("owner") long owner, @Param("name") String name, Pageable page);
}
