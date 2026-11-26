package com.healthdekho.ai;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One recommendation interaction: the sanitized prompt context, model metadata and outcome. */
@Entity
@Table(name = "ai_recommendation_request")
class RecommendationRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    long customerId;
    int calculatedAge;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") Map<String, Object> promptContext;
    String model;
    String promptVersion;
    Instant createdAt;
    String outcome;
    protected RecommendationRequest() {}
    RecommendationRequest(long customerId, int age, Map<String, Object> context, String model, String promptVersion,
                          Instant createdAt, String outcome) {
        this.customerId = customerId; this.calculatedAge = age; this.promptContext = context; this.model = model;
        this.promptVersion = promptVersion; this.createdAt = createdAt; this.outcome = outcome;
    }
}

/** A product returned for a request; only catalog products can be referenced (foreign key). */
@Entity
@Table(name = "ai_recommendation_item")
class RecommendationItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    long requestId;
    long productId;
    @Column(name = "rank") int rankOrder;
    String rationale;
    String suitability;
    @Column(name = "selected_for_registration") boolean selectedForRegistration;
    protected RecommendationItem() {}
    RecommendationItem(long requestId, long productId, int rankOrder, String rationale, String suitability) {
        this.requestId = requestId; this.productId = productId; this.rankOrder = rankOrder;
        this.rationale = rationale; this.suitability = suitability;
    }
}

/** Read-only view of the product master; the recommendation module never writes it. */
@Entity
@Immutable
@Table(name = "insurance_product")
class CatalogProduct {
    @Id Long id;
    String code;
    String name;
    String type;
    int termMonths;
    String frequency;
    BigDecimal premium;
    BigDecimal sumInsured;
    int minAge;
    int maxAge;
    boolean active;
    protected CatalogProduct() {}
}

/** Read-only view of what a customer already holds, used to exclude products from recommendations. */
@Entity
@Immutable
@Table(name = "customer_policy")
class HeldPolicy {
    @Id Long id;
    long customerId;
    long productId;
    String coverageStatus;
    LocalDate maturityDate;
    protected HeldPolicy() {}
}
