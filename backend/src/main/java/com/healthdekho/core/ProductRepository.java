package com.healthdekho.core;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ProductRepository extends JpaRepository<Product, Long> {
    /** Active products the customer does not currently hold an ACTIVE policy for. */
    @Query("""
        select p from Product p where p.active = true and not exists
        (select 1 from CustomerPolicy c where c.productId = p.id and c.customerId = :owner and c.coverageStatus = 'ACTIVE')
        order by p.code
        """)
    List<Product> findAvailableFor(@Param("owner") long owner);

    /** Shared lock so the catalog row cannot change while a registration is being priced and saved. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findForRegistration(@Param("id") long id);
}
