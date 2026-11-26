package com.healthdekho.ai;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface RecommendationRequestRepository extends JpaRepository<RecommendationRequest, Long> {
    long countByCustomerIdAndCreatedAtGreaterThanEqual(long customerId, Instant since);

    Optional<RecommendationRequest> findByIdAndCustomerId(long id, long customerId);
}

interface RecommendationItemRepository extends JpaRepository<RecommendationItem, Long> {
    List<RecommendationItem> findByRequestIdOrderByRankOrder(long requestId);

    /** An item can be registered only by the customer who received it, for its own product, from a SUCCESS request. */
    @Query("""
        select i from RecommendationItem i where i.id = :item and i.productId = :product and i.requestId in
        (select r.id from RecommendationRequest r where r.customerId = :owner and r.outcome = 'SUCCESS')
        """)
    Optional<RecommendationItem> findSelectable(@Param("owner") long owner, @Param("product") long product,
                                                @Param("item") long item);

    @Transactional
    @Modifying
    @Query("""
        update RecommendationItem i set i.selectedForRegistration = true
        where i.id = :item and i.productId = :product and i.selectedForRegistration = false and i.requestId in
        (select r.id from RecommendationRequest r where r.customerId = :owner and r.outcome = 'SUCCESS')
        """)
    int markSelected(@Param("owner") long owner, @Param("product") long product, @Param("item") long item);
}

interface CatalogProductRepository extends JpaRepository<CatalogProduct, Long> {
    /** Active products the customer is old enough for and does not currently hold. */
    @Query("""
        select p from CatalogProduct p where p.active = true and :age between p.minAge and p.maxAge
        and not exists (select 1 from HeldPolicy h where h.productId = p.id and h.customerId = :owner
                        and h.coverageStatus = 'ACTIVE' and h.maturityDate >= :today)
        order by p.code
        """)
    List<CatalogProduct> findCandidates(@Param("owner") long owner, @Param("age") int age, @Param("today") LocalDate today);
}
